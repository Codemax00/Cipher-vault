package com.example.data

import com.example.domain.AuditEventType
import com.example.domain.AuditLogRecord
import com.example.domain.AuditResultStatus
import com.example.domain.EncryptedFileRecord
import com.example.domain.FilePermission
import com.example.domain.SharePermissionRecord
import com.example.domain.UserLookupEntry
import com.example.domain.UserProfile
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow

interface UserRepository {
    fun observeUserProfile(userId: String): Flow<UserProfile?>
    suspend fun getUserProfile(userId: String): Result<UserProfile?>
    suspend fun createUserProfileAndLookup(profile: UserProfile): Result<Unit>
    suspend fun updateUserProfile(
        userId: String,
        emailHash: String,
        fullName: String,
        username: String,
        emailVerified: Boolean,
        publicKeyBase64: String? = null,
        keyFingerprint: String? = null,
        vaultPassphraseHash: String? = null
    ): Result<Unit>
    suspend fun lookupRecipientByEmailHash(emailHash: String): Result<UserLookupEntry?>
}

interface VaultFileRepository {
    fun observeOwnedFiles(userId: String): Flow<List<EncryptedFileRecord>>
    fun observeSharedWithMeFiles(userId: String): Flow<List<EncryptedFileRecord>>
    suspend fun getEncryptedFile(fileId: String): Result<EncryptedFileRecord?>
    suspend fun uploadEncryptedFileWithChunks(
        fileId: String,
        record: EncryptedFileRecord,
        base64Chunks: List<String>,
        onChunkUploaded: (Int, Int) -> Unit = { _, _ -> }
    ): Result<Unit>
    suspend fun downloadEncryptedChunks(
        fileId: String,
        chunkCount: Int,
        onChunkDownloaded: (Int, Int) -> Unit = { _, _ -> }
    ): Result<List<String>>
    suspend fun updateFileMetadata(
        fileId: String,
        newFileName: String,
        newDescription: String
    ): Result<Unit>
    suspend fun deleteEncryptedFile(fileId: String, chunkCount: Int): Result<Unit>
}

interface ShareRepository {
    fun observeOutboundShares(ownerId: String): Flow<List<SharePermissionRecord>>
    fun observeInboundShares(recipientId: String): Flow<List<SharePermissionRecord>>
    suspend fun getShare(fileId: String, recipientUid: String): Result<SharePermissionRecord?>
    suspend fun grantOrUpdateShare(
        file: EncryptedFileRecord,
        recipient: UserLookupEntry,
        recipientEmail: String,
        grantedByUid: String,
        permissions: Set<FilePermission>,
        recipientKeyEnvelope: String,
        expiresAt: Timestamp?,
        isUpdate: Boolean
    ): Result<Unit>
    suspend fun revokeShare(
        file: EncryptedFileRecord,
        share: SharePermissionRecord
    ): Result<Unit>
}

interface AuditLogRepository {
    fun observeUserAuditLogs(userId: String): Flow<List<AuditLogRecord>>
    suspend fun recordEvent(
        actorUid: String,
        actorEmail: String,
        fileOwnerUid: String,
        eventType: AuditEventType,
        status: AuditResultStatus,
        summary: String,
        fileId: String? = null,
        fileName: String? = null
    ): Result<Unit>
}
