package com.example.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PublicKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

data class PublicKeyIdentity(
    val publicKeyBase64: String,
    val fingerprint: String,
    val algorithm: String = KeystoreEnvelopeManager.WRAP_TRANSFORMATION
)

/**
 * Abstraction for envelope key wrapping/unwrapping so production code uses AndroidKeyStore
 * while JVM unit tests can exercise real RSA-2048 OAEP-SHA256 cryptography deterministically.
 */
interface EnvelopeKeyManager {
    fun getOrCreateUserKeyPair(userId: String): PublicKeyIdentity
    fun hasLocalPrivateKey(userId: String): Boolean
    fun wrapAesKeyForPublicKey(rawAesKey: ByteArray, recipientPublicKeyBase64: String): String
    fun unwrapAesKey(userId: String, wrappedKeyBase64: String): ByteArray
    fun deleteLocalKeyPair(userId: String)
}

/**
 * Hardware-backed Android Keystore RSA-2048 OAEP-SHA256 envelope manager.
 * Private keys never leave AndroidKeyStore; only X.509 public keys and RSA-wrapped AES key
 * envelopes are stored in Cloud Firestore.
 */
class KeystoreEnvelopeManager(
    private val cryptoEngine: AesGcmCryptoEngine = AesGcmCryptoEngine()
) : EnvelopeKeyManager {

    companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val WRAP_TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
        private const val KEY_ALIAS_PREFIX = "ciphervault_rsa_envelope_"
        private const val RSA_KEY_SIZE = 2048

        // MGF1 with SHA-1 paired with SHA-256 digest is universally supported by AndroidKeyStore API 24-36.
        fun oaepSpec(): OAEPParameterSpec = OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA1,
            PSource.PSpecified.DEFAULT
        )
    }

    private fun aliasFor(userId: String): String = "$KEY_ALIAS_PREFIX$userId"

    override fun hasLocalPrivateKey(userId: String): Boolean {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.containsAlias(aliasFor(userId))
    }

    override fun getOrCreateUserKeyPair(userId: String): PublicKeyIdentity {
        val alias = aliasFor(userId)
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val publicKey: PublicKey = if (keyStore.containsAlias(alias)) {
            keyStore.getCertificate(alias)?.publicKey
                ?: generateAndStoreKeyPair(alias).public
        } else {
            generateAndStoreKeyPair(alias).public
        }
        val encoded = publicKey.encoded
        return PublicKeyIdentity(
            publicKeyBase64 = Base64.getEncoder().encodeToString(encoded),
            fingerprint = cryptoEngine.formatPublicKeyFingerprint(encoded)
        )
    }

    private fun generateAndStoreKeyPair(alias: String): KeyPair {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(RSA_KEY_SIZE)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
            .build()
        generator.initialize(spec)
        return generator.generateKeyPair()
    }

    override fun wrapAesKeyForPublicKey(rawAesKey: ByteArray, recipientPublicKeyBase64: String): String {
        require(rawAesKey.size == AesGcmCryptoEngine.KEY_SIZE_BITS / 8) {
            "Expected 256-bit AES key for envelope wrapping."
        }
        val pubBytes = Base64.getDecoder().decode(recipientPublicKeyBase64)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(pubBytes))
        val cipher = Cipher.getInstance(WRAP_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, publicKey, oaepSpec())
        val wrapped = cipher.doFinal(rawAesKey)
        return Base64.getEncoder().encodeToString(wrapped)
    }

    override fun unwrapAesKey(userId: String, wrappedKeyBase64: String): ByteArray {
        val alias = aliasFor(userId)
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (!keyStore.containsAlias(alias)) {
            throw IllegalStateException(
                "Device private encryption key not found in Android Keystore. " +
                    "If you switched devices or cleared app data, ask the file owner to re-share the file."
            )
        }
        val entry = keyStore.getEntry(alias, null) as? KeyStore.PrivateKeyEntry
            ?: throw IllegalStateException("Android Keystore private key entry could not be accessed.")
        val wrappedBytes = Base64.getDecoder().decode(wrappedKeyBase64)
        val cipher = Cipher.getInstance(WRAP_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, entry.privateKey, oaepSpec())
        return cipher.doFinal(wrappedBytes)
    }

    override fun deleteLocalKeyPair(userId: String) {
        val alias = aliasFor(userId)
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
    }
}

/**
 * Pure JCA RSA-2048 OAEP-SHA256 implementation for deterministic JVM unit tests
 * without requiring AndroidKeyStore hardware runtime.
 */
class InMemoryRsaEnvelopeManager(
    private val cryptoEngine: AesGcmCryptoEngine = AesGcmCryptoEngine()
) : EnvelopeKeyManager {
    private val pairs = mutableMapOf<String, KeyPair>()

    override fun hasLocalPrivateKey(userId: String): Boolean = pairs.containsKey(userId)

    override fun getOrCreateUserKeyPair(userId: String): PublicKeyIdentity {
        val pair = pairs.getOrPut(userId) {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            kpg.generateKeyPair()
        }
        val encoded = pair.public.encoded
        return PublicKeyIdentity(
            publicKeyBase64 = Base64.getEncoder().encodeToString(encoded),
            fingerprint = cryptoEngine.formatPublicKeyFingerprint(encoded)
        )
    }

    override fun wrapAesKeyForPublicKey(rawAesKey: ByteArray, recipientPublicKeyBase64: String): String {
        val pubBytes = Base64.getDecoder().decode(recipientPublicKeyBase64)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(pubBytes))
        val cipher = Cipher.getInstance(KeystoreEnvelopeManager.WRAP_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, publicKey, KeystoreEnvelopeManager.oaepSpec())
        return Base64.getEncoder().encodeToString(cipher.doFinal(rawAesKey))
    }

    override fun unwrapAesKey(userId: String, wrappedKeyBase64: String): ByteArray {
        val pair = pairs[userId]
            ?: throw IllegalStateException("Private key missing for user $userId")
        val wrappedBytes = Base64.getDecoder().decode(wrappedKeyBase64)
        val cipher = Cipher.getInstance(KeystoreEnvelopeManager.WRAP_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, pair.private, KeystoreEnvelopeManager.oaepSpec())
        return cipher.doFinal(wrappedBytes)
    }

    override fun deleteLocalKeyPair(userId: String) {
        pairs.remove(userId)
    }
}
