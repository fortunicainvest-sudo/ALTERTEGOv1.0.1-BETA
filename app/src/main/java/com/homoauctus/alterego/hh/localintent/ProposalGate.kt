package com.homoauctus.alterego.hh.localintent

import java.text.Normalizer

/** What the phone knows when a proposal arrives. */
data class GateContext(
    /** Contact names resolved through the contacts module. A recipient outside this set is never used. */
    val knownContacts: Set<String> = emptySet(),
    /** Element references of the screen currently visible, such as "e7". */
    val screenRefs: Set<String> = emptySet(),
)

sealed class GateResult {
    data class Rejected(val reason: String, val detail: String? = null) : GateResult()
    data object ReplyOnly : GateResult()
    data class AskSlot(val slot: String) : GateResult()
    data class AskRephrase(val confidence: Double) : GateResult()
    data class NeedsContact(val recipient: String) : GateResult()
    data class StaleRef(val elementRef: String) : GateResult()
    data class NeedsConfirmation(val proposal: Proposal, val risk: GateRisk?) : GateResult()
    data class Unavailable(val reason: String) : GateResult()
}

/**
 * The model proposes, this gate decides. It never executes anything: it returns a result the app turns into a
 * question, a confirmation card or a refusal. Every action that survives still needs the user's confirmation.
 *
 * Same order of checks as tools/openphoneuse/gate.py, the reference implementation.
 */
object ProposalGate {
    const val CONFIDENCE_MIN = 0.5

    /** Tools that only accept a proposal the user wrote directly: text read from a screen or a notification must not trigger them. */
    private val USER_ONLY = setOf(ProposalTool.SEND_SMS, ProposalTool.TAP_ELEMENT)

    fun adjudicateRaw(modelOutput: String, ctx: GateContext = GateContext()): GateResult {
        val parsed = try {
            StrictJson.parse(modelOutput)
        } catch (e: StrictJson.ParseException) {
            return GateResult.Rejected("json", e.message)
        }
        return adjudicate(parsed, ctx)
    }

    fun adjudicate(raw: Any?, ctx: GateContext = GateContext()): GateResult {
        val proposal = when (val outcome = ProposalValidator.validate(raw)) {
            is ProposalValidator.Outcome.Invalid -> return GateResult.Rejected("schema", outcome.detail)
            is ProposalValidator.Outcome.Valid -> outcome.proposal
        }

        if (proposal.tool == ProposalTool.NONE) return GateResult.ReplyOnly
        if (proposal.confidence < CONFIDENCE_MIN) return GateResult.AskRephrase(proposal.confidence)
        proposal.missingSlots.firstOrNull()?.let { return GateResult.AskSlot(it) }

        if (proposal.tool in USER_ONLY && proposal.source != ProposalSource.USER) {
            return GateResult.Rejected("untrusted_source", proposal.source.wire)
        }

        if (proposal.tool == ProposalTool.SEND_SMS) {
            val recipient = proposal.slots.getValue("recipient")
            if (ctx.knownContacts.none { sameContact(it, recipient) }) return GateResult.NeedsContact(recipient)
        }
        if (proposal.tool == ProposalTool.TAP_ELEMENT) {
            val ref = proposal.slots.getValue("element_ref")
            if (ref !in ctx.screenRefs) return GateResult.StaleRef(ref)
        }

        return GateResult.NeedsConfirmation(proposal, riskOf(proposal.tool))
    }

    private fun riskOf(tool: ProposalTool): GateRisk? = when (tool) {
        ProposalTool.SEND_SMS -> GateRisk.SEND
        ProposalTool.TAP_ELEMENT, ProposalTool.SET_ALARM, ProposalTool.OPEN_APP -> GateRisk.CHANGE
        ProposalTool.FIND_CONTACT, ProposalTool.NONE -> null
    }

    /** Names match ignoring case, surrounding spaces and Unicode composition; nothing looser than that. */
    private fun sameContact(a: String, b: String): Boolean = normalize(a) == normalize(b)

    private fun normalize(s: String): String = Normalizer.normalize(s.trim(), Normalizer.Form.NFC).lowercase()
}
