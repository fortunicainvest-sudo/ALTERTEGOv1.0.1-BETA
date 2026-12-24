package com.homoauctus.alterego.hh.localintent

/** Tools the on-device model may propose. Must stay in sync with assets/localintent/proposal_schema.v2.json. */
enum class ProposalTool(val wire: String) {
    FIND_CONTACT("find_contact"),
    SEND_SMS("send_sms"),
    OPEN_APP("open_app"),
    TAP_ELEMENT("tap_element"),
    SET_ALARM("set_alarm"),
    NONE("none"),
    ;

    companion object {
        fun fromWire(value: String): ProposalTool? = entries.firstOrNull { it.wire == value }
    }
}

enum class ProposalLanguage(val wire: String) {
    FR("fr"),
    EN("en"),
    KO("ko"),
    ;

    companion object {
        fun fromWire(value: String): ProposalLanguage? = entries.firstOrNull { it.wire == value }
    }
}

/** Where the text that led to the proposal came from. Only USER may trigger sensitive tools. */
enum class ProposalSource(val wire: String) {
    USER("user"),
    NOTIFICATION("notification"),
    SCREEN("screen"),
    ;

    companion object {
        fun fromWire(value: String): ProposalSource? = entries.firstOrNull { it.wire == value }
    }
}

/** Risk class of a valid proposal; mapped to the app's RiskCategory by [toRiskCategory]. */
enum class GateRisk { SEND, CHANGE }

data class Proposal(
    val taskId: String,
    val language: ProposalLanguage,
    val intent: String,
    val tool: ProposalTool,
    val slots: Map<String, String>,
    val missingSlots: List<String>,
    val confidence: Double,
    val source: ProposalSource,
    val ttsHint: String,
)
