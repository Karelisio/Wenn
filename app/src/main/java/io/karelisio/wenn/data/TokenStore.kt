package io.karelisio.wenn.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.karelisio.wenn.domain.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Appareil appairé à un espace Duo (jeton Bearer délivré par le Worker). */
data class DeviceSession(
    val token: String,
    val memberId: String,
    val householdId: String,
    val role: Role,
)

@Serializable
private data class StoredSession(val token: String, val memberId: String, val householdId: String, val role: String)

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "session")

/**
 * Session de l'appareil, chiffrée (AES/GCM, clé non exportable dans l'Android
 * Keystore) dans un DataStore. Clé perdue ou contenu illisible : appareil
 * considéré comme non appairé (il suffit de le rejoindre avec un nouveau code).
 */
class TokenStore(context: Context) {
    private val store = context.sessionDataStore

    suspend fun load(): DeviceSession? = withContext(Dispatchers.IO) {
        val blob = runCatching { store.data.first()[SESSION] }.getOrNull() ?: return@withContext null
        val session = runCatching {
            val stored = Json.decodeFromString<StoredSession>(decrypt(blob))
            DeviceSession(
                token = stored.token,
                memberId = stored.memberId,
                householdId = stored.householdId,
                role = if (stored.role == Role.OWNER.name) Role.OWNER else Role.PARTNER,
            )
        }.getOrNull()
        if (session == null) {
            Log.w(TAG, "Session illisible : appareil considéré comme non appairé")
            clear()
        }
        session
    }

    suspend fun save(session: DeviceSession) = withContext(Dispatchers.IO) {
        val json = Json.encodeToString(
            StoredSession.serializer(),
            StoredSession(session.token, session.memberId, session.householdId, session.role.name),
        )
        val blob = encrypt(json)
        store.edit { it[SESSION] = blob }
    }

    suspend fun clear() {
        withContext(Dispatchers.IO) { runCatching { store.edit { it.remove(SESSION) } } }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val encoder = Base64.getEncoder()
        return encoder.encodeToString(cipher.iv) + ":" + encoder.encodeToString(encrypted)
    }

    private fun decrypt(blob: String): String {
        val (iv, encrypted) = blob.split(":").map { Base64.getDecoder().decode(it) }
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val key = keyStore.getKey(KEY_ALIAS, null) as? SecretKey ?: error("Clé absente")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    companion object {
        private const val TAG = "TokenStore"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "wenn_session_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private val SESSION = stringPreferencesKey("session")
    }
}
