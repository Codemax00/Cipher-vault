package com.example.domain

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ThemeMode(val label: String) {
    DARK("Dark Vault"),
    LIGHT("Light Academic"),
    SYSTEM("Follow System");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

enum class UserRole(val label: String) {
    USER("User"),
    FILE_OWNER("File Owner"),
    AUTHORIZED_RECIPIENT("Authorized Recipient");

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: USER
    }
}

enum class FilePermission(val label: String, val shortDescription: String) {
    VIEW("View", "Decrypt and view content inside CipherVault"),
    DOWNLOAD("Download", "Decrypt and export a copy via Android storage"),
    EDIT_METADATA("Edit Metadata", "Update file name and description"),
    RESHARE("Share With Others", "Re-wrap encryption key for another registered user");

    companion object {
        fun fromRawList(raw: List<String>): Set<FilePermission> =
            raw.mapNotNull { item -> entries.firstOrNull { it.name == item } }.toSet()
    }
}

enum class ShareStatus(val label: String) {
    ACTIVE("Active"),
    REVOKED("Revoked"),
    EXPIRED("Expired");

    companion object {
        fun fromRaw(raw: String?): ShareStatus =
            entries.firstOrNull { it.name == raw } ?: REVOKED
    }
}

enum class ExpiryOption(val label: String, val durationMillis: Long?) {
    ONE_HOUR("1 Hour", 60L * 60L * 1000L),
    TWENTY_FOUR_HOURS("24 Hours", 24L * 60L * 60L * 1000L),
    SEVEN_DAYS("7 Days", 7L * 24L * 60L * 60L * 1000L),
    THIRTY_DAYS("30 Days", 30L * 24L * 60L * 60L * 1000L),
    NO_EXPIRY("No Expiration", null)
}

enum class AuditEventType(val label: String) {
    LOGIN_SUCCESS("Login Successful"),
    LOGIN_FAILURE("Login Failed"),
    LOGOUT("Session Sign-Out"),
    KEYPAIR_GENERATED("Keystore Keypair Ready"),
    FILE_ENCRYPTED("File Encrypted (AES-256-GCM)"),
    FILE_UPLOADED("Encrypted File Uploaded"),
    FILE_DOWNLOADED("Encrypted File Downloaded"),
    FILE_DECRYPTED("File Decrypted & Verified"),
    FILE_SHARED("File Shared"),
    PERMISSION_MODIFIED("Permission Modified"),
    PERMISSION_REVOKED("Permission Revoked"),
    UNAUTHORIZED_ACCESS_ATTEMPT("Unauthorized Access Blocked"),
    METADATA_UPDATED("Metadata Updated"),
    FILE_DELETED("Encrypted File Deleted"),
    PROFILE_UPDATED("Profile Updated");

    companion object {
        fun fromRaw(raw: String?): AuditEventType =
            entries.firstOrNull { it.name == raw } ?: PROFILE_UPDATED
    }
}

enum class AuditResultStatus(val label: String) {
    SUCCESS("Success"),
    DENIED("Denied"),
    FAILED("Failed");

    companion object {
        fun fromRaw(raw: String?): AuditResultStatus =
            entries.firstOrNull { it.name == raw } ?: FAILED
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val fullName: String = "",
    val username: String = "",
    val email: String = "",
    val emailHash: String = "",
    val emailVerified: Boolean = false,
    val role: String = "USER",
    val publicKeyBase64: String = "",
    val keyFingerprint: String = "",
    val keyAlgorithm: String = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding",
    val vaultPassphraseHash: String? = null,
    val termsAccepted: Boolean = false,
    val onboardingCompleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserLookupEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val emailHash: String = "",
    val publicKeyBase64: String = "",
    val keyFingerprint: String = "",
    val emailVerified: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedFileRecord(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val ownerEmail: String = "",
    val fileName: String = "",
    val description: String = "",
    val mimeType: String = "application/octet-stream",
    val originalSizeBytes: Long = 0L,
    val encryptedSizeBytes: Long = 0L,
    val chunkCount: Int = 0,
    val algorithm: String = "AES/GCM/NoPadding",
    val ivBase64: String = "",
    val ciphertextSha256: String = "",
    val ownerKeyEnvelope: String = "",
    val activeRecipientUids: List<String> = emptyList(),
    val editRecipientUids: List<String> = emptyList(),
    val reshareRecipientUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedFileChunk(
    @DocumentId val id: String = "",
    val fileId: String = "",
    val ownerId: String = "",
    val chunkIndex: Int = 0,
    val payloadBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharePermissionRecord(
    @DocumentId val id: String = "",
    val fileId: String = "",
    val fileName: String = "",
    val mimeType: String = "application/octet-stream",
    val originalSizeBytes: Long = 0L,
    val ownerId: String = "",
    val ownerName: String = "",
    val ownerEmail: String = "",
    val grantedByUid: String = "",
    val recipientUid: String = "",
    val recipientName: String = "",
    val recipientEmail: String = "",
    val permissions: List<String> = emptyList(),
    val recipientKeyEnvelope: String = "",
    val status: String = "ACTIVE",
    val expiresAt: Timestamp? = null,
    val revokedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedPermissions(): Set<FilePermission> = FilePermission.fromRawList(permissions)
}

@Keep
@IgnoreExtraProperties
data class AuditLogRecord(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorEmail: String = "",
    val fileOwnerUid: String = "",
    val fileId: String? = null,
    val fileName: String? = null,
    val eventType: String = "PROFILE_UPDATED",
    val status: String = "SUCCESS",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun parsedEventType(): AuditEventType = AuditEventType.fromRaw(eventType)
    fun parsedStatus(): AuditResultStatus = AuditResultStatus.fromRaw(status)
}

data class TransferProgress(
    val active: Boolean = false,
    val stageLabel: String = "",
    val currentChunk: Int = 0,
    val totalChunks: Int = 0,
    val fraction: Float = 0f
)

data class DecryptedFilePayload(
    val fileId: String,
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
    val integrityVerified: Boolean = true
)

data class DashboardStats(
    val totalFiles: Int = 0,
    val encryptedFiles: Int = 0,
    val sharedByUser: Int = 0,
    val receivedFiles: Int = 0,
    val activeShares: Int = 0
)
