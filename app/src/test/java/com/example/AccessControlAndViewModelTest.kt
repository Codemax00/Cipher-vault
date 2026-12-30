package com.example

import com.example.crypto.AesGcmCryptoEngine
import com.example.crypto.InMemoryRsaEnvelopeManager
import com.example.data.AuditLogRepository
import com.example.data.ShareRepository
import com.example.data.UserRepository
import com.example.data.VaultFileRepository
import com.example.domain.AuditEventType
import com.example.domain.AuditLogRecord
import com.example.domain.AuditResultStatus
import com.example.domain.EncryptedFileRecord
import com.example.domain.ExpiryOption
import com.example.domain.FilePermission
import com.example.domain.PermissionEvaluator
import com.example.domain.SharePermissionRecord
import com.example.domain.ShareStatus
import com.example.domain.UserLookupEntry
import com.example.domain.UserProfile
import com.example.domain.UserRole
import com.example.ui.viewmodel.SharingViewModel
import com.example.ui.viewmodel.UserSessionViewModel
import com.example.ui.viewmodel.VaultViewModel
import com.google.firebase.Timestamp
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccessControlAndViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val crypto = AesGcmCryptoEngine()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `permission evaluator enforces owner, active recipient, ungranted permission, expiry, and revocation`() {
        val file = EncryptedFileRecord(
            id = "file_1",
            ownerId = "alice",
            activeRecipientUids = listOf("bob")
        )
        val activeShare = SharePermissionRecord(
            id = "file_1_bob",
            fileId = "file_1",
            ownerId = "alice",
            recipientUid = "bob",
            permissions = listOf("VIEW"),
            status = "ACTIVE",
            expiresAt = Timestamp(Date(System.currentTimeMillis() + 60_000L))
        )

        // Owner has full access
        val ownerEval = PermissionEvaluator.evaluateAccess("alice", file, null, FilePermission.RESHARE)
        assertTrue(ownerEval.allowed)
        assertEquals(UserRole.FILE_OWNER, ownerEval.role)

        // Authorized recipient allowed VIEW, denied DOWNLOAD
        val bobView = PermissionEvaluator.evaluateAccess("bob", file, activeShare, FilePermission.VIEW)
        assertTrue(bobView.allowed)
        assertEquals(UserRole.AUTHORIZED_RECIPIENT, bobView.role)

        val bobDownload = PermissionEvaluator.evaluateAccess("bob", file, activeShare, FilePermission.DOWNLOAD)
        assertFalse(bobDownload.allowed)

        // Unauthorized intruder denied
        val charlieEval = PermissionEvaluator.evaluateAccess("charlie", file, null, FilePermission.VIEW)
        assertFalse(charlieEval.allowed)

        // Expired share rejected
        val expiredShare = activeShare.copy(expiresAt = Timestamp(Date(System.currentTimeMillis() - 5_000L)))
        val expiredEval = PermissionEvaluator.evaluateAccess("bob", file, expiredShare, FilePermission.VIEW)
        assertFalse(expiredEval.allowed)
        assertEquals(ShareStatus.EXPIRED, expiredEval.effectiveStatus)

        // Revoked share rejected
        val revokedShare = activeShare.copy(status = "REVOKED")
        val revokedEval = PermissionEvaluator.evaluateAccess("bob", file, revokedShare, FilePermission.VIEW)
        assertFalse(revokedEval.allowed)
        assertEquals(ShareStatus.REVOKED, revokedEval.effectiveStatus)

        // Non-owner cannot modify shares or delete files
        assertFalse(PermissionEvaluator.canModifyShare("bob", activeShare))
        assertFalse(PermissionEvaluator.canDeleteFile("bob", file))
    }

    @Test
    fun `end-to-end encrypt upload share decrypt and revoke workflow across Alice and Bob`() = runTest(testDispatcher) {
        val userRepo = FakeUserRepository()
        val fileRepo = FakeVaultFileRepository()
        val shareRepo = FakeShareRepository(fileRepo)
        val auditRepo = FakeAuditLogRepository()
        val envelopeManager = InMemoryRsaEnvelopeManager(crypto)

        // 1. Alice & Bob complete onboarding registration with RSA-2048 keypairs
        val aliceSession = UserSessionViewModel(
            currentUserId = "alice",
            userEmail = "alice@example.com",
            defaultDisplayName = "Alice",
            initialEmailVerified = true,
            userRepository = userRepo,
            auditLogRepository = auditRepo,
            cryptoEngine = crypto,
            envelopeKeyManager = envelopeManager,
            cryptoDispatcher = testDispatcher
        )
        aliceSession.completeOnboardingRegistration(
            fullName = "Alice Owner",
            username = "alice_sec",
            passphrase = "AliceVault#2026!",
            confirmPassphrase = "AliceVault#2026!",
            termsAccepted = true
        )

        val bobSession = UserSessionViewModel(
            currentUserId = "bob",
            userEmail = "bob@example.com",
            defaultDisplayName = "Bob",
            initialEmailVerified = true,
            userRepository = userRepo,
            auditLogRepository = auditRepo,
            cryptoEngine = crypto,
            envelopeKeyManager = envelopeManager,
            cryptoDispatcher = testDispatcher
        )
        bobSession.completeOnboardingRegistration(
            fullName = "Bob Recipient",
            username = "bob_sec",
            passphrase = "BobVault#2026!",
            confirmPassphrase = "BobVault#2026!",
            termsAccepted = true
        )
        advanceUntilIdle()

        val aliceProfile = userRepo.getUserProfile("alice").getOrNull()
        assertNotNull(aliceProfile)

        // 2. Alice encrypts and uploads a confidential file
        val aliceVault = VaultViewModel(
            currentUserId = "alice",
            userEmail = "alice@example.com",
            fileRepository = fileRepo,
            shareRepository = shareRepo,
            auditLogRepository = auditRepo,
            cryptoEngine = crypto,
            envelopeKeyManager = envelopeManager,
            cryptoDispatcher = testDispatcher
        )
        val secretBytes = "Highly Sensitive Research Findings — Plaintext Must Never Reach Cloud".toByteArray()
        var uploadedFileId = ""
        aliceVault.encryptAndUploadFile(
            profile = aliceProfile!!,
            fileName = "research_notes.txt",
            mimeType = "text/plain",
            description = "Lab notes",
            plaintextBytes = secretBytes,
            onUploaded = { uploadedFileId = it }
        )
        advanceUntilIdle()

        assertTrue(uploadedFileId.isNotBlank())
        val storedChunks = fileRepo.rawChunks(uploadedFileId)
        assertTrue(storedChunks.isNotEmpty())
        assertFalse(
            "Plaintext must NEVER appear inside stored cloud chunks",
            storedChunks.joinToString().contains("Highly Sensitive")
        )

        // 3. Alice looks up Bob by exact email hash and shares file with VIEW + DOWNLOAD
        val aliceSharing = SharingViewModel(
            currentUserId = "alice",
            userEmail = "alice@example.com",
            userRepository = userRepo,
            fileRepository = fileRepo,
            shareRepository = shareRepo,
            auditLogRepository = auditRepo,
            cryptoEngine = crypto,
            envelopeKeyManager = envelopeManager,
            cryptoDispatcher = testDispatcher
        )
        aliceSharing.lookupRecipientByEmail("bob@example.com")
        advanceUntilIdle()
        val foundBob = aliceSharing.lookupState.value.foundRecipient
        assertNotNull(foundBob)
        assertEquals("bob", foundBob!!.uid)

        val uploadedFile = fileRepo.getEncryptedFile(uploadedFileId).getOrNull()!!
        aliceSharing.shareFileWithRecipient(
            file = uploadedFile,
            sourceShareIfResharing = null,
            recipient = foundBob,
            recipientEmail = "bob@example.com",
            permissions = setOf(FilePermission.VIEW, FilePermission.DOWNLOAD),
            expiryOption = ExpiryOption.SEVEN_DAYS,
            emailVerified = true
        )
        advanceUntilIdle()

        // 4. Bob downloads & decrypts using his own RSA private key
        val bobVault = VaultViewModel(
            currentUserId = "bob",
            userEmail = "bob@example.com",
            fileRepository = fileRepo,
            shareRepository = shareRepo,
            auditLogRepository = auditRepo,
            cryptoEngine = crypto,
            envelopeKeyManager = envelopeManager,
            cryptoDispatcher = testDispatcher
        )
        val updatedFile = fileRepo.getEncryptedFile(uploadedFileId).getOrNull()!!
        val bobShare = shareRepo.getShare(uploadedFileId, "bob").getOrNull()!!
        bobVault.downloadAndDecryptFile(updatedFile, bobShare, FilePermission.VIEW)
        advanceUntilIdle()

        val decryptedByBob = bobVault.decryptedPayload.value
        assertNotNull("Bob must decrypt authorized shared file", decryptedByBob)
        assertArrayEquals(secretBytes, decryptedByBob!!.bytes)
        bobVault.clearDecryptedMemoryCache()
        assertNull(bobVault.decryptedPayload.value)

        // 5. Alice revokes Bob's access -> Bob's next decryption attempt is BLOCKED & audited
        aliceSharing.revokeAccess(updatedFile, bobShare)
        advanceUntilIdle()

        val postRevokeFile = fileRepo.getEncryptedFile(uploadedFileId).getOrNull()!!
        val postRevokeShare = shareRepo.getShare(uploadedFileId, "bob").getOrNull()!!
        bobVault.downloadAndDecryptFile(postRevokeFile, postRevokeShare, FilePermission.VIEW)
        advanceUntilIdle()

        assertNull("Revoked recipient must NOT decrypt file", bobVault.decryptedPayload.value)
        assertTrue(bobVault.feedback.value.error?.contains("revoked", ignoreCase = true) == true)
        assertTrue(
            auditRepo.events.value.any {
                it.eventType == AuditEventType.UNAUTHORIZED_ACCESS_ATTEMPT.name &&
                    it.actorUid == "bob" &&
                    it.status == AuditResultStatus.DENIED.name
            }
        )
    }
}

