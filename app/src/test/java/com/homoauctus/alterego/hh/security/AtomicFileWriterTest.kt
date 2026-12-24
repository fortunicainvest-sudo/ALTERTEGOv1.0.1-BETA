package com.homoauctus.alterego.hh.security

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicFileWriterTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun replacesExistingFileWithNewCompleteContents() {
        val target = File(temp.root, "state.json").apply { writeText("old") }
        val pending = File(temp.root, "state.json.new").apply { writeText("new-complete") }
        AtomicFileWriter.replace(pending, target)
        assertEquals("new-complete", target.readText())
        org.junit.Assert.assertFalse(pending.exists())
    }
}
