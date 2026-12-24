package com.homoauctus.alterego.hh.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppAccessRulesTest {
    @Test fun unconfiguredAppsRemainAllowed() {
        assertEquals(AppAccessDecision.ALLOW, AppAccessRules.decision(null, AppCapability.SCREEN_READ))
        assertEquals(AppAccessDecision.ALLOW, AppAccessRules.decision(null, AppCapability.SCREEN_CONTROL))
    }

    @Test fun eachCapabilityIsIndependent() {
        val rule = AppAccessRule(
            packageName = "com.example.bank",
            screenRead = AppAccessMode.ASK,
            screenControl = AppAccessMode.BLOCK,
        )
        assertEquals(AppAccessDecision.ASK, AppAccessRules.decision(rule, AppCapability.SCREEN_READ))
        assertEquals(AppAccessDecision.BLOCK, AppAccessRules.decision(rule, AppCapability.SCREEN_CONTROL))
    }

    @Test fun onlyScreenToolsAreScoped() {
        assertEquals(AppCapability.SCREEN_READ, AppAccessRules.capabilityForTool("get_screen"))
        assertEquals(AppCapability.SCREEN_READ, AppAccessRules.capabilityForTool("screenshot"))
        assertEquals(AppCapability.SCREEN_CONTROL, AppAccessRules.capabilityForTool("tap"))
        assertEquals(AppCapability.SCREEN_CONTROL, AppAccessRules.capabilityForTool("batch"))
        assertEquals(AppCapability.SCREEN_CONTROL, AppAccessRules.capabilityForTool("press_key"))
        assertEquals(AppCapability.SCREEN_READ, AppAccessRules.capabilityForTool("screenshot"))
        assertNull(AppAccessRules.capabilityForTool("remember"))
        assertNull(AppAccessRules.capabilityForTool("send_sms"))
    }
}
