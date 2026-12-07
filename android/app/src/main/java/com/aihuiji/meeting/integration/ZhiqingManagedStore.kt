package com.aihuiji.meeting.integration

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Read/write surface for managed state — real store is Keystore-backed; tests use an in-memory impl. */
interface ZhiqingManagedStateStore {
    fun read(): ZhiqingManagedState
    fun commit(next: ZhiqingManagedState): Boolean
}

/**
 * Atomic Keystore-encrypted persistence for the 智擎 managed snapshot.
 * Failure leaves the previous committed state intact.
 */
class ZhiqingManagedStore(context: Context) : ZhiqingManagedStateStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Synchronized
    override fun read(): ZhiqingManagedState {
        val blob = prefs.getString(KEY, null) ?: return ZhiqingManagedState()
        return decrypt(blob)?.let { raw ->
            runCatching { json.decodeFromString(ZhiqingManagedState.serializer(), raw) }.getOrNull()
        } ?: ZhiqingManagedState()
    }

    /**
     * Persist [next] only if encryption + round-trip decode succeeds.
     * Returns false on failure without mutating the previous blob.
     */
    @Synchronized
    override fun commit(next: ZhiqingManagedState): Boolean = runCatching {
        val encoded = json.encodeToString(ZhiqingManagedState.serializer(), next)
        val cipherText = encrypt(encoded) ?: return false
        val roundTrip = decrypt(cipherText)?.let {
            runCatching { json.decodeFromString(ZhiqingManagedState.serializer(), it) }.getOrNull()
        } ?: return false
        val roundTripEncoded = json.encodeToString(ZhiqingManagedState.serializer(), roundTrip)
        if (roundTripEncoded != encoded) return false
        prefs.edit().putString(KEY, cipherText).commit()
    }.getOrDefault(false)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val blob = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(blob, Base64.NO_WRAP)
    }.getOrNull()

    private fun decrypt(encoded: String): String? = runCatching {
        val blob = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 0, IV_LEN))
        String(cipher.doFinal(blob, IV_LEN, blob.size - IV_LEN), Charsets.UTF_8)
    }.getOrNull()

    private companion object {
        const val PREFS = "zhiqing_managed"
        const val KEY = "state"
        const val ALIAS = "aihuiji_zhiqing_managed"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LEN = 12
    }
}

/** In-memory store for unit tests (no Android Keystore). */
class InMemoryZhiqingManagedStore : ZhiqingManagedStateStore {
    @Volatile
    private var state = ZhiqingManagedState()
    @Volatile
    var failNextCommit: Boolean = false

    @Synchronized
    override fun read(): ZhiqingManagedState = state

    @Synchronized
    override fun commit(next: ZhiqingManagedState): Boolean {
        if (failNextCommit) {
            failNextCommit = false
            return false
        }
        state = next
        return true
    }
}