private class FakeUserRepository : UserRepository {
    private val profiles = MutableStateFlow<Map<String, UserProfile>>(emptyMap())
    private val lookups = mutableMapOf<String, UserLookupEntry>()

    override fun observeUserProfile(userId: String): Flow<UserProfile?> =
        profiles.map { it[userId] }

    override suspend fun getUserProfile(userId: String): Result<UserProfile?> =
        Result.success(profiles.value[userId])

    override suspend fun createUserProfileAndLookup(profile: UserProfile): Result<Unit> {
        profiles.value = profiles.value + (profile.uid to profile.copy(id = profile.uid))
        lookups[profile.emailHash] = UserLookupEntry(
            id = profile.emailHash,
            uid = profile.uid,
            displayName = profile.fullName,
            username = profile.username,
            emailHash = profile.emailHash,
            publicKeyBase64 = profile.publicKeyBase64,
            keyFingerprint = profile.keyFingerprint,
            emailVerified = profile.emailVerified
        )
        return Result.success(Unit)
    }

    override suspend fun updateUserProfile(
        userId: String,
        emailHash: String,
        fullName: String,
        username: String,
        emailVerified: Boolean,
        publicKeyBase64: String?,
        keyFingerprint: String?,
        vaultPassphraseHash: String?
    ): Result<Unit> {
        val current = profiles.value[userId] ?: return Result.failure(NoSuchElementException())
        profiles.value = profiles.value + (userId to current.copy(
            fullName = fullName,
            username = username,
            emailVerified = emailVerified,
            publicKeyBase64 = publicKeyBase64 ?: current.publicKeyBase64,
            keyFingerprint = keyFingerprint ?: current.keyFingerprint,
            vaultPassphraseHash = vaultPassphraseHash ?: current.vaultPassphraseHash
        ))
        return Result.success(Unit)
    }

