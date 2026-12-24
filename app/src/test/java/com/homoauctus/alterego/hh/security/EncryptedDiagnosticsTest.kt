package com.homoauctus.alterego.hh.security

import com.homoauctus.alterego.hh.app.EncryptedMissionJournal
import com.homoauctus.alterego.hh.app.MissionState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class EncryptedDiagnosticsTest {
    @get:Rule val temp = TemporaryFolder()

    private class TestSecretBox : SecretBox {
        override fun seal(plain: String): String = Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        override fun open(sealed: String): String? = runCatching {
            String(Base64.getDecoder().decode(sealed), Charsets.UTF_8)
        }.getOrNull()
    }

    @Test fun appPoliciesPersistEncryptedAndRemainIndependent() = runTest {
        val file = File(temp.root, "security/app-policy")
        val store = EncryptedAppAccessPolicyStore(file, TestSecretBox())
        store.setMode("com.example.mail", AppCapability.SCREEN_READ, AppAccessMode.ASK)
        store.setMode("com.example.mail", AppCapability.SCREEN_CONTROL, AppAccessMode.BLOCK)

        assertFalse(file.readText().contains("com.example.mail"))
        val reloaded = EncryptedAppAccessPolicyStore(file, TestSecretBox())
        assertEquals(AppAccessDecision.ASK, reloaded.decision("com.example.mail", AppCapability.SCREEN_READ))
        assertEquals(AppAccessDecision.BLOCK, reloaded.decision("com.example.mail", AppCapability.SCREEN_CONTROL))
        assertEquals(AppAccessDecision.ALLOW, reloaded.decision("com.example.other", AppCapability.SCREEN_READ))
    }

    @Test fun actionAuditStoresOnlyEncryptedMetadataAndCanBeCleared() = runTest {
        val file = File(temp.root, "security/action-audit")
        val audit = EncryptedActionAudit(file, TestSecretBox())
        val row = ActionAuditRecord(1234L, "tap", "com.example.bank", AuditOutcome.SUCCEEDED, 42L)
        audit.record(row)

        val raw = file.readText()
        assertFalse(raw.contains("com.example.bank"))
        assertFalse(raw.contains("SUCCEEDED"))
        assertEquals(listOf(row), audit.recent())
        audit.clear()
        assertTrue(audit.recent().isEmpty())
    }

    @Test fun interruptedMissionsAreMarkedButNeverReplayedAndCanBeCleared() = runTest {
        val file = File(temp.root, "security/missions")
        val journal = EncryptedMissionJournal(file, TestSecretBox())
        journal.start("mission-1", null, "APP")
        journal.attachConversation("mission-1", 7L)
        journal.checkpoint("mission-1")

        assertFalse(file.readText().contains("mission-1"))
        val restarted = EncryptedMissionJournal(file, TestSecretBox())
        assertEquals(1, restarted.markAbandonedRuns())
        val row = restarted.recent().single()
        assertEquals(MissionState.INTERRUPTED, row.state)
        assertEquals(1, row.checkpointCount)
        restarted.clear()
        assertTrue(restarted.recent().isEmpty())
    }
}
