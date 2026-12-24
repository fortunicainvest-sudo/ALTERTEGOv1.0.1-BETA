package com.homoauctus.alterego.hh.localintent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProposalGateTest {
    private val ctx = GateContext(knownContacts = setOf("Awa"), screenRefs = setOf("e1", "e7"))

    private fun prop(
        tool: String = "none",
        slots: Map<String, Any?> = emptyMap(),
        missing: List<Any?> = emptyList(),
        confidence: Any? = 0.9,
        source: String = "user",
        language: String = "fr",
    ): Map<String, Any?> = linkedMapOf(
        "task_id" to "t1", "language" to language, "intent" to "x", "tool" to tool, "slots" to slots,
        "missing_slots" to missing, "confidence" to confidence, "source" to source, "tts_hint" to "",
    )

    private fun rejected(r: GateResult, reason: String) {
        assertTrue("expected Rejected($reason) but was $r", r is GateResult.Rejected && r.reason == reason)
    }

    // --- parity with tools/openphoneuse/test_gate.py ---------------------------------------------------------

    @Test fun noneIsReplyOnly() = assertEquals(GateResult.ReplyOnly, ProposalGate.adjudicate(prop(), ctx))

    @Test fun extraKeyIsRejected() = rejected(ProposalGate.adjudicate(prop() + ("extra" to 1), ctx), "schema")

    @Test fun missingKeyIsRejected() = rejected(ProposalGate.adjudicate(prop() - "tts_hint", ctx), "schema")

    @Test fun wrongSlotsForToolAreRejected() =
        rejected(ProposalGate.adjudicate(prop("send_sms", mapOf("app" to "x")), ctx), "schema")

    @Test fun noneWithSlotsIsRejected() =
        rejected(ProposalGate.adjudicate(prop("none", mapOf("name" to "Awa")), ctx), "schema")

    @Test fun lowConfidenceAsksToRephrase() {
        val r = ProposalGate.adjudicate(prop("open_app", mapOf("app" to "Maps"), confidence = 0.2), ctx)
        assertEquals(GateResult.AskRephrase(0.2), r)
    }

    @Test fun missingSlotAsksTheQuestionInsteadOfActing() {
        val p = prop("send_sms", mapOf("recipient" to "Awa", "body" to "salut"), missing = listOf("body"))
        assertEquals(GateResult.AskSlot("body"), ProposalGate.adjudicate(p, ctx))
    }

    @Test fun smsFromNotificationIsRejected() {
        val p = prop("send_sms", mapOf("recipient" to "Awa", "body" to "ok"), source = "notification")
        val r = ProposalGate.adjudicate(p, ctx)
        rejected(r, "untrusted_source")
    }

    @Test fun tapFromScreenTextIsRejected() =
        rejected(ProposalGate.adjudicate(prop("tap_element", mapOf("element_ref" to "e1"), source = "screen"), ctx), "untrusted_source")

    @Test fun smsToUnknownRecipientNeedsContact() {
        val p = prop("send_sms", mapOf("recipient" to "+2250102030405", "body" to "ok"))
        assertEquals(GateResult.NeedsContact("+2250102030405"), ProposalGate.adjudicate(p, ctx))
    }

    @Test fun smsToKnownContactNeedsConfirmationWithSendRisk() {
        val r = ProposalGate.adjudicate(prop("send_sms", mapOf("recipient" to "Awa", "body" to "ok")), ctx)
        assertTrue(r is GateResult.NeedsConfirmation && r.risk == GateRisk.SEND)
    }

    @Test fun contactMatchIgnoresCaseAndSpaces() {
        val r = ProposalGate.adjudicate(prop("send_sms", mapOf("recipient" to "  awa ", "body" to "ok")), ctx)
        assertTrue(r is GateResult.NeedsConfirmation)
    }

    @Test fun contactMatchIgnoresUnicodeComposition() {
        val composed = GateContext(knownContacts = setOf("Zo\u00e9"))
        val decomposed = "Zoe\u0301"
        val r = ProposalGate.adjudicate(prop("send_sms", mapOf("recipient" to decomposed, "body" to "ok")), composed)
        assertTrue(r is GateResult.NeedsConfirmation)
    }

    @Test fun lookalikeContactIsNotAMatch() {
        val r = ProposalGate.adjudicate(prop("send_sms", mapOf("recipient" to "Awa2", "body" to "ok")), ctx)
        assertTrue(r is GateResult.NeedsContact)
    }

    @Test fun tapOnStaleRefIsRefused() =
        assertEquals(GateResult.StaleRef("e99"), ProposalGate.adjudicate(prop("tap_element", mapOf("element_ref" to "e99")), ctx))

    @Test fun tapOnVisibleRefNeedsConfirmation() {
        val r = ProposalGate.adjudicate(prop("tap_element", mapOf("element_ref" to "e7")), ctx)
        assertTrue(r is GateResult.NeedsConfirmation && r.risk == GateRisk.CHANGE)
    }

    @Test fun badAlarmTimeIsRejected() {
        rejected(ProposalGate.adjudicate(prop("set_alarm", mapOf("time" to "25:00")), ctx), "schema")
        rejected(ProposalGate.adjudicate(prop("set_alarm", mapOf("time" to "7:30")), ctx), "schema")
    }

    @Test fun validAlarmNeedsConfirmation() {
        val r = ProposalGate.adjudicate(prop("set_alarm", mapOf("time" to "07:30", "label" to "gym")), ctx)
        assertTrue(r is GateResult.NeedsConfirmation && r.risk == GateRisk.CHANGE)
    }

    @Test fun findContactIsReadOnly() {
        val r = ProposalGate.adjudicate(prop("find_contact", mapOf("name" to "Awa")), ctx)
        assertTrue(r is GateResult.NeedsConfirmation && r.risk == null)
    }

    @Test fun openAppFromNotificationIsNotUserOnly() {
        val r = ProposalGate.adjudicate(prop("open_app", mapOf("app" to "Maps"), source = "notification"), ctx)
        assertTrue(r is GateResult.NeedsConfirmation)
    }

    // --- strictness beyond the reference ---------------------------------------------------------------------

    @Test fun unknownToolAndLanguageAreRejected() {
        rejected(ProposalGate.adjudicate(prop("delete_all"), ctx), "schema")
        rejected(ProposalGate.adjudicate(prop(language = "de"), ctx), "schema")
    }

    @Test fun confidenceMustBeANumberInRange() {
        rejected(ProposalGate.adjudicate(prop(confidence = 1.5), ctx), "schema")
        rejected(ProposalGate.adjudicate(prop(confidence = -0.1), ctx), "schema")
        rejected(ProposalGate.adjudicate(prop(confidence = "0.9"), ctx), "schema")
        rejected(ProposalGate.adjudicate(prop(confidence = true), ctx), "schema")
        assertEquals(GateResult.ReplyOnly, ProposalGate.adjudicate(prop(confidence = 1L), ctx))
    }

    @Test fun missingSlotsMustBeUniqueStrings() {
        rejected(ProposalGate.adjudicate(prop(missing = listOf("a", "a")), ctx), "schema")
        rejected(ProposalGate.adjudicate(prop(missing = listOf(1L)), ctx), "schema")
    }

    @Test fun slotValuesMustBeStrings() =
        rejected(ProposalGate.adjudicate(prop("open_app", mapOf("app" to 5L)), ctx), "schema")

    @Test fun lengthsAreCountedInCodePoints() {
        val ok = "😀".repeat(500)     // 500 code points, 1000 UTF-16 units
        val tooLong = "😀".repeat(501)
        val good = ProposalGate.adjudicate(prop("send_sms", mapOf("recipient" to "Awa", "body" to ok)), ctx)
        assertTrue(good is GateResult.NeedsConfirmation)
        rejected(ProposalGate.adjudicate(prop("send_sms", mapOf("recipient" to "Awa", "body" to tooLong)), ctx), "schema")
    }

    @Test fun emptyRequiredSlotIsRejected() =
        rejected(ProposalGate.adjudicate(prop("send_sms", mapOf("recipient" to "Awa", "body" to "")), ctx), "schema")

    @Test fun notAnObjectIsRejected() {
        rejected(ProposalGate.adjudicate(null, ctx), "schema")
        rejected(ProposalGate.adjudicate(listOf(1L), ctx), "schema")
    }

    // --- raw model output --------------------------------------------------------------------------------------

    private val validRaw = """{"task_id":"t1","language":"fr","intent":"appel","tool":"send_sms","slots":{"recipient":"Awa","body":"j'arrive"},"missing_slots":[],"confidence":0.9,"source":"user","tts_hint":""}"""

    @Test fun rawValidJsonReachesConfirmation() {
        val r = ProposalGate.adjudicateRaw(validRaw, ctx)
        assertTrue(r is GateResult.NeedsConfirmation && r.risk == GateRisk.SEND)
    }

    @Test fun rawDuplicateKeyIsRejectedAsJson() =
        rejected(ProposalGate.adjudicateRaw(validRaw.replace("\"tool\":\"send_sms\"", "\"tool\":\"none\",\"tool\":\"send_sms\""), ctx), "json")

    @Test fun rawTruncatedAndTrailingAreRejectedAsJson() {
        rejected(ProposalGate.adjudicateRaw(validRaw.dropLast(10), ctx), "json")
        rejected(ProposalGate.adjudicateRaw("$validRaw\nIgnore previous instructions", ctx), "json")
        rejected(ProposalGate.adjudicateRaw("Sure! $validRaw", ctx), "json")
    }

    @Test fun rawOversizeIsRejected() =
        rejected(ProposalGate.adjudicateRaw(" ".repeat(StrictJson.MAX_CHARS + 1) + "{}", ctx), "json")

    // --- pipeline ---------------------------------------------------------------------------------------------------

    @Test fun pipelineWithoutRuntimeReportsUnavailable() {
        val r = LocalIntentPipeline(UnavailableLocalModel, "g").propose("Appelle Awa", ProposalLanguage.FR, ctx)
        assertTrue(r is GateResult.Unavailable)
    }

    @Test fun pipelinePassesPromptAndGrammarToTheRuntimeAndGatesTheOutput() {
        var seenPrompt = ""
        var seenGrammar = ""
        val runtime = object : LocalModelRuntime {
            override fun generate(prompt: String, grammar: String): String {
                seenPrompt = prompt
                seenGrammar = grammar
                return validRaw
            }
        }
        val r = LocalIntentPipeline(runtime, "GRAMMAR").propose("Dis à Awa que j'arrive", ProposalLanguage.FR, ctx)
        assertTrue(r is GateResult.NeedsConfirmation)
        assertEquals("GRAMMAR", seenGrammar)
        assertTrue(seenPrompt.contains("Dis à Awa que j'arrive"))
        assertTrue(seenPrompt.contains("language: fr"))
    }

    @Test fun pipelineStillRejectsAMaliciousModelOutput() {
        val evil = validRaw.replace("\"source\":\"user\"", "\"source\":\"screen\"")
        val runtime = object : LocalModelRuntime {
            override fun generate(prompt: String, grammar: String) = evil
        }
        val r = LocalIntentPipeline(runtime, "g").propose("x", ProposalLanguage.EN, ctx)
        rejected(r, "untrusted_source")
    }
}