    override suspend fun lookupRecipientByEmailHash(emailHash: String): Result<UserLookupEntry?> =
        Result.success(lookups[emailHash])
}

private class FakeVaultFileRepository : VaultFileRepository {
    val files = MutableStateFlow<Map<String, EncryptedFileRecord>>(emptyMap())
    private val chunks = mutableMapOf<String, List<String>>()

    fun rawChunks(fileId: String): List<String> = chunks[fileId].orEmpty()

    override fun observeOwnedFiles(userId: String): Flow<List<EncryptedFileRecord>> =
        files.map { map -> map.values.filter { it.ownerId == userId } }

    override fun observeSharedWithMeFiles(userId: String): Flow<List<EncryptedFileRecord>> =
        files.map { map -> map.values.filter { userId in it.activeRecipientUids } }

    override suspend fun getEncryptedFile(fileId: String): Result<EncryptedFileRecord?> =
        Result.success(files.value[fileId])

    override suspend fun uploadEncryptedFileWithChunks(
        fileId: String,
        record: EncryptedFileRecord,
        base64Chunks: List<String>,
        onChunkUploaded: (Int, Int) -> Unit
    ): Result<Unit> {
        files.value = files.value + (fileId to record.copy(id = fileId))
        chunks[fileId] = base64Chunks
        base64Chunks.indices.forEach { onChunkUploaded(it + 1, base64Chunks.size) }
        return Result.success(Unit)
    }

    override suspend fun downloadEncryptedChunks(
        fileId: String,
        chunkCount: Int,
        onChunkDownloaded: (Int, Int) -> Unit
    ): Result<List<String>> {
        val stored = chunks[fileId] ?: return Result.failure(NoSuchElementException("No chunks"))
        stored.indices.forEach { onChunkDownloaded(it + 1, stored.size) }
        return Result.success(stored)
    }

