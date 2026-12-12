package com.nexustools.genericui.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.util.Base64
import com.nexustools.genericui.exception.GenericUiException
import com.nexustools.genericui.tests.android.AndroidHostTestKit
import com.nexustools.genericui.util.SecureCredentialStore
import com.nexustools.knode.jest.dsl.JestSuite
import com.nexustools.knode.jest.dsl.JestSuiteNode
import com.nexustools.knode.jest.dsl.jestSuite
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.MessageDigest
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

@JestSuite
val androidSecureCredentialStoreSuite: JestSuiteNode = jestSuite("AndroidSecureCredentialStoreTest") {
    lateinit var context: Context

    beforeEach {
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidViewHandle.activeContext = null
        context = AndroidHostTestKit.application()
    }

    afterEach {
        AndroidPreferenceStoreImpl.applicationContext = null
        AndroidViewHandle.activeContext = null
    }

    it("fails fast without fake fallback when AndroidKeyStore provider is unavailable in Robolectric") {
        expect(Security.getProvider("AndroidKeyStore")).toBeNull()

        val factory = AndroidNativeFactory(context)
        expect(factory.supportsSecureCredentialStore).toBe(true)

        val service = "GenericUI.AndroidKeyStoreAbsent.${System.nanoTime()}"
        val account = "openai-key"
        val store = SecureCredentialStore(serviceName = service, factory = factory)
        expect(store.isAvailable).toBe(true)

        try {
            expect(store.get(account)).toBeNull()
            expect(store.delete(account)).toBe(false)

            var failure: GenericUiException? = null
            try {
                store.set(account, "sk-android-initial")
            } catch (e: GenericUiException) {
                failure = e
            }
            expect(failure).toBeNotNull()
            expect(failure?.message?.contains("AndroidKeyStore") == true).toBe(true)
        } finally {
            store.dispose()
        }
    }

    it("encrypts, persists in private SharedPreferences, rotates, detects corruption, and deletes credentials when AndroidKeyStore provider is present") {
        val provider = createTestAndroidKeyStoreProvider()
        Security.addProvider(provider)

        val factory = AndroidNativeFactory(context)
        val service = "GenericUI.AndroidKeyStorePresent.${System.nanoTime()}"
        val account = "openai-key"
        val store = SecureCredentialStore(serviceName = service, factory = factory)

        try {
            expect(store.isAvailable).toBe(true)
            expect(store.get(account)).toBeNull()
            expect(store.delete(account)).toBe(false)

            store.set(account, "sk-android-initial")
            expect(store.get(account)).toBe("sk-android-initial")

            val prefsName = "genericui_secure_creds_${sha256Hex(service)}"
            val entryKey = "cred_${sha256Hex(account)}"
            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            val storedPayload = prefs.getString(entryKey, null)
            expect(storedPayload).toBeNotNull()
            expect(storedPayload != "sk-android-initial").toBe(true)
            expect(storedPayload?.contains("sk-android-initial") == true).toBe(false)

            store.set(account, "sk-android-rotated")
            expect(store.get(account)).toBe("sk-android-rotated")

            prefs.edit().putString(entryKey, "A").commit()
            var corruptBase64Error: GenericUiException? = null
            try {
                store.get(account)
            } catch (e: GenericUiException) {
                corruptBase64Error = e
            }
            expect(corruptBase64Error).toBeNotNull()
            expect(corruptBase64Error?.message?.contains("Corrupted Base64") == true).toBe(true)

            val shortEncoded = Base64.encodeToString(byteArrayOf(1, 2, 3), Base64.NO_WRAP)
            prefs.edit().putString(entryKey, shortEncoded).commit()
            var shortPayloadError: GenericUiException? = null
            try {
                store.get(account)
            } catch (e: GenericUiException) {
                shortPayloadError = e
            }
            expect(shortPayloadError).toBeNotNull()
            expect(shortPayloadError?.message?.contains("Corrupted encrypted credential length") == true).toBe(true)

            val tamperedBytes = ByteArray(32) { it.toByte() }
            val tamperedEncoded = Base64.encodeToString(tamperedBytes, Base64.NO_WRAP)
            prefs.edit().putString(entryKey, tamperedEncoded).commit()
            var tamperedError: GenericUiException? = null
            try {
                store.get(account)
            } catch (e: GenericUiException) {
                tamperedError = e
            }
            expect(tamperedError).toBeNotNull()
            expect(tamperedError?.message?.contains("AndroidKeyStore decryption failed") == true).toBe(true)

            expect(store.delete(account)).toBe(true)
            expect(store.get(account)).toBeNull()
            expect(store.delete(account)).toBe(false)
        } finally {
            store.delete(account)
            store.dispose()
            Security.removeProvider(provider.name)
        }
    }
}

private fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString(separator = "") { b ->
        ((b.toInt() and 0xFF) + 0x100).toString(16).substring(1)
    }
}

@Suppress("DEPRECATION")
private fun createTestAndroidKeyStoreProvider(): Provider {
    val keyEntries = ConcurrentHashMap<String, SecretKey>()
    return object : Provider("AndroidKeyStore", 1.0, "Test-only in-memory AndroidKeyStore provider") {
        init {
            putService(
                object : Service(
                    this,
                    "KeyStore",
                    "AndroidKeyStore",
                    TestAndroidKeyStoreSpi::class.java.name,
                    null,
                    null
                ) {
                    override fun newInstance(constructorParameter: Any?): Any =
                        TestAndroidKeyStoreSpi(keyEntries)
                }
            )
            putService(
                object : Service(
                    this,
                    "KeyGenerator",
                    "AES",
                    TestAndroidKeyGeneratorSpi::class.java.name,
                    null,
                    null
                ) {
                    override fun newInstance(constructorParameter: Any?): Any =
                        TestAndroidKeyGeneratorSpi(keyEntries)
                }
            )
        }
    }
}

private class TestAndroidKeyStoreSpi(
    private val keyEntries: ConcurrentHashMap<String, SecretKey>
) : KeyStoreSpi() {
    override fun engineGetKey(alias: String?, password: CharArray?): Key? =
        if (alias != null) keyEntries[alias] else null

    override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null

    override fun engineGetCertificate(alias: String?): Certificate? = null

    override fun engineGetCreationDate(alias: String?): Date? =
        if (alias != null && keyEntries.containsKey(alias)) Date(0L) else null

    override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out Certificate>?) {
        if (alias != null && key is SecretKey) {
            keyEntries[alias] = key
        }
    }

    override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) = Unit

    override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) = Unit

    override fun engineDeleteEntry(alias: String?) {
        if (alias != null) {
            keyEntries.remove(alias)
        }
    }

    override fun engineAliases(): Enumeration<String> = Collections.enumeration(keyEntries.keys)

    override fun engineContainsAlias(alias: String?): Boolean =
        alias != null && keyEntries.containsKey(alias)

    override fun engineSize(): Int = keyEntries.size

    override fun engineIsKeyEntry(alias: String?): Boolean =
        alias != null && keyEntries.containsKey(alias)

    override fun engineIsCertificateEntry(alias: String?): Boolean = false

    override fun engineGetCertificateAlias(cert: Certificate?): String? = null

    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit

    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
}

private class TestAndroidKeyGeneratorSpi(
    private val keyEntries: ConcurrentHashMap<String, SecretKey>
) : KeyGeneratorSpi() {
    private var alias: String = ""
    private var keySize: Int = 256

    override fun engineInit(random: SecureRandom?) = Unit

    override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
        val spec = params as? KeyGenParameterSpec
            ?: throw IllegalArgumentException("Expected KeyGenParameterSpec, got ${params?.javaClass?.name}")
        alias = spec.keystoreAlias
        keySize = if (spec.keySize > 0) spec.keySize else 256
    }

    override fun engineInit(keysize: Int, random: SecureRandom?) {
        keySize = keysize
    }

    override fun engineGenerateKey(): SecretKey {
        val key = KeyGenerator.getInstance("AES").apply {
            init(keySize)
        }.generateKey()
        if (alias.isNotEmpty()) {
            keyEntries[alias] = key
        }
        return key
    }
}
