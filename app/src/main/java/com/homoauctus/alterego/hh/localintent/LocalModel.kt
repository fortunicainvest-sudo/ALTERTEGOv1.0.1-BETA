package com.homoauctus.alterego.hh.localintent

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Seam for an on-device language model. This build ships NO inference runtime: [UnavailableLocalModel] is the only
 * implementation. A llama.cpp binding (or similar) plugs in here and must honour [grammar] (GBNF) when generating.
 * Blocking call: run it off the main thread.
 */
interface LocalModelRuntime {
    fun generate(prompt: String, grammar: String): String
}

class LocalModelUnavailable(message: String) : IOException(message)

object UnavailableLocalModel : LocalModelRuntime {
    override fun generate(prompt: String, grammar: String): String =
        throw LocalModelUnavailable("No local model runtime is bundled in this build")
}

/** Checks a model file against the SHA-256 published in the release, before it is ever loaded. */
object ModelFileVerifier {
    /** model_q4_k_m.gguf, LiquidAI/LFM2-700M quantised to Q4_K_M. */
    const val MODEL_Q4_K_M_SHA256 = "c344d99a37527826befa442fa2f08c4c55db12f7ea438ddb259ef0f0798b6e38"

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun matches(file: File, expectedSha256: String): Boolean =
        file.isFile && sha256Hex(file).equals(expectedSha256.trim(), ignoreCase = true)
}

object LocalIntentPrompt {
    /** Key order the grammar (assets/localintent/proposal.gbnf) enforces. The prompt must show exactly this order. */
    val KEY_ORDER = listOf(
        "task_id", "language", "intent", "tool", "slots", "missing_slots", "confidence", "source", "tts_hint",
    )
    const val MAX_USER_CHARS = 1000
    private val REF = Regex("^e[0-9]{1,4}$")

    fun build(userText: String, language: ProposalLanguage, screenRefs: Set<String>): String {
        val refs = screenRefs.filter { REF.matches(it) }.sorted()
        return buildString {
            appendLine("Convert the phone command below into ONE JSON object. Output only the JSON.")
            appendLine("Keys, in this exact order: ${KEY_ORDER.joinToString(", ")}.")
            appendLine("Tools and their slots:")
            appendLine("- find_contact {\"name\"}")
            appendLine("- send_sms {\"recipient\", \"body\"}")
            appendLine("- open_app {\"app\"}")
            appendLine("- tap_element {\"element_ref\"} using only the references listed below")
            appendLine("- set_alarm {\"time\": \"HH:MM\"}")
            appendLine("- none {} when no phone action is requested")
            appendLine("If a needed value is unknown, put a short placeholder and list that slot name in missing_slots.")
            appendLine("source is \"user\". confidence is a number from 0 to 1.")
            if (refs.isNotEmpty()) appendLine("Visible screen elements: ${refs.joinToString(", ")}")
            appendLine("Command (language: ${language.wire}): ${userText.take(MAX_USER_CHARS)}")
        }
    }
}

/** Text prompt -> local model -> strict parse -> gate. The model is never trusted: only the gate's result is. */
class LocalIntentPipeline(private val runtime: LocalModelRuntime, private val grammar: String) {
    fun propose(userText: String, language: ProposalLanguage, ctx: GateContext): GateResult {
        val prompt = LocalIntentPrompt.build(userText, language, ctx.screenRefs)
        val output = try {
            runtime.generate(prompt, grammar)
        } catch (e: LocalModelUnavailable) {
            return GateResult.Unavailable(e.message ?: "local model unavailable")
        }
        return ProposalGate.adjudicateRaw(output, ctx)
    }
}
