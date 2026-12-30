package com.example.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class PasswordStrengthLevel(val label: String, val score: Int) {
    EMPTY("Enter passphrase", 0),
    WEAK("Weak", 1),
    FAIR("Fair", 2),
    STRONG("Strong", 3),
    VERY_STRONG("Very Strong", 4)
}

data class PasswordPolicyResult(
    val isValid: Boolean,
    val level: PasswordStrengthLevel,
    val hasMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecialChar: Boolean,
    val errorMessage: String?
)

/**
 * PBKDF2-HMAC-SHA256 passphrase verifier and strength policy evaluator.
 * Never stores plaintext passphrases; only salted PBKDF2 verifier hashes are persisted.
 */
object PassphraseCrypto {
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    const val MIN_PASSWORD_LENGTH = 10

    fun evaluateStrength(passphrase: String): PasswordPolicyResult {
        if (passphrase.isEmpty()) {
            return PasswordPolicyResult(
                isValid = false,
                level = PasswordStrengthLevel.EMPTY,
                hasMinLength = false,
                hasUppercase = false,
                hasLowercase = false,
                hasDigit = false,
                hasSpecialChar = false,
                errorMessage = "Passphrase is required."
            )
        }
        val hasMinLength = passphrase.length >= MIN_PASSWORD_LENGTH
        val hasUppercase = passphrase.any { it.isUpperCase() }
        val hasLowercase = passphrase.any { it.isLowerCase() }
        val hasDigit = passphrase.any { it.isDigit() }
        val hasSpecialChar = passphrase.any { !it.isLetterOrDigit() }

        val metCount = listOf(hasMinLength, hasUppercase, hasLowercase, hasDigit, hasSpecialChar).count { it }
        val level = when {
            metCount <= 2 -> PasswordStrengthLevel.WEAK
            metCount == 3 -> PasswordStrengthLevel.FAIR
            metCount == 4 -> PasswordStrengthLevel.STRONG
            else -> PasswordStrengthLevel.VERY_STRONG
        }

        val isValid = hasMinLength && hasUppercase && hasLowercase && hasDigit && hasSpecialChar
        val error = when {
            !hasMinLength -> "Must be at least $MIN_PASSWORD_LENGTH characters."
            !hasUppercase -> "Include at least one uppercase letter."
            !hasLowercase -> "Include at least one lowercase letter."
            !hasDigit -> "Include at least one number."
            !hasSpecialChar -> "Include at least one special character (e.g. !@#\$%)."
            else -> null
        }

        return PasswordPolicyResult(
            isValid = isValid,
            level = level,
            hasMinLength = hasMinLength,
            hasUppercase = hasUppercase,
            hasLowercase = hasLowercase,
            hasDigit = hasDigit,
            hasSpecialChar = hasSpecialChar,
            errorMessage = error
        )
    }

    fun hashPassphrase(passphrase: CharArray, secureRandom: SecureRandom = SecureRandom()): String {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = deriveKey(passphrase, salt, ITERATIONS)
        val saltB64 = Base64.getEncoder().encodeToString(salt)
        val hashB64 = Base64.getEncoder().encodeToString(derived)
        return "pbkdf2_sha256\$$ITERATIONS\$$saltB64\$$hashB64"
    }

    fun verifyPassphrase(passphrase: CharArray, encodedHash: String): Boolean {
        val parts = encodedHash.split("$")
        if (parts.size != 4 || parts[0] != "pbkdf2_sha256") return false
        val iterations = parts[1].toIntOrNull() ?: return false
        val salt = runCatching { Base64.getDecoder().decode(parts[2]) }.getOrNull() ?: return false
        val expected = runCatching { Base64.getDecoder().decode(parts[3]) }.getOrNull() ?: return false
        val actual = deriveKey(passphrase, salt, iterations)
        return MessageDigest.isEqual(actual, expected)
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
