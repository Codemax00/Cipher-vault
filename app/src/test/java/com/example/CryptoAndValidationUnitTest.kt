package com.example

import com.example.crypto.AesGcmCryptoEngine
import com.example.crypto.InMemoryRsaEnvelopeManager
import com.example.crypto.PassphraseCrypto
import com.example.crypto.PasswordStrengthLevel
import com.example.domain.InputValidator
import javax.crypto.AEADBadTagException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoAndValidationUnitTest {

    private val crypto = AesGcmCryptoEngine()

    @Test
    fun `email validation accepts valid addresses and rejects malformed inputs`() {
        assertTrue(InputValidator.validateEmail("researcher@university.edu").isValid)
        assertTrue(InputValidator.validateEmail("alice.sec+vault@example.co.uk").isValid)
        assertFalse(InputValidator.validateEmail("").isValid)
        assertFalse(InputValidator.validateEmail("not-an-email").isValid)
        assertFalse(InputValidator.validateEmail("user@domain").isValid)
        assertFalse(InputValidator.validateEmail("@example.com").isValid)
    }

    @Test
    fun `password policy enforces complexity and PBKDF2 hash verifies without plaintext`() {
        val weak = PassphraseCrypto.evaluateStrength("short")
        assertFalse(weak.isValid)
        assertEquals(PasswordStrengthLevel.WEAK, weak.level)

        val missingSpecial = PassphraseCrypto.evaluateStrength("StrongPass123")
        assertFalse(missingSpecial.isValid)

        val strong = PassphraseCrypto.evaluateStrength("CipherVault#2026!")
        assertTrue(strong.isValid)
        assertEquals(PasswordStrengthLevel.VERY_STRONG, strong.level)

        val hash = PassphraseCrypto.hashPassphrase("CipherVault#2026!".toCharArray())
        assertFalse(hash.contains("CipherVault#2026!"))
        assertTrue(PassphraseCrypto.verifyPassphrase("CipherVault#2026!".toCharArray(), hash))
        assertFalse(PassphraseCrypto.verifyPassphrase("WrongPass#2026!".toCharArray(), hash))
    }

    @Test
    fun `file metadata validator enforces 5MB ceiling and rejects empty or unsafe files`() {
        assertTrue(
            InputValidator.validateFileMetadata(
                fileName = "report_final.pdf",
                sizeBytes = 1024L * 512L,
                mimeType = "application/pdf",
                description = "Quarterly research findings"
            ).isValid
        )
        assertFalse(
            InputValidator.validateFileMetadata(
                fileName = "empty.txt",
                sizeBytes = 0L,
                mimeType = "text/plain"
            ).isValid
        )
        assertFalse(
            InputValidator.validateFileMetadata(
                fileName = "huge_video.bin",
                sizeBytes = AesGcmCryptoEngine.MAX_FILE_SIZE_BYTES + 1L,
                mimeType = "application/octet-stream"
            ).isValid
        )
        assertFalse(
            InputValidator.validateFileMetadata(
                fileName = "../traversal.txt",
                sizeBytes = 128L,
                mimeType = "text/plain"
            ).isValid
        )
    }

    @Test
    fun `AES-256-GCM encryption round-trip produces distinct ciphertext and verifies AAD`() {
        val plaintext = "Confidential Academic Thesis Payload — AES-256-GCM Test 2026".toByteArray()
        val aad = "file_roundtrip_01".toByteArray()

        val encrypted = crypto.encrypt(plaintext, aad = aad)
        assertFalse("Ciphertext must differ from plaintext", encrypted.ciphertext.contentEquals(plaintext))
        assertEquals(AesGcmCryptoEngine.IV_SIZE_BYTES, encrypted.iv.size)
        assertEquals(32, encrypted.rawKey.size)
        assertEquals(64, encrypted.ciphertextSha256.length)

        val decrypted = crypto.decrypt(
            ciphertext = encrypted.ciphertext,
            rawKey = encrypted.rawKey,
            iv = encrypted.iv,
            expectedSha256 = encrypted.ciphertextSha256,
            aad = aad
        )
        assertArrayEquals(plaintext, decrypted)
    }

    @Test(expected = AEADBadTagException::class)
    fun `AES-256-GCM decryption rejects wrong key`() {
        val plaintext = "Top Secret Data".toByteArray()
        val encrypted = crypto.encrypt(plaintext)
        val wrongKey = crypto.generateFileKey().encoded

        crypto.decrypt(
            ciphertext = encrypted.ciphertext,
            rawKey = wrongKey,
            iv = encrypted.iv
        )
    }

    @Test(expected = AEADBadTagException::class)
    fun `AES-256-GCM decryption rejects single-bit tampered ciphertext`() {
        val plaintext = "Integrity sensitive document".toByteArray()
        val encrypted = crypto.encrypt(plaintext)
        val tampered = encrypted.ciphertext.copyOf()
        tampered[0] = (tampered[0].toInt() xor 0x01).toByte()

        crypto.decrypt(
            ciphertext = tampered,
            rawKey = encrypted.rawKey,
            iv = encrypted.iv
        )
    }

    @Test(expected = SecurityException::class)
    fun `SHA-256 pre-decryption integrity guard rejects altered ciphertext`() {
        val plaintext = "Checksum verification test".toByteArray()
        val encrypted = crypto.encrypt(plaintext)
        val tampered = encrypted.ciphertext.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()

        crypto.decrypt(
            ciphertext = tampered,
            rawKey = encrypted.rawKey,
            iv = encrypted.iv,
            expectedSha256 = encrypted.ciphertextSha256
        )
    }

    @Test
    fun `repeated AES-256-GCM encryption generates unique nonces and ciphertexts`() {
        val plaintext = "Identical file bytes".toByteArray()
        val key = crypto.generateFileKey()
        val enc1 = crypto.encrypt(plaintext, secretKey = key)
        val enc2 = crypto.encrypt(plaintext, secretKey = key)

        assertNotEquals(enc1.ivBase64, enc2.ivBase64)
        assertFalse(enc1.ciphertext.contentEquals(enc2.ciphertext))
    }

    @Test
    fun `chunking and reassembly preserves large encrypted payloads across multiple chunks`() {
        val raw = ByteArray(900_000) { (it % 251).toByte() }
        val encrypted = crypto.encrypt(raw)
        val chunks = crypto.splitIntoBase64Chunks(encrypted.ciphertext)
        assertTrue("Expected at least 3 chunks for 900KB file", chunks.size >= 3)

        val reassembled = crypto.reassembleFromBase64Chunks(chunks)
        assertArrayEquals(encrypted.ciphertext, reassembled)

        val decrypted = crypto.decrypt(reassembled, encrypted.rawKey, encrypted.iv, encrypted.ciphertextSha256)
        assertArrayEquals(raw, decrypted)
    }

    @Test
    fun `RSA-2048 OAEP-SHA256 envelope wraps and unwraps AES key only for intended recipient`() {
        val envelopeManager = InMemoryRsaEnvelopeManager(crypto)
        val aliceKey = envelopeManager.getOrCreateUserKeyPair("alice")
        val bobKey = envelopeManager.getOrCreateUserKeyPair("bob")
        val aesKey = crypto.generateFileKey().encoded

        val wrappedForBob = envelopeManager.wrapAesKeyForPublicKey(aesKey, bobKey.publicKeyBase64)
        val unwrappedByBob = envelopeManager.unwrapAesKey("bob", wrappedForBob)
        assertArrayEquals(aesKey, unwrappedByBob)

        var aliceFailed = false
        try {
            envelopeManager.unwrapAesKey("alice", wrappedForBob)
        } catch (_: Exception) {
            aliceFailed = true
        }
        assertTrue("Wrong private key must fail to unwrap recipient envelope", aliceFailed)
        assertNotEquals(aliceKey.fingerprint, bobKey.fingerprint)
    }
}
