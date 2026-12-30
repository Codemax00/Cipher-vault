package com.example.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Result of a real AES-256-GCM encryption operation.
 * Ciphertext includes the 128-bit GCM authentication tag appended by the JCA provider.
 */
data class AesGcmEncryptionResult(
    val ciphertext: ByteArray,
    val iv: ByteArray,
    val rawKey: ByteArray,
    val ciphertextSha256: String,
    val algorithm: String = AesGcmCryptoEngine.ALGORITHM
) {
    val ivBase64: String
        get() = Base64.getEncoder().encodeToString(iv)
}

/**
 * Cryptographic engine implementing real AES-256-GCM authenticated encryption,
 * cryptographically secure random key & 96-bit nonce generation, SHA-256 integrity
 * digests, and deterministic ciphertext chunking for Firestore transport.
 */
class AesGcmCryptoEngine(
    private val secureRandom: SecureRandom = SecureRandom()
) {
    companion object {
        const val ALGORITHM = "AES/GCM/NoPadding"
        const val KEY_ALGORITHM = "AES"
        const val KEY_SIZE_BITS = 256
        const val IV_SIZE_BYTES = 12 // NIST SP 800-38D recommended 96-bit nonce
        const val TAG_SIZE_BITS = 128 // Full 16-byte GCM authentication tag
        const val CHUNK_SIZE_BYTES = 384 * 1024 // 384 KB binary -> ~512 KB Base64 (< 1 MB Firestore limit)
        const val MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L // 5 MB confirmed limit
    }

    fun generateFileKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KEY_ALGORITHM)
        generator.init(KEY_SIZE_BITS, secureRandom)
        return generator.generateKey()
    }

    fun generateNonce(): ByteArray {
        val iv = ByteArray(IV_SIZE_BYTES)
        secureRandom.nextBytes(iv)
        return iv
    }

    /**
     * Encrypts plaintext bytes using a fresh random 256-bit AES key and a fresh 96-bit GCM nonce.
     * Optional associated authenticated data (AAD) binds metadata such as fileId to the GCM tag.
     */
    fun encrypt(
        plaintext: ByteArray,
        secretKey: SecretKey = generateFileKey(),
        aad: ByteArray? = null
    ): AesGcmEncryptionResult {
        require(plaintext.isNotEmpty()) { "Cannot encrypt an empty file." }
        val iv = generateNonce()
        val cipher = Cipher.getInstance(ALGORITHM)
        val gcmSpec = GCMParameterSpec(TAG_SIZE_BITS, iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, gcmSpec)
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        val ciphertext = cipher.doFinal(plaintext)
        val sha256 = sha256Hex(ciphertext)
        return AesGcmEncryptionResult(
            ciphertext = ciphertext,
            iv = iv,
            rawKey = secretKey.encoded,
            ciphertextSha256 = sha256
        )
    }

    /**
     * Verifies ciphertext digest (if provided) and decrypts using AES-256-GCM.
     * Throws AEADBadTagException if ciphertext, IV, tag, AAD, or key was tampered with.
     */
    fun decrypt(
        ciphertext: ByteArray,
        rawKey: ByteArray,
        iv: ByteArray,
        expectedSha256: String? = null,
        aad: ByteArray? = null
    ): ByteArray {
        require(ciphertext.size > (TAG_SIZE_BITS / 8)) { "Encrypted payload is truncated or invalid." }
        require(rawKey.size == KEY_SIZE_BITS / 8) { "Invalid AES-256 key length." }
        require(iv.size == IV_SIZE_BYTES) { "Invalid GCM nonce length." }

        if (!expectedSha256.isNullOrBlank()) {
            val actualHash = sha256Hex(ciphertext)
            if (!MessageDigest.isEqual(actualHash.toByteArray(), expectedSha256.lowercase().toByteArray())) {
                throw SecurityException("Ciphertext SHA-256 integrity verification failed: file may be corrupted or tampered.")
            }
        }

        val secretKey = SecretKeySpec(rawKey, KEY_ALGORITHM)
        val cipher = Cipher.getInstance(ALGORITHM)
        val gcmSpec = GCMParameterSpec(TAG_SIZE_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)
        if (aad != null && aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(ciphertext)
    }

    fun splitIntoBase64Chunks(ciphertext: ByteArray, chunkSizeBytes: Int = CHUNK_SIZE_BYTES): List<String> {
        require(ciphertext.isNotEmpty()) { "Cannot chunk empty ciphertext." }
        require(chunkSizeBytes > 0) { "Chunk size must be positive." }
        val chunks = mutableListOf<String>()
        var offset = 0
        while (offset < ciphertext.size) {
            val end = minOf(offset + chunkSizeBytes, ciphertext.size)
            val slice = ciphertext.copyOfRange(offset, end)
            chunks.add(Base64.getEncoder().encodeToString(slice))
            offset = end
        }
        return chunks
    }

    fun reassembleFromBase64Chunks(base64Chunks: List<String>): ByteArray {
        require(base64Chunks.isNotEmpty()) { "No encrypted chunks provided for reassembly." }
        val decodedChunks = base64Chunks.map { Base64.getDecoder().decode(it) }
        val totalSize = decodedChunks.sumOf { it.size }
        val output = ByteArray(totalSize)
        var offset = 0
        for (chunk in decodedChunks) {
            System.arraycopy(chunk, 0, output, offset, chunk.size)
            offset += chunk.size
        }
        return output
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    fun hashNormalizedEmail(email: String): String {
        val normalized = email.trim().lowercase()
        return sha256Hex(normalized.toByteArray(Charsets.UTF_8))
    }

    fun formatPublicKeyFingerprint(publicKeyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKeyBytes)
        return digest.take(12).joinToString(":") { "%02X".format(it) }
    }
}
