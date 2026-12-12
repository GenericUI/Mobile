package com.nexustools.genericui.android

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.nexustools.genericui.exception.GenericUiException
import com.nexustools.genericui.exception.NativeUninitializedException
import com.nexustools.genericui.jvm.JvmIoExecutor
import com.nexustools.genericui.nativeimpl.system.SecureCredentialStoreNativeImpl
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android KeyStore (`AES/GCM/NoPadding`) + private [SharedPreferences] implementation of
 * [SecureCredentialStoreNativeImpl].
 */
internal class AndroidSecureCredentialStoreNativeImpl(
    override val serviceName: String,
    private val contextProvider: () -> Context? = { AndroidViewHandle.activeContext }
) : SecureCredentialStoreNativeImpl {

    private val lock = Any()
    private val serviceHash: String = sha256Hex(serviceName)
    private val keyAlias: String = "genericui.secure_credential.$serviceHash"
    private val prefsName: String = "genericui_secure_creds_$serviceHash"

    @Volatile
    private var disposedState: Boolean = false

    override val isDisposed: Boolean
        get() = disposedState

    override suspend fun get(account: String): String? = JvmIoExecutor.runOnIo(
        isOnMainThread = ::isOnMainThread
    ) {
        synchronized(lock) {
            ensureNotDisposed()
            val prefs = resolveSharedPreferences()
            val entryKey = accountPreferenceKey(account)
            val encoded = prefs.getString(entryKey, null) ?: return@synchronized null
            val payload = try {
                Base64.decode(encoded, Base64.DEFAULT)
            } catch (e: IllegalArgumentException) {
                throw GenericUiException(
                    "Corrupted Base64 credential payload for '$serviceName/$account': ${e.message}",
                    e
                )
            }
            if (payload.size < GCM_IV_LENGTH_BYTES + GCM_MIN_TAG_BYTES) {
                throw GenericUiException(
                    "Corrupted encrypted credential length (${payload.size}) for '$serviceName/$account'."
                )
            }
            val iv = payload.copyOfRange(0, GCM_IV_LENGTH_BYTES)
            val ciphertext = payload.copyOfRange(GCM_IV_LENGTH_BYTES, payload.size)
            try {
                val secretKey = getOrCreateSecretKey(createIfMissing = false)
                    ?: throw GenericUiException(
                        "AndroidKeyStore key '$keyAlias' is missing for stored credential '$serviceName/$account'."
                    )
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                val plainBytes = cipher.doFinal(ciphertext)
                String(plainBytes, Charsets.UTF_8)
            } catch (e: GenericUiException) {
                throw e
            } catch (e: GeneralSecurityException) {
                throw GenericUiException(
                    "AndroidKeyStore decryption failed for '$serviceName/$account': ${e.message}",
                    e
                )
            } catch (e: IOException) {
                throw GenericUiException(
                    "AndroidKeyStore access failed for '$serviceName/$account': ${e.message}",
                    e
                )
            }
        }
    }

    override suspend fun set(account: String, secret: String): Unit = JvmIoExecutor.runOnIo(
        isOnMainThread = ::isOnMainThread
    ) {
        synchronized(lock) {
            ensureNotDisposed()
            val prefs = resolveSharedPreferences()
            val entryKey = accountPreferenceKey(account)
            val encoded = try {
                val secretKey = getOrCreateSecretKey(createIfMissing = true)
                    ?: throw GenericUiException("Failed to resolve AndroidKeyStore key '$keyAlias'.")
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, secretKey)
                val iv = cipher.iv
                if (iv == null || iv.size != GCM_IV_LENGTH_BYTES) {
                    throw GenericUiException(
                        "Unexpected AES-GCM IV size (${iv?.size ?: -1}) from AndroidKeyStore for '$serviceName/$account'."
                    )
                }
                val ciphertext = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
                val payload = ByteArray(iv.size + ciphertext.size)
                System.arraycopy(iv, 0, payload, 0, iv.size)
                System.arraycopy(ciphertext, 0, payload, iv.size, ciphertext.size)
                Base64.encodeToString(payload, Base64.NO_WRAP)
            } catch (e: GenericUiException) {
                throw e
            } catch (e: GeneralSecurityException) {
                throw GenericUiException(
                    "AndroidKeyStore encryption failed for '$serviceName/$account': ${e.message}",
                    e
                )
            } catch (e: IOException) {
                throw GenericUiException(
                    "AndroidKeyStore initialization failed for '$serviceName/$account': ${e.message}",
                    e
                )
            }
            if (!prefs.edit().putString(entryKey, encoded).commit()) {
                throw GenericUiException("Failed committing credential entry '$serviceName/$account' to SharedPreferences.")
            }
        }
    }

    override suspend fun delete(account: String): Boolean = JvmIoExecutor.runOnIo(
        isOnMainThread = ::isOnMainThread
    ) {
        synchronized(lock) {
            ensureNotDisposed()
            val prefs = resolveSharedPreferences()
            val entryKey = accountPreferenceKey(account)
            if (!prefs.contains(entryKey)) {
                return@synchronized false
            }
            if (!prefs.edit().remove(entryKey).commit()) {
                throw GenericUiException("Failed deleting credential entry '$serviceName/$account' from SharedPreferences.")
            }
            true
        }
    }

    override fun dispose() {
        disposedState = true
    }

    private fun ensureNotDisposed() {
        if (disposedState) {
            throw GenericUiException("AndroidSecureCredentialStoreNativeImpl for '$serviceName' has been disposed.")
        }
    }

    private fun resolveSharedPreferences(): SharedPreferences {
        val ctx = AndroidActivityRegistry.resolveActiveActivity()
            ?: AndroidViewHandle.activeContext
            ?: contextProvider()
            ?: AndroidPreferenceStoreImpl.applicationContext
            ?: throw NativeUninitializedException("AndroidSecureCredentialStore", "secureCredentialStore")
        return ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    }

    private fun getOrCreateSecretKey(createIfMissing: Boolean): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply {
            load(null)
        }
        if (keyStore.containsAlias(keyAlias)) {
            val existing = keyStore.getKey(keyAlias, null) as? SecretKey
            if (existing != null) {
                return existing
            }
            val entry = keyStore.getEntry(keyAlias, null)
            if (entry is KeyStore.SecretKeyEntry) {
                return entry.secretKey
            }
            throw GenericUiException("AndroidKeyStore alias '$keyAlias' does not hold a SecretKey.")
        }
        if (!createIfMissing) {
            return null
        }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_SIZE_BITS)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun accountPreferenceKey(account: String): String =
        "cred_${sha256Hex(account)}"

    private fun isOnMainThread(): Boolean {
        return try {
            val mainLooper = Looper.getMainLooper()
            mainLooper != null && Thread.currentThread() === mainLooper.thread
        } catch (_: SecurityException) {
            false
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE: String = "AndroidKeyStore"
        const val AES_GCM_TRANSFORMATION: String = "AES/GCM/NoPadding"
        const val AES_KEY_SIZE_BITS: Int = 256
        const val GCM_IV_LENGTH_BYTES: Int = 12
        const val GCM_MIN_TAG_BYTES: Int = 16
        const val GCM_TAG_BITS: Int = 128

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                sb.append(HEX_CHARS[v ushr 4])
                sb.append(HEX_CHARS[v and 0x0F])
            }
            return sb.toString()
        }

        val HEX_CHARS: CharArray = "0123456789abcdef".toCharArray()
    }
}
