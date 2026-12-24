package com.homoauctus.alterego.hh.localintent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class StrictJsonTest {
    private fun rejects(text: String, maxDepth: Int = StrictJson.MAX_DEPTH) {
        try {
            StrictJson.parse(text, maxDepth = maxDepth)
            fail("should have been rejected: $text")
        } catch (_: StrictJson.ParseException) {
        }
    }

    @Test fun parsesObjectsArraysAndScalars() {
        val v = StrictJson.parse("""{"a":[1,2.5,"x",true,false,null],"b":{"c":"d"}}""") as Map<*, *>
        assertEquals(listOf(1L, 2.5, "x", true, false, null), v["a"])
        assertEquals(mapOf("c" to "d"), v["b"])
    }

    @Test fun parsesEscapesAndSurrogatePairs() {
        assertEquals("é\n\"\\/😀", StrictJson.parse("\"\\u00e9\\n\\\"\\\\\\/\\ud83d\\ude00\""))
    }

    @Test fun allowsWhitespaceAroundValues() {
        assertEquals(mapOf("a" to 1L), StrictJson.parse(" \n{ \"a\" : 1 }\t "))
    }

    @Test fun nullIsAValue() = assertNull(StrictJson.parse("null"))

    @Test fun rejectsDuplicateKeys() = rejects("""{"a":1,"a":2}""")
    @Test fun rejectsTrailingContent() = rejects("""{"a":1} extra""")
    @Test fun rejectsTrailingComma() { rejects("""{"a":1,}"""); rejects("[1,]") }
    @Test fun rejectsTruncatedInput() { rejects("""{"a":"b"""); rejects("""{"a":"""); rejects("") }
    @Test fun rejectsLeadingZerosAndBadNumbers() { rejects("01"); rejects("1."); rejects("-"); rejects("1e"); rejects(".5") }
    @Test fun rejectsNonFiniteNumbers() = rejects("1e999")
    @Test fun rejectsControlCharactersInStrings() = rejects("\"a\u0001b\"")
    @Test fun rejectsBadEscapes() { rejects("\"\\x\""); rejects("\"\\u12\""); rejects("\"\\u12zz\"") }
    @Test fun rejectsBareWords() { rejects("tru"); rejects("NaN"); rejects("{a:1}"); rejects("'a'") }

    @Test fun enforcesDepthLimit() {
        rejects("[[[[[[[[[1]]]]]]]]]")
        StrictJson.parse("[[[[[[[[1]]]]]]]]")
    }

    @Test fun enforcesSizeLimit() {
        val big = "\"" + "a".repeat(StrictJson.MAX_CHARS) + "\""
        rejects(big)
        assertTrue(StrictJson.parse(big, maxChars = StrictJson.MAX_CHARS + 10) is String)
    }

    @Test fun largeIntegersFallBackToDouble() {
        assertEquals(1.0e20, StrictJson.parse("100000000000000000000") as Double, 0.0)
    }
}
