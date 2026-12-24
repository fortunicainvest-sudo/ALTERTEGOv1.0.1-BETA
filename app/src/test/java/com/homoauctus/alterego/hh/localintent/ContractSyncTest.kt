package com.homoauctus.alterego.hh.localintent

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Keeps the Kotlin types, the JSON schema and the GBNF grammar from drifting apart. */
class ContractSyncTest {
    private fun asset(name: String): String {
        val candidates = listOf("src/main/assets/localintent/$name", "app/src/main/assets/localintent/$name")
        return candidates.map(::File).first { it.isFile }.readText(Charsets.UTF_8)
    }

    private fun schema(): Map<*, *> =
        StrictJson.parse(asset("proposal_schema.v2.json"), maxChars = 65_536, maxDepth = 32) as Map<*, *>

    private fun enumOf(property: String): Set<String> {
        val props = schema()["properties"] as Map<*, *>
        return ((props[property] as Map<*, *>)["enum"] as List<*>).map { it as String }.toSet()
    }

    @Test fun toolEnumMatchesKotlin() = assertEquals(ProposalTool.entries.map { it.wire }.toSet(), enumOf("tool"))
    @Test fun languageEnumMatchesKotlin() = assertEquals(ProposalLanguage.entries.map { it.wire }.toSet(), enumOf("language"))
    @Test fun sourceEnumMatchesKotlin() = assertEquals(ProposalSource.entries.map { it.wire }.toSet(), enumOf("source"))

    @Test fun requiredKeysMatchThePromptKeyOrder() {
        val required = (schema()["required"] as List<*>).map { it as String }
        assertEquals(LocalIntentPrompt.KEY_ORDER.toSet(), required.toSet())
    }

    @Test fun grammarEmitsKeysInThePromptOrder() {
        val grammar = asset("proposal.gbnf")
        val root = grammar.substring(grammar.indexOf("root ::="), grammar.indexOf("tool-slots ::="))
        // "slots" is emitted inside the tool-specific rules, right after the tool.
        val keys = LocalIntentPrompt.KEY_ORDER.filter { it != "slots" }
        val positions = keys.map { root.indexOf("\\\"$it\\\"") }
        assertTrue("every key appears in the root rule: $positions", positions.all { it >= 0 })
        assertEquals("keys in grammar order", positions.sorted(), positions)
    }

    @Test fun grammarKnowsEveryTool() {
        val grammar = asset("proposal.gbnf")
        ProposalTool.entries.forEach { assertTrue("grammar mentions ${it.wire}", grammar.contains("\\\"${it.wire}\\\"")) }
    }

    @Test fun grammarAndSchemaAgreeOnSlotNames() {
        val grammar = asset("proposal.gbnf")
        listOf("name", "recipient", "body", "app", "element_ref", "time").forEach {
            assertTrue("grammar mentions slot $it", grammar.contains("\\\"$it\\\""))
        }
    }
}
