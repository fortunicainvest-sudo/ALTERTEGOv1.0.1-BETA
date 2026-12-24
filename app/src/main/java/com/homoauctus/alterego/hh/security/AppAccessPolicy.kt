package com.homoauctus.alterego.hh.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Fine-grained HH capability that may be restricted for one Android application. */
@Serializable
enum class AppCapability { SCREEN_READ, SCREEN_CONTROL }

/** ALLOW preserves normal behaviour, ASK requires a fresh user confirmation, BLOCK refuses the operation. */
@Serializable
enum class AppAccessMode { ALLOW, ASK, BLOCK }

enum class AppAccessDecision { ALLOW, ASK, BLOCK }

data class AppAccessRule(
    val packageName: String,
    val screenRead: AppAccessMode = AppAccessMode.ALLOW,
    val screenControl: AppAccessMode = AppAccessMode.ALLOW,
)

/** Pure policy evaluation. Unconfigured applications keep the reference behaviour (ALLOW). */
object AppAccessRules {
    fun decision(rule: AppAccessRule?, capability: AppCapability): AppAccessDecision {
        val mode = when (capability) {
            AppCapability.SCREEN_READ -> rule?.screenRead
            AppCapability.SCREEN_CONTROL -> rule?.screenControl
        } ?: AppAccessMode.ALLOW
        return when (mode) {
            AppAccessMode.ALLOW -> AppAccessDecision.ALLOW
            AppAccessMode.ASK -> AppAccessDecision.ASK
            AppAccessMode.BLOCK -> AppAccessDecision.BLOCK
        }
    }

    /** Only screen operations are scoped here. Other tool families retain their existing permission gates. */
    fun capabilityForTool(tool: String): AppCapability? = when (tool) {
        "get_screen", "screenshot" -> AppCapability.SCREEN_READ
        "tap", "long_press", "type_text", "scroll", "swipe", "pinch", "rotate", "two_finger_swipe", "press_key", "batch" ->
            AppCapability.SCREEN_CONTROL
        else -> null
    }
}

interface AppAccessPolicy {
    suspend fun decision(packageName: String, capability: AppCapability): AppAccessDecision
}

/** Encrypted per-package policy store. The file is private to this application and encrypted with Android Keystore. */
class EncryptedAppAccessPolicyStore internal constructor(
    private val file: File,
    private val secretBox: SecretBox,
) : AppAccessPolicy {
    constructor(
        context: Context,
        secretBox: SecretBox = KeystoreSecretBox("alteregohh_app_access_policy"),
    ) : this(File(context.applicationContext.filesDir, "security/app-access-policy.v1"), secretBox)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var cachedRules: List<AppAccessRule>? = null

    @Serializable
    private data class StoredPolicy(val version: Int = 1, val rules: List<StoredRule> = emptyList())

    @Serializable
    private data class StoredRule(
        val packageName: String,
        val screenRead: AppAccessMode = AppAccessMode.ALLOW,
        val screenControl: AppAccessMode = AppAccessMode.ALLOW,
    )

    suspend fun allRules(): List<AppAccessRule> = withContext(Dispatchers.IO) {
        mutex.withLock { (cachedRules ?: readLocked().also { cachedRules = it }).toList() }
    }

    suspend fun setMode(packageName: String, capability: AppCapability, mode: AppAccessMode) =
        withContext(Dispatchers.IO) {
            val pkg = packageName.trim()
            require(PACKAGE_NAME.matches(pkg)) { "Invalid Android package name" }
            mutex.withLock {
                val rules = (cachedRules ?: readLocked().also { cachedRules = it }).associateBy { it.packageName }.toMutableMap()
                val old = rules[pkg] ?: AppAccessRule(pkg)
                val next = when (capability) {
                    AppCapability.SCREEN_READ -> old.copy(screenRead = mode)
                    AppCapability.SCREEN_CONTROL -> old.copy(screenControl = mode)
                }
                if (next.screenRead == AppAccessMode.ALLOW && next.screenControl == AppAccessMode.ALLOW) {
                    rules.remove(pkg)
                } else {
                    rules[pkg] = next
                }
                val updated = rules.values.sortedBy { it.packageName }
                writeLocked(updated)
                cachedRules = updated
            }
        }

    override suspend fun decision(packageName: String, capability: AppCapability): AppAccessDecision =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val rule = (cachedRules ?: readLocked().also { cachedRules = it }).firstOrNull { it.packageName == packageName }
                AppAccessRules.decision(rule, capability)
            }
        }

    private fun readLocked(): List<AppAccessRule> {
        if (!file.isFile) return emptyList()
        val sealed = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        val plain = secretBox.open(sealed)
        if (plain == null) {
            moveBrokenAside()
            return emptyList()
        }
        val stored = runCatching { json.decodeFromString<StoredPolicy>(plain) }.getOrNull()
        if (stored == null || stored.version != 1) {
            moveBrokenAside()
            return emptyList()
        }
        return stored.rules.mapNotNull { row ->
            if (!PACKAGE_NAME.matches(row.packageName)) null
            else AppAccessRule(row.packageName, row.screenRead, row.screenControl)
        }
    }

    private fun writeLocked(rules: List<AppAccessRule>) {
        file.parentFile?.mkdirs()
        val payload = StoredPolicy(
            rules = rules.map { StoredRule(it.packageName, it.screenRead, it.screenControl) },
        )
        val sealed = secretBox.seal(json.encodeToString(payload))
        val temp = File(file.parentFile, file.name + ".new")
        temp.writeText(sealed)
        try {
            AtomicFileWriter.replace(temp, file)
        } catch (e: Exception) {
            temp.delete()
            throw IllegalStateException("Cannot save app access policy", e)
        }
    }

    private fun moveBrokenAside() {
        val aside = File(file.parentFile, "${file.name}.broken-${System.currentTimeMillis()}")
        runCatching { file.renameTo(aside) }
    }

    private companion object {
        val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    }
}
