package com.homoauctus.alterego.hh.bootstrap

/**
 * First-run configuration (cahier des charges §2.1 and §3, v1.1). Carries the API key, so its [toString] never
 * shows it.
 */
class BootstrapConfig(
    val provider: String,
    val endpoint: String,
    val modelId: String,
    val apiKey: String,
    val preferredName: String,
    val privacyProfile: String,
    val permissions: Map<String, Boolean>,
    val privacy: Map<String, Any>,
) {
    override fun toString(): String =
        "BootstrapConfig(provider=$provider, endpoint=$endpoint, modelId=$modelId, apiKey=***, privacyProfile=$privacyProfile)"
}

sealed class BootstrapResult {
    data class Valid(val config: BootstrapConfig) : BootstrapResult()
    /** Every problem found, one per field. Never contains the key itself. */
    data class Invalid(val errors: List<String>) : BootstrapResult()
}

object BootstrapContract {
    const val VERSION = 1L
    const val MAX_TEXT = 40

    val PROVIDERS = setOf("openai_compatible", "anthropic", "gemini", "grok")
    val PRIVACY_PROFILES = setOf("strict_local", "balanced", "full_assist")
    val SCREEN_CAPTURE = setOf("never", "on_active_task_only", "always")
    val PERMISSIONS = setOf("microphone", "overlay", "accessibility", "notifications", "contacts", "calendar", "sms")
    val PRIVACY_KEYS = setOf("store_memory", "screen_capture_for_llm", "redact_secrets", "allow_telemetry")
    /** Accepted for forward compatibility; their contents are validated by the wake-word and confirmation steps. */
    val DEFERRED_SECTIONS = setOf("wake_word", "confirmations")
    val TOP_KEYS = setOf("version", "profile", "model", "user", "permissions", "privacy") + DEFERRED_SECTIONS
}
