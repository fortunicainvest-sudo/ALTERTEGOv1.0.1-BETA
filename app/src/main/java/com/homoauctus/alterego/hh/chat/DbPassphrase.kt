package com.homoauctus.alterego.hh.chat

import android.content.Context
import android.util.Base64
import com.homoauctus.alterego.hh.security.KeystoreSecretBox
import java.security.SecureRandom

/**
 * The passphrase SQLCipher opens `chat.db` with. A random value generated once per install, sealed via the
 * Keystore-backed [KeystoreSecretBox] and kept in its own private preferences file: never in plain text,
 * never hard-coded.
 *
 * If a sealed passphrase exists but cannot be opened (Keystore key lost, e.g. after a restore on another
 * device), this throws instead of generating a new one: a new passphrase would silently make the existing
 * encrypted database unreadable.
 */
object DbPassphrase {
    private const val PREFS = "alteregohh_db_prefs"
    private const val KEY = "db_passphrase"
    private const val KEYSTORE_ALIAS = "alteregohh_db_passphrase"
    private const val KEY_BYTES = 32

    fun of(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val box = KeystoreSecretBox(KEYSTORE_ALIAS)

        val stored = prefs.getString(KEY, null)
        if (stored != null) {
            return box.open(stored)
                ?: throw IllegalStateException("chat.db passphrase cannot be unsealed; the Keystore key may have been lost")
        }

        val generated = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        val passphrase = Base64.encodeToString(generated, Base64.NO_WRAP)
        prefs.edit().putString(KEY, box.seal(passphrase)).apply()
        return passphrase
    }
}
