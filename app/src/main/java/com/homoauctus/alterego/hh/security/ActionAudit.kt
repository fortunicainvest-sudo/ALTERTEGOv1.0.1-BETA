package com.homoauctus.alterego.hh.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** An audit record deliberately stores tool metadata only, never prompt text, tool arguments or screen contents. */
@Serializable
data class ActionAuditRecord(
    val timestampMs: Long,
    val tool: String,
    val packageName: String?,
    val outcome: AuditOutcome,
    val durationMs: Long,
)

@Serializable
enum class AuditOutcome { SUCCEEDED, BLOCKED_OR_DECLINED, FAILED, CANCELLED }

interface ActionAudit {
    suspend fun record(record: ActionAuditRecord)
    suspend fun recent(limit: Int = 100): List<ActionAuditRecord>
    suspend fun clear()
}

/** AES-GCM encrypted append-only action history, bounded to avoid unbounded private-storage growth. */
class EncryptedActionAudit internal constructor(
    private val file: File,
    private val secretBox: SecretBox,
    private val maxRecords: Int = 2_000,
) : ActionAudit {
    constructor(
        context: Context,
        secretBox: SecretBox = KeystoreSecretBox("alteregohh_action_audit"),
        maxRecords: Int = 2_000,
    ) : this(File(context.applicationContext.filesDir, "security/action-audit.v1.jsonl"), secretBox, maxRecords)
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun record(record: ActionAuditRecord) = withContext(Dispatchers.IO) {
        require(record.tool.length <= 80)
        require(record.packageName == null || record.packageName.length <= 180)
        val sealed = secretBox.seal(json.encodeToString(record))
        synchronized(lock) {
            file.parentFile?.mkdirs()
            val lines = if (file.isFile) runCatching { file.readLines() }.getOrDefault(emptyList()) else emptyList()
            val next = (lines + sealed).takeLast(maxRecords.coerceAtLeast(100))
            val temp = File(file.parentFile, file.name + ".new")
            temp.writeText(next.joinToString(separator = "\n", postfix = "\n"))
            try {
                AtomicFileWriter.replace(temp, file)
            } catch (e: Exception) {
                temp.delete()
                throw IllegalStateException("Cannot persist action audit", e)
            }
        }
    }

    override suspend fun recent(limit: Int): List<ActionAuditRecord> = withContext(Dispatchers.IO) {
        require(limit in 1..500)
        synchronized(lock) {
            if (!file.isFile) return@synchronized emptyList()
            file.useLines { sequence ->
                sequence.toList().asReversed().asSequence().take(limit).mapNotNull { line ->
                    secretBox.open(line)?.let { plain -> runCatching { json.decodeFromString<ActionAuditRecord>(plain) }.getOrNull() }
                }.toList()
            }
        }
    }
    override suspend fun clear() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val related = file.parentFile?.listFiles().orEmpty().filter {
                it.name == file.name || it.name.startsWith(file.name + ".")
            }
            related.forEach { if (it.exists() && !it.delete()) throw IllegalStateException("Cannot clear action audit") }
        }
    }

}
