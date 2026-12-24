package com.homoauctus.alterego.hh.localintent

import com.homoauctus.alterego.hh.risk.RiskCategory

/** Maps a gate result's risk to the category the confirmation flow already understands. */
fun GateRisk.toRiskCategory(): RiskCategory = when (this) {
    GateRisk.SEND -> RiskCategory.SEND
    GateRisk.CHANGE -> RiskCategory.CHANGE
}
