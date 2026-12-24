package com.homoauctus.alterego.hh.localintent

/**
 * Validates a parsed model proposal against the v2 contract (assets/localintent/proposal_schema.v2.json):
 * exact key set, types, enums, lengths (in Unicode code points, as JSON Schema counts them) and per-tool slots.
 */
object ProposalValidator {
    sealed class Outcome {
        data class Valid(val proposal: Proposal) : Outcome()
        data class Invalid(val detail: String) : Outcome()
    }

    private val REQUIRED_KEYS = listOf(
        "task_id", "language", "intent", "tool", "slots", "missing_slots", "confidence", "source", "tts_hint",
    )
    private val ELEMENT_REF = Regex("^e[0-9]{1,4}$")
    private val ALARM_TIME = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")

    private fun invalid(detail: String) = Outcome.Invalid(detail)

    private fun codePoints(s: String) = s.codePointCount(0, s.length)

    fun validate(raw: Any?): Outcome {
        if (raw !is Map<*, *>) return invalid("not an object")
        if (raw.keys.any { it !is String }) return invalid("non-string key")
        @Suppress("UNCHECKED_CAST")
        val m = raw as Map<String, Any?>

        REQUIRED_KEYS.firstOrNull { it !in m }?.let { return invalid("missing key '$it'") }
        m.keys.firstOrNull { it !in REQUIRED_KEYS }?.let { return invalid("unexpected key '$it'") }

        val taskId = m["task_id"] as? String ?: return invalid("task_id must be a string")
        if (codePoints(taskId) !in 1..64) return invalid("task_id length")

        val language = (m["language"] as? String)?.let { ProposalLanguage.fromWire(it) }
            ?: return invalid("language not allowed")

        val intent = m["intent"] as? String ?: return invalid("intent must be a string")
        if (codePoints(intent) > 200) return invalid("intent too long")

        val tool = (m["tool"] as? String)?.let { ProposalTool.fromWire(it) } ?: return invalid("tool not allowed")

        val rawSlots = m["slots"] as? Map<*, *> ?: return invalid("slots must be an object")
        val slots = validateSlots(tool, rawSlots) ?: return invalid("slots do not match tool '${tool.wire}'")

        val rawMissing = m["missing_slots"] as? List<*> ?: return invalid("missing_slots must be an array")
        val missing = rawMissing.map { it as? String ?: return invalid("missing_slots items must be strings") }
        if (missing.toSet().size != missing.size) return invalid("missing_slots must be unique")

        val confidence = when (val c = m["confidence"]) {
            is Long -> c.toDouble()
            is Double -> c
            else -> return invalid("confidence must be a number")
        }
        if (confidence < 0.0 || confidence > 1.0) return invalid("confidence out of range")

        val source = (m["source"] as? String)?.let { ProposalSource.fromWire(it) } ?: return invalid("source not allowed")

        val ttsHint = m["tts_hint"] as? String ?: return invalid("tts_hint must be a string")
        if (codePoints(ttsHint) > 300) return invalid("tts_hint too long")

        return Outcome.Valid(
            Proposal(taskId, language, intent, tool, slots, missing, confidence, source, ttsHint),
        )
    }

    /** Returns the slots as strings when they match the tool's exact contract, else null. */
    private fun validateSlots(tool: ProposalTool, raw: Map<*, *>): Map<String, String>? {
        if (raw.keys.any { it !is String }) return null
        val out = LinkedHashMap<String, String>()
        for ((k, v) in raw) out[k as String] = v as? String ?: return null

        fun exactKeys(required: Set<String>, optional: Set<String> = emptySet()): Boolean =
            out.keys.containsAll(required) && (out.keys - required - optional).isEmpty()

        fun length(key: String, min: Int, max: Int): Boolean = out[key]?.let { codePoints(it) in min..max } ?: true

        val ok = when (tool) {
            ProposalTool.NONE -> out.isEmpty()
            ProposalTool.FIND_CONTACT -> exactKeys(setOf("name")) && length("name", 1, 100)
            ProposalTool.SEND_SMS ->
                exactKeys(setOf("recipient", "body")) && length("recipient", 1, 100) && length("body", 1, 500)
            ProposalTool.OPEN_APP -> exactKeys(setOf("app")) && length("app", 1, 100)
            ProposalTool.TAP_ELEMENT -> exactKeys(setOf("element_ref")) && ELEMENT_REF.matches(out.getValue("element_ref"))
            ProposalTool.SET_ALARM ->
                exactKeys(setOf("time"), setOf("label")) && ALARM_TIME.matches(out.getValue("time")) && length("label", 0, 100)
        }
        return if (ok) out else null
    }
}
