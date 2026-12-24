package com.homoauctus.alterego.hh.bootstrap

import com.homoauctus.alterego.hh.localintent.StrictJson
import java.net.URI

/**
 * Blocking validation before the app is unlocked: syntax, strict schema, then a connectivity check supplied by the
 * caller (the app passes its existing provider client, so this module stays free of network code).
 */
object BootstrapValidator {
    /** Returns true when the provider accepted the key at that endpoint. Throwing counts as failure. */
    fun interface Connectivity {
        fun check(provider: String, endpoint: String, apiKey: String): Boolean
    }

    fun validate(text: String, connectivity: Connectivity): BootstrapResult {
        val root = try {
            StrictJson.parse(text, maxChars = 32_768)
        } catch (e: StrictJson.ParseException) {
            return BootstrapResult.Invalid(listOf("syntax: ${e.message}"))
        }
        val errors = mutableListOf<String>()
        val map = root as? Map<*, *> ?: return BootstrapResult.Invalid(listOf("root must be an object"))

        map.keys.filter { it !in BootstrapContract.TOP_KEYS }.forEach { errors += "unexpected key '$it'" }
        for (required in listOf("version", "profile", "model", "user", "permissions", "privacy")) {
            if (required !in map) errors += "missing section '$required'"
        }
        if (map["version"] != BootstrapContract.VERSION) errors += "version must be ${BootstrapContract.VERSION}"

        val profile = section(map, "profile", errors)
        val privacyProfile = profile?.get("privacy_profile") as? String
        if (privacyProfile !in BootstrapContract.PRIVACY_PROFILES) errors += "profile.privacy_profile not allowed"

        val model = section(map, "model", errors)
        val provider = model?.get("provider") as? String
        if (provider !in BootstrapContract.PROVIDERS) errors += "model.provider not allowed"
        val endpoint = model?.get("endpoint") as? String
        if (endpoint == null || !isHttpsUrl(endpoint)) errors += "model.endpoint must be an https:// URL"
        val modelId = model?.get("model_id") as? String
        if (modelId.isNullOrBlank() || modelId.length > 200) errors += "model.model_id must be 1..200 characters"
        val apiKey = model?.get("api_key") as? String
        if (apiKey == null || !plausibleKey(apiKey)) errors += "model.api_key is missing or malformed"
        if (model != null) model.keys.filter { it !in setOf("provider", "endpoint", "model_id", "api_key", "name") }
            .forEach { errors += "unexpected key 'model.$it'" }

        val user = section(map, "user", errors)
        val preferred = user?.get("preferred_name") as? String ?: ""
        if (preferred.length > BootstrapContract.MAX_TEXT || preferred.any { it.isISOControl() }) {
            errors += "user.preferred_name must be at most ${BootstrapContract.MAX_TEXT} printable characters"
        }
        if (user != null) user.keys.filter { it != "preferred_name" }.forEach { errors += "unexpected key 'user.$it'" }

        val perms = section(map, "permissions", errors)
        perms?.let { p ->
            p.keys.filter { it !in BootstrapContract.PERMISSIONS }.forEach { errors += "unexpected key 'permissions.$it'" }
            p.forEach { (k, v) -> if (v !is Boolean) errors += "permissions.$k must be true or false" }
        }

        val privacy = section(map, "privacy", errors)
        privacy?.let { p ->
            p.keys.filter { it !in BootstrapContract.PRIVACY_KEYS }.forEach { errors += "unexpected key 'privacy.$it'" }
            if (p["screen_capture_for_llm"] !in BootstrapContract.SCREEN_CAPTURE) errors += "privacy.screen_capture_for_llm not allowed"
            listOf("store_memory", "redact_secrets", "allow_telemetry").forEach { k ->
                if (p[k] !is Boolean) errors += "privacy.$k must be true or false"
            }
        }

        if (errors.isNotEmpty()) return BootstrapResult.Invalid(errors)

        // Every field was checked above; these lookups restate that in types, so no `!!` is needed.
        val prov = provider as? String ?: return BootstrapResult.Invalid(listOf("model.provider not allowed"))
        val ep = endpoint as? String ?: return BootstrapResult.Invalid(listOf("model.endpoint must be an https:// URL"))
        val mid = modelId ?: return BootstrapResult.Invalid(listOf("model.model_id must be 1..200 characters"))
        val key = apiKey ?: return BootstrapResult.Invalid(listOf("model.api_key is missing or malformed"))
        val prof = privacyProfile as? String ?: return BootstrapResult.Invalid(listOf("profile.privacy_profile not allowed"))
        val permMap = perms?.entries?.associate { (k, v) -> (k as String) to (v as Boolean) }
            ?: return BootstrapResult.Invalid(listOf("permissions must be an object"))
        val privMap = privacy?.entries?.associate { (k, v) -> (k as String) to (v as Any) }
            ?: return BootstrapResult.Invalid(listOf("privacy must be an object"))

        val ok = try {
            connectivity.check(prov, ep, key)
        } catch (e: Exception) {
            false
        }
        if (!ok) return BootstrapResult.Invalid(listOf("connectivity: the provider did not accept this key at this endpoint"))

        return BootstrapResult.Valid(
            BootstrapConfig(
                provider = prov,
                endpoint = ep,
                modelId = mid,
                apiKey = key.trim(),
                preferredName = preferred.trim(),
                privacyProfile = prof,
                permissions = permMap,
                privacy = privMap,
            ),
        )
    }

    private fun section(map: Map<*, *>, name: String, errors: MutableList<String>): Map<*, *>? {
        val value = map[name] ?: return null
        if (value !is Map<*, *>) {
            errors += "section '$name' must be an object"
            return null
        }
        return value
    }

    internal fun isHttpsUrl(s: String): Boolean {
        if (s.length > 2048 || s.any { it.isWhitespace() }) return false
        return try {
            val uri = URI(s)
            uri.scheme == "https" && !uri.host.isNullOrBlank()
        } catch (e: Exception) {
            false
        }
    }

    /** Length and character set only: a key is never checked against a format or logged. */
    internal fun plausibleKey(k: String): Boolean {
        val t = k.trim()
        return t.length in 8..512 && t.none { it.isWhitespace() || it.isISOControl() }
    }
}
