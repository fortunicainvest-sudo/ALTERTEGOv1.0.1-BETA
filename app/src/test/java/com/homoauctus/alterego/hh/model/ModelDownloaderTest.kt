package com.homoauctus.alterego.hh.model

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private val abcSha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    private fun source(content: String): String = tmp.newFile("source.bin").apply { writeText(content) }.toURI().toString()

    @Test fun httpsIsRequiredForRealDownloads() {
        val out = ModelDownloader.download("http://example.com/m.gguf", File(tmp.root, "m.gguf"), abcSha)
        // Must be refused before any connection is attempted, so the reason names the scheme, not a network error.
        assertEquals("the model must be downloaded over https", (out as ModelDownloader.Outcome.Failed).reason)
    }

    @Test fun goodFileIsKeptUnderItsFinalName() {
        val dest = File(tmp.root, "m.gguf")
        val out = ModelDownloader.fetch(source("abc"), dest, abcSha, ModelDownloader.MAX_BYTES) { _, _ -> }
        assertTrue("was $out", out is ModelDownloader.Outcome.Done)
        assertEquals("abc", dest.readText())
        assertFalse(File(tmp.root, "m.gguf.part").exists())
    }

    @Test fun wrongChecksumDeletesTheDownload() {
        val dest = File(tmp.root, "m.gguf")
        val out = ModelDownloader.fetch(source("abd"), dest, abcSha, ModelDownloader.MAX_BYTES) { _, _ -> }
        assertTrue(out is ModelDownloader.Outcome.Failed)
        assertFalse(dest.exists())
        assertFalse(File(tmp.root, "m.gguf.part").exists())
    }

    @Test fun badDownloadNeverReplacesAGoodFile() {
        val dest = File(tmp.root, "m.gguf").apply { writeText("abc") }
        ModelDownloader.fetch(source("tampered"), dest, abcSha, ModelDownloader.MAX_BYTES) { _, _ -> }
        assertEquals("abc", dest.readText())
    }

    @Test fun oversizeFileIsRefused() {
        val dest = File(tmp.root, "m.gguf")
        val out = ModelDownloader.fetch(source("abcdef"), dest, abcSha, maxBytes = 3) { _, _ -> }
        assertTrue(out is ModelDownloader.Outcome.Failed)
        assertFalse(File(tmp.root, "m.gguf.part").exists())
    }

    @Test fun missingSourceIsAFailureNotACrash() {
        val out = ModelDownloader.fetch(File(tmp.root, "nope.bin").toURI().toString(), File(tmp.root, "m.gguf"), abcSha, ModelDownloader.MAX_BYTES) { _, _ -> }
        assertTrue(out is ModelDownloader.Outcome.Failed)
    }

    @Test fun progressIsReported() {
        var last = 0L
        ModelDownloader.fetch(source("abc"), File(tmp.root, "m.gguf"), abcSha, ModelDownloader.MAX_BYTES) { done, _ -> last = done }
        assertEquals(3L, last)
    }
}
