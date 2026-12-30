package com.example.domain

import com.example.crypto.AesGcmCryptoEngine
import com.example.crypto.PassphraseCrypto
import com.example.crypto.PasswordPolicyResult

data class ValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null
)

object InputValidator {
    private val EMAIL_REGEX = Regex(
        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    )
    private val USERNAME_REGEX = Regex("^[a-zA-Z0-9_.\\-]{3,32}$")
    private val UNSAFE_PATH_REGEX = Regex("[/\\\\:*?\"<>|\\x00-\\x1F]")

    val RECOMMENDED_MIME_PREFIXES = setOf(
        "application/pdf",
        "text/",
        "image/jpeg",
        "image/png",
        "image/webp",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/json",
        "application/zip",
        "application/octet-stream"
    )

    fun validateEmail(email: String): ValidationResult {
        val trimmed = email.trim()
        return when {
            trimmed.isEmpty() -> ValidationResult(false, "Email address is required.")
            trimmed.length > 254 -> ValidationResult(false, "Email address exceeds 254 characters.")
            !EMAIL_REGEX.matches(trimmed) -> ValidationResult(false, "Enter a valid email address.")
            else -> ValidationResult(true)
        }
    }

    fun validateFullName(fullName: String): ValidationResult {
        val trimmed = fullName.trim()
        return when {
            trimmed.length < 2 -> ValidationResult(false, "Full name must be at least 2 characters.")
            trimmed.length > 100 -> ValidationResult(false, "Full name cannot exceed 100 characters.")
            else -> ValidationResult(true)
        }
    }

    fun validateUsername(username: String): ValidationResult {
        val trimmed = username.trim()
        return when {
            trimmed.length < 3 -> ValidationResult(false, "Username must be at least 3 characters.")
            trimmed.length > 32 -> ValidationResult(false, "Username cannot exceed 32 characters.")
            !USERNAME_REGEX.matches(trimmed) ->
                ValidationResult(false, "Username may only contain letters, numbers, '.', '_' or '-'.")
            else -> ValidationResult(true)
        }
    }

    fun validatePassphrase(passphrase: String, confirmPassphrase: String): Pair<PasswordPolicyResult, ValidationResult> {
        val policy = PassphraseCrypto.evaluateStrength(passphrase)
        val confirm = when {
            !policy.isValid -> ValidationResult(false, policy.errorMessage)
            passphrase != confirmPassphrase -> ValidationResult(false, "Passphrases do not match.")
            else -> ValidationResult(true)
        }
        return policy to confirm
    }

    fun validateFileMetadata(
        fileName: String,
        sizeBytes: Long,
        mimeType: String,
        description: String = ""
    ): ValidationResult {
        val cleanName = fileName.trim()
        return when {
            cleanName.isEmpty() -> ValidationResult(false, "File name cannot be empty.")
            cleanName.length > 160 -> ValidationResult(false, "File name cannot exceed 160 characters.")
            UNSAFE_PATH_REGEX.containsMatchIn(cleanName) ->
                ValidationResult(false, "File name contains disallowed path characters.")
            sizeBytes <= 0L -> ValidationResult(false, "Selected file is empty and cannot be encrypted.")
            sizeBytes > AesGcmCryptoEngine.MAX_FILE_SIZE_BYTES ->
                ValidationResult(
                    false,
                    "File exceeds the 5 MB encrypted upload limit (${formatByteSize(sizeBytes)})."
                )
            mimeType.isBlank() || mimeType.length > 120 ->
                ValidationResult(false, "Unsupported or unrecognized file MIME type.")
            description.length > 500 ->
                ValidationResult(false, "Description cannot exceed 500 characters.")
            else -> ValidationResult(true)
        }
    }

    fun sanitizeFileName(rawName: String): String {
        val cleaned = rawName.trim().replace(UNSAFE_PATH_REGEX, "_")
        return cleaned.take(160).ifBlank { "encrypted_document.bin" }
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "%.1f KB".format(kb)
        val mb = kb / 1024.0
        return "%.2f MB".format(mb)
    }
}
