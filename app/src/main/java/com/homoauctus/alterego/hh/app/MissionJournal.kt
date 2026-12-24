package com.homoauctus.alterego.hh.app

import android.content.Context
import com.homoauctus.alterego.hh.security.AtomicFileWriter
import com.homoauctus.alterego.hh.security.KeystoreSecretBox
import com.homoauctus.alterego.hh.security.SecretBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class MissionState { RUNNING, FINISHED, FAILED, CANCELLED, INTERRUPTED }

/** Stored mission metadata only. Task text, tool arguments, model responses and screen contents are never persisted. */
@Serializable
data class MissionRecord(
    val id: String,
    val conversationId: Long?,
    val source: String,
    val startedAt: Long,
    val updatedAt: Long,
    val state: MissionState,
    val checkpointCount: Int = 0,
)

interface MissionJournal {
    suspend fun start(id: String, conversationId: Long?, source: String)
    suspend fun attachConversation(id: String, conversationId: Long)
    suspend fun checkpoint(id: String)
    suspend fun finish(id: String, state: MissionState)
    suspend fun recent(limit: Int = 30): List<MissionRecord>
    suspend fun markAbandonedRuns(): Int
    suspend fun clear()
}

/** Encrypted mission ledger. It records safe checkpoints but never automatically replays an interrupted action. */
class EncryptedMissionJournal internal constructor(
    private val file: File,
    private val secretBox: SecretBox,
    private val maxRecords: Int = 50,
) : MissionJournal {
    constructor(
        context: Context,
        secretBox: SecretBox = KeystoreSecretBox("alteregohh_mission_journal"),
        maxRecords: Int = 50,
    ) : this(File(context.applicationContext.filesDir, "security/mission-journal.v1"), secretBox, maxRecords)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun start(id: String, conversationId: Long?, source: String) = mutate { rows ->
        val now = System.currentTimeMillis()
        (rows.filterNot { it.id == id } + MissionRecord(id, conversationId, source.take(24), now, now, MissionState.RUNNING)).takeLast(maxRecords)
    }

    override suspend fun attachConversation(id: String, conversationId: Long) = mutate { rows ->
        rows.map { if (it.id == id && it.state == MissionState.RUNNING) it.copy(conversationId = conversationId, updatedAt = System.currentTimeMillis()) else it }
    }

    override suspend fun checkpoint(id: String) = mutate { rows ->
        rows.map { if (it.id == id && it.state == MissionState.RUNNING) it.copy(checkpointCount = it.checkpointCount + 1, updatedAt = System.currentTimeMillis()) else it }
    }

    override suspend fun finish(id: String, state: MissionState) {
        require(state != MissionState.RUNNING && state != MissionState.INTERRUPTED)
        mutate { rows -> rows.map { if (it.id == id && it.state == MissionState.RUNNING) it.copy(state = state, updatedAt = System.currentTimeMillis()) else it } }
    }

    override suspend fun recent(limit: Int): List<MissionRecord> = withContext(Dispatchers.IO) {
        require(limit in 1..maxRecords)
        mutex.withLock { readLocked().takeLast(limit).asReversed() }
    }

    override suspend fun markAbandonedRuns(): Int {
        var count = 0
        mutate { rows ->
            val now = System.currentTimeMillis()
            rows.map { row ->
                if (row.state == MissionState.RUNNING) {
                    count++
                    row.copy(state = MissionState.INTERRUPTED, updatedAt = now)
                } else row
            }
        }
        return count
    }

    private suspend fun mutate(change: (List<MissionRecord>) -> List<MissionRecord>) = withContext(Dispatchers.IO) {
        mutex.withLock { writeLocked(change(readLocked()).takeLast(maxRecords)) }
    }

    private fun readLocked(): List<MissionRecord> {
        if (!file.isFile) return emptyList()
        val sealed = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        val plain = secretBox.open(sealed)
        if (plain == null) {
            moveBrokenAside()
            return emptyList()
        }
        val decoded = runCatching { json.decodeFromString<List<MissionRecord>>(plain) }.getOrNull()
        if (decoded == null) {
            moveBrokenAside()
            return emptyList()
        }
        return decoded
    }

    private fun moveBrokenAside() {
        val aside = File(file.parentFile, "${file.name}.broken-${System.currentTimeMillis()}")
        runCatching { file.renameTo(aside) }
    }

    private fun writeLocked(rows: List<MissionRecord>) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".new")
        temp.writeText(secretBox.seal(json.encodeToString(rows)))
        try {
            AtomicFileWriter.replace(temp, file)
        } catch (e: Exception) {
            temp.delete()
            throw IllegalStateException("Cannot persist mission journal", e)
        }
    }
    override suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val related = file.parentFile?.listFiles().orEmpty().filter {
                it.name == file.name || it.name.startsWith(file.name + ".")
            }
            related.forEach { if (it.exists() && !it.delete()) throw IllegalStateException("Cannot clear mission journal") }
        }
    }

}
