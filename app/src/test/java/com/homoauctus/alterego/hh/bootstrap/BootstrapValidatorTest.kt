package com.homoauctus.alterego.hh.bootstrap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootstrapValidatorTest {
    private val key = "sk-test-0123456789abcdef"
    private val okPing = BootstrapValidator.Connectivity { _, _, _ -> true }

    private fun json(
        provider: String = "openai_compatible",
        endpoint: String = "https://api.example.com/v1",
        modelId: String = "model-x",
        apiKey: String = key,
        profile: String = "balanced",
        name: String = "Awa",
        extraTop: String = "",
        extraModel: String = "",
    ) = """
    {"version":1,
     "profile":{"privacy_profile":"$profile"},
     "model":{"provider":"$provider","endpoint":"$endpoint","model_id":"$modelId","api_key":"$apiKey"$extraModel},
     "user":{"preferred_name":"$name"},
     "permissions":{"microphone":true,"overlay":true,"accessibility":true,"notifications":false,"contacts":false,"calendar":false,"sms":false},
     "privacy":{"store_memory":false,"screen_capture_for_llm":"on_active_task_only","redact_secrets":true,"allow_telemetry":false}$extraTop}
    """.trimIndent()

    private fun invalid(result: BootstrapResult): List<String> {
        assertTrue("expected Invalid but was $result", result is BootstrapResult.Invalid)
        return (result as BootstrapResult.Invalid).errors
    }

    @Test fun validConfigIsAccepted() {
        val r = BootstrapValidator.validate(json(), okPing)
        assertTrue("expected Valid but was $r", r is BootstrapResult.Valid)
        val c = (r as BootstrapResult.Valid).config
        assertEquals("https://api.example.com/v1", c.endpoint)
        assertEquals("Awa", c.preferredName)
        assertEquals(true, c.permissions["microphone"])
    }

    @Test fun keyIsTrimmedAndNeverPrintedByToString() {
        val r = BootstrapValidator.validate(json(apiKey = "  $key  "), okPing) as BootstrapResult.Valid
        assertEquals(key, r.config.apiKey)
        assertFalse(r.config.toString().contains(key))
        assertTrue(r.config.toString().contains("apiKey=***"))
    }

    @Test fun syntaxErrorIsReported() {
        val errors = invalid(BootstrapValidator.validate("{\"version\":1,", okPing))
        assertTrue(errors.single().startsWith("syntax:"))
    }

    @Test fun duplicateKeyIsRejected() {
        invalid(BootstrapValidator.validate(json().replace("\"version\":1", "\"version\":1,\"version\":1"), okPing))
    }

    @Test fun rootMustBeAnObject() = assertEquals(listOf("root must be an object"), invalid(BootstrapValidator.validate("[]", okPing)))

    @Test fun wrongVersionIsRejected() =
        assertTrue(invalid(BootstrapValidator.validate(json().replace("\"version\":1", "\"version\":2"), okPing))
            .any { it.startsWith("version") })

    @Test fun missingKeyIsRejected() {
        val text = json().replace("\"api_key\":\"$key\"", "\"api_key\":\"\"")
        assertTrue(invalid(BootstrapValidator.validate(text, okPing)).any { it.startsWith("model.api_key") })
    }

    @Test fun httpEndpointIsRejected() {
        assertTrue(invalid(BootstrapValidator.validate(json(endpoint = "http://api.example.com/v1"), okPing))
            .any { it.startsWith("model.endpoint") })
    }

    @Test fun endpointWithoutHostIsRejected() {
        assertTrue(invalid(BootstrapValidator.validate(json(endpoint = "https:///v1"), okPing))
            .any { it.startsWith("model.endpoint") })
    }

    @Test fun unknownProviderIsRejected() {
        assertTrue(invalid(BootstrapValidator.validate(json(provider = "chatgpt"), okPing))
            .any { it.startsWith("model.provider") })
    }

    @Test fun unknownPrivacyProfileIsRejected() {
        assertTrue(invalid(BootstrapValidator.validate(json(profile = "anything_goes"), okPing))
            .any { it.startsWith("profile.privacy_profile") })
    }

    @Test fun unexpectedKeysAreRejectedAtEveryLevel() {
        val errors = invalid(BootstrapValidator.validate(json(extraTop = ",\"evil\":true", extraModel = ",\"base_url\":\"x\""), okPing))
        assertTrue(errors.any { it == "unexpected key 'evil'" })
        assertTrue(errors.any { it == "unexpected key 'model.base_url'" })
    }

    @Test fun nonBooleanPermissionIsRejected() {
        val text = json().replace("\"microphone\":true", "\"microphone\":\"yes\"")
        assertTrue(invalid(BootstrapValidator.validate(text, okPing)).any { it == "permissions.microphone must be true or false" })
    }

    @Test fun preferredNameWithControlCharacterIsRejected() {
        val text = json().replace("\"preferred_name\":\"Awa\"", "\"preferred_name\":\"A\\nB\"")
        assertTrue(invalid(BootstrapValidator.validate(text, okPing)).any { it.startsWith("user.preferred_name") })
    }

    @Test fun allProblemsAreReportedTogether() {
        val text = json(provider = "x", endpoint = "http://a", apiKey = "short")
        assertTrue(invalid(BootstrapValidator.validate(text, okPing)).size >= 3)
    }

    @Test fun errorsNeverContainTheKey() {
        val text = json(provider = "x", endpoint = "http://a", apiKey = "bad key with spaces")
        invalid(BootstrapValidator.validate(text, okPing)).forEach { assertFalse(it.contains("bad key")) }
    }

    @Test fun connectivityFailureBlocksTheConfig() {
        val r = BootstrapValidator.validate(json(), BootstrapValidator.Connectivity { _, _, _ -> false })
        assertTrue(invalid(r).single().startsWith("connectivity:"))
    }

    @Test fun connectivityExceptionCountsAsFailure() {
        val r = BootstrapValidator.validate(json(), BootstrapValidator.Connectivity { _, _, _ -> throw RuntimeException("boom") })
        assertTrue(invalid(r).single().startsWith("connectivity:"))
    }

    @Test fun connectivityReceivesTheValidatedValues() {
        var seen: Triple<String, String, String>? = null
        BootstrapValidator.validate(json(), BootstrapValidator.Connectivity { p, e, k -> seen = Triple(p, e, k); true })
        assertEquals(Triple("openai_compatible", "https://api.example.com/v1", key), seen)
    }

    @Test fun deferredSectionsAreAccepted() {
        val text = json(extraTop = ",\"wake_word\":{},\"confirmations\":{}")
        assertTrue(BootstrapValidator.validate(text, okPing) is BootstrapResult.Valid)
    }

    @Test fun connectivityIsNotCalledWhenSchemaFails() {
        var called = false
        BootstrapValidator.validate(json(provider = "x"), BootstrapValidator.Connectivity { _, _, _ -> called = true; true })
        assertFalse(called)
    }
}