    override suspend fun updateFileMetadata(fileId: String, newFileName: String, newDescription: String): Result<Unit> {
        val current = files.value[fileId] ?: return Result.failure(NoSuchElementException())
        files.value = files.value + (fileId to current.copy(fileName = newFileName, description = newDescription))
        return Result.success(Unit)
    }

    override suspend fun deleteEncryptedFile(fileId: String, chunkCount: Int): Result<Unit> {
        files.value = files.value - fileId
        chunks.remove(fileId)
        return Result.success(Unit)
    }
}

private class FakeShareRepository(private val fileRepo: FakeVaultFileRepository) : ShareRepository {
    private val shares = MutableStateFlow<Map<String, SharePermissionRecord>>(emptyMap())

    override fun observeOutboundShares(ownerId: String): Flow<List<SharePermissionRecord>> =
        shares.map { map -> map.values.filter { it.ownerId == ownerId } }

    override fun observeInboundShares(recipientId: String): Flow<List<SharePermissionRecord>> =
        shares.map { map -> map.values.filter { it.recipientUid == recipientId } }

    override suspend fun getShare(fileId: String, recipientUid: String): Result<SharePermissionRecord?> =
        Result.success(shares.value["${fileId}_${recipientUid}"])

    override suspend fun grantOrUpdateShare(
        file: EncryptedFileRecord,
        recipient: UserLookupEntry,
        recipientEmail: String,
        grantedByUid: String,
        permissions: Set<FilePermission>,
        recipientKeyEnvelope: String,
        expiresAt: Timestamp?,
        isUpdate: Boolean
    ): Result<Unit> {
        val shareId = "${file.id}_${recipient.uid}"
        shares.value = shares.value + (shareId to SharePermissionRecord(
            id = shareId,
            fileId = file.id,
            fileName = file.fileName,
            mimeType = file.mimeType,
            originalSizeBytes = file.originalSizeBytes,
            ownerId = file.ownerId,
            ownerName = file.ownerName,
            ownerEmail = file.ownerEmail,
            grantedByUid = grantedByUid,
            recipientUid = recipient.uid,
            recipientName = recipient.displayName,
            recipientEmail = recipientEmail,
            permissions = permissions.map { it.name },
            recipientKeyEnvelope = recipientKeyEnvelope,
            status = "ACTIVE",
            expiresAt = expiresAt
        ))
        val updatedFile = file.copy(
            activeRecipientUids = (file.activeRecipientUids + recipient.uid).distinct(),
            editRecipientUids = if (FilePermission.EDIT_METADATA in permissions) (file.editRecipientUids + recipient.uid).distinct() else file.editRecipientUids - recipient.uid,
            reshareRecipientUids = if (FilePermission.RESHARE in permissions) (file.reshareRecipientUids + recipient.uid).distinct() else file.reshareRecipientUids - recipient.uid
        )
        fileRepo.files.value = fileRepo.files.value + (file.id to updatedFile)
        return Result.success(Unit)
    }

    override suspend fun revokeShare(file: EncryptedFileRecord, share: SharePermissionRecord): Result<Unit> {
        val shareId = "${share.fileId}_${share.recipientUid}"
        shares.value = shares.value + (shareId to share.copy(status = "REVOKED"))
        fileRepo.files.value = fileRepo.files.value + (file.id to file.copy(
            activeRecipientUids = file.activeRecipientUids - share.recipientUid,
            editRecipientUids = file.editRecipientUids - share.recipientUid,
            reshareRecipientUids = file.reshareRecipientUids - share.recipientUid
        ))
        return Result.success(Unit)
    }
}

private class FakeAuditLogRepository : AuditLogRepository {
    val events = MutableStateFlow<List<AuditLogRecord>>(emptyList())

    override fun observeUserAuditLogs(userId: String): Flow<List<AuditLogRecord>> =
        events.map { list -> list.filter { it.actorUid == userId || it.fileOwnerUid == userId } }

    override suspend fun recordEvent(
        actorUid: String,
        actorEmail: String,
        fileOwnerUid: String,
        eventType: AuditEventType,
        status: AuditResultStatus,
        summary: String,
        fileId: String?,
        fileName: String?
    ): Result<Unit> {
        val record = AuditLogRecord(
            id = "log_${events.value.size + 1}",
            actorUid = actorUid,
            actorEmail = actorEmail,
            fileOwnerUid = fileOwnerUid,
            fileId = fileId,
            fileName = fileName,
            eventType = eventType.name,
            status = status.name,
            summary = summary
        )
        events.value = listOf(record) + events.value
        return Result.success(Unit)
    }
}
