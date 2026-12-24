package com.homoauctus.alterego.hh.localintent

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private val abcSha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test fun sha256MatchesKnownVector() {
        val f = tmp.newFile("m.bin").apply { writeText("abc") }
        assertEquals(abcSha, ModelFileVerifier.sha256Hex(f))
        assertTrue(ModelFileVerifier.matches(f, abcSha))
        assertTrue(ModelFileVerifier.matches(f, " " + abcSha.uppercase() + "\n"))
    }

    @Test fun mismatchAndMissingFileDoNotVerify() {
        val f = tmp.newFile("m.bin").apply { writeText("abd") }
        assertFalse(ModelFileVerifier.matches(f, abcSha))
        assertFalse(ModelFileVerifier.matches(File(tmp.root, "absent.bin"), abcSha))
    }

    @Test fun hashesFilesLargerThanTheBuffer() {
        val f = tmp.newFile("big.bin")
        f.outputStream().use { out -> repeat(3) { out.write(ByteArray(1 shl 20) { 7 }) } }
        assertEquals(64, ModelFileVerifier.sha256Hex(f).length)
    }

    @Test fun promptKeepsTheGrammarKeyOrderAndFiltersRefs() {
        val prompt = LocalIntentPrompt.build("Ouvre Maps", ProposalLanguage.FR, setOf("e7", "e1", "evil\"; drop", "e12345"))
        assertTrue(prompt.contains(LocalIntentPrompt.KEY_ORDER.joinToString(", ")))
        assertTrue(prompt.contains("Visible screen elements: e1, e7"))
        assertFalse(prompt.contains("drop"))
        assertFalse(prompt.contains("e12345"))
    }

    @Test fun promptOmitsTheElementLineWhenNothingIsVisible() {
        assertFalse(LocalIntentPrompt.build("x", ProposalLanguage.EN, emptySet()).contains("Visible screen elements"))
    }

    @Test fun promptTruncatesLongUserText() {
        val prompt = LocalIntentPrompt.build("a".repeat(LocalIntentPrompt.MAX_USER_CHARS + 500), ProposalLanguage.EN, emptySet())
        assertFalse(prompt.contains("a".repeat(LocalIntentPrompt.MAX_USER_CHARS + 1)))
    }

    @Test fun publishedModelHashIsAWellFormedSha256() {
        assertTrue(Regex("^[0-9a-f]{64}$").matches(ModelFileVerifier.MODEL_Q4_K_M_SHA256))
    }
}
