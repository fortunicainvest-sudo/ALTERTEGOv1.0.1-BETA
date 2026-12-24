package com.homoauctus.alterego.hh.chat

import android.content.Context
import android.util.Log
import net.sqlcipher.database.SQLiteDatabase
import net.sqlcipher.database.SQLiteOpenHelper
import java.io.File
import java.io.IOException

/**
 * The one open helper for `chat.db`, shared by conversations, memories, app tips and search, so a single
 * connection pool serves the file and every table upgrades together ([ChatDbSchema]).
 *
 * Backed by SQLCipher: this file can hold text read out of other apps' screens (messages, notifications...),
 * which deserves at-rest protection. [passphrase] comes from [DbPassphrase].
 */
class ChatDb private constructor(context: Context, private val passphrase: String) :
    SQLiteOpenHelper(context, NAME, null, ChatDbSchema.VERSION) {

    val readable: SQLiteDatabase get() = getReadableDatabase(passphrase)
    val writable: SQLiteDatabase get() = getWritableDatabase(passphrase)

    override fun onCreate(db: SQLiteDatabase) {
        ChatDbSchema.create.forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        ChatDbSchema.migrations(oldVersion, newVersion).forEach(db::execSQL)
    }

    companion object {
        const val NAME = "chat.db"
        private const val TAG = "ChatDb"
        private const val PLAIN_HEADER = "SQLite format 3\u0000"

        @Volatile private var instance: ChatDb? = null

        fun get(context: Context): ChatDb =
            instance ?: synchronized(this) {
                instance ?: run {
                    val app = context.applicationContext
                    SQLiteDatabase.loadLibs(app) // Required once before any SQLCipher access.
                    val passphrase = DbPassphrase.of(app)
                    migratePlaintextIfNeeded(app, passphrase)
                    ChatDb(app, passphrase).also { instance = it }
                }
            }

        /**
         * A `chat.db` written by 0.3.0 is an unencrypted SQLite file. SQLCipher cannot open it, so it is
         * exported into an encrypted copy with `sqlcipher_export`, then swapped in. The plaintext file is kept
         * as a backup until the swap succeeds, and removed afterwards. Any failure throws and leaves the
         * original file untouched, so no conversation is lost.
         */
        internal fun migratePlaintextIfNeeded(context: Context, passphrase: String) {
            val file = context.getDatabasePath(NAME)
            val encrypted = File(file.parentFile, "$NAME.enc")
            val backup = File(file.parentFile, "$NAME.plain-backup")

            // The app was killed between the two renames below: chat.db is gone but the plaintext backup is intact.
            // Put it back and migrate again, instead of letting an empty database replace the user's history.
            if (!file.exists() && backup.isFile) backup.renameTo(file)

            if (!file.isFile || !isPlaintext(file)) return

            val started = System.nanoTime()
            val plainBytes = file.length()
            encrypted.delete()

            val plain = SQLiteDatabase.openDatabase(file.absolutePath, "", null, SQLiteDatabase.OPEN_READWRITE)
            try {
                val version = plain.rawQuery("PRAGMA user_version", null).use { c ->
                    if (c.moveToFirst()) c.getInt(0) else 0
                }
                plain.rawExecSQL("ATTACH DATABASE '${encrypted.absolutePath}' AS encrypted KEY '$passphrase'")
                plain.rawQuery("SELECT sqlcipher_export('encrypted')", null).use { it.moveToFirst() }
                plain.rawExecSQL("PRAGMA encrypted.user_version = $version")
                plain.rawExecSQL("DETACH DATABASE encrypted")
            } finally {
                plain.close()
            }

            // Swap: original -> backup, encrypted -> chat.db. If the second rename fails, the backup restores it.
            backup.delete()
            if (!file.renameTo(backup)) throw IOException("Cannot move plaintext chat.db aside")
            if (!encrypted.renameTo(file)) {
                backup.renameTo(file)
                throw IOException("Cannot install encrypted chat.db; plaintext database restored")
            }
            backup.delete()
            for (suffix in listOf("-wal", "-shm", "-journal")) File(file.path + suffix).delete()
            Log.i(TAG, "chat.db migrated to SQLCipher: $plainBytes bytes in ${(System.nanoTime() - started) / 1_000_000} ms")
        }

        private fun isPlaintext(file: File): Boolean = try {
            file.inputStream().use { input ->
                val header = ByteArray(PLAIN_HEADER.length)
                input.read(header) == header.size && String(header, Charsets.US_ASCII) == PLAIN_HEADER
            }
        } catch (e: IOException) {
            false
        }
    }
}
