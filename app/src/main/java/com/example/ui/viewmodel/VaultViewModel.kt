package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.AesGcmCryptoEngine
import com.example.crypto.EnvelopeKeyManager
import com.example.data.AuditLogRepository
import com.example.data.ShareRepository
import com.example.data.VaultFileRepository
import com.example.data.toUserFriendlyError
import com.example.domain.AuditEventType
import com.example.domain.AuditResultStatus
import com.example.domain.DecryptedFilePayload
import com.example.domain.EncryptedFileRecord
import com.example.domain.FilePermission
import com.example.domain.InputValidator
import com.example.domain.PermissionEvaluator
import com.example.domain.SharePermissionRecord
import com.example.domain.TransferProgress
import com.example.domain.UiState
import com.example.domain.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VaultOperationFeedback(
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

class VaultViewModel(
    private val currentUserId: String,
    private val userEmail: String,
    private val fileRepository: VaultFileRepository,
    private val shareRepository: ShareRepository,
    private val auditLogRepository: AuditLogRepository,
    private val cryptoEngine: AesGcmCryptoEngine,
    private val envelopeKeyManager: EnvelopeKeyManager,
    private val cryptoDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    val ownedFilesState: StateFlow<UiState<List<EncryptedFileRecord>>> =
        fileRepository.observeOwnedFiles(currentUserId)
            .map<List<EncryptedFileRecord>, UiState<List<EncryptedFileRecord>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing owned files", rootError)
                emit(UiState.Error(toUserFriendlyError(rootError, "Unable to load your encrypted files.")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val sharedWithMeFilesState: StateFlow<UiState<List<EncryptedFileRecord>>> =
        fileRepository.observeSharedWithMeFiles(currentUserId)
            .map<List<EncryptedFileRecord>, UiState<List<EncryptedFileRecord>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing shared-with-me files", rootError)
                emit(UiState.Error(toUserFriendlyError(rootError, "Unable to load shared files.")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private val _transferProgress = MutableStateFlow(TransferProgress())
    val transferProgress: StateFlow<TransferProgress> = _transferProgress.asStateFlow()

    private val _feedback = MutableStateFlow(VaultOperationFeedback())
    val feedback: StateFlow<VaultOperationFeedback> = _feedback.asStateFlow()

    private val _decryptedPayload = MutableStateFlow<DecryptedFilePayload?>(null)
    val decryptedPayload: StateFlow<DecryptedFilePayload?> = _decryptedPayload.asStateFlow()

    fun clearFeedback() {
        _feedback.value = _feedback.value.copy(message = null, error = null)
    }

    fun clearDecryptedMemoryCache() {
        _decryptedPayload.value?.bytes?.fill(0)
        _decryptedPayload.value = null
    }

    fun encryptAndUploadFile(
        profile: UserProfile,
        fileName: String,
        mimeType: String,
        description: String,
        plaintextBytes: ByteArray,
        onUploaded: (String) -> Unit = {}
    ) {
        val sanitizedName = InputValidator.sanitizeFileName(fileName)
        val validation = InputValidator.validateFileMetadata(
            fileName = sanitizedName,
            sizeBytes = plaintextBytes.size.toLong(),
            mimeType = mimeType,
            description = description
        )
        if (!validation.isValid) {
            _feedback.value = VaultOperationFeedback(error = validation.errorMessage)
            return
        }

        viewModelScope.launch {
            _feedback.value = VaultOperationFeedback(busy = true)
            _transferProgress.value = TransferProgress(
                active = true,
                stageLabel = "Generating 256-bit AES key & encrypting...",
                fraction = 0.12f
            )
            try {
                val fileId = "file_${UUID.randomUUID().toString().replace("-", "").take(20)}"
                val (encryptionResult, ownerKeyEnvelope, base64Chunks) = withContext(cryptoDispatcher) {
                    val keyIdentity = envelopeKeyManager.getOrCreateUserKeyPair(currentUserId)
                    val enc = cryptoEngine.encrypt(
                        plaintext = plaintextBytes,
                        aad = fileId.toByteArray(Charsets.UTF_8)
                    )
                    val wrappedKey = envelopeKeyManager.wrapAesKeyForPublicKey(
                        rawAesKey = enc.rawKey,
                        recipientPublicKeyBase64 = keyIdentity.publicKeyBase64
                    )
                    val chunks = cryptoEngine.splitIntoBase64Chunks(enc.ciphertext)
                    // Zeroize raw key bytes after wrapping
                    enc.rawKey.fill(0)
                    Triple(enc, wrappedKey, chunks)
                }

                auditLogRepository.recordEvent(
                    actorUid = currentUserId,
                    actorEmail = userEmail,
                    fileOwnerUid = currentUserId,
                    eventType = AuditEventType.FILE_ENCRYPTED,
                    status = AuditResultStatus.SUCCESS,
                    summary = "Encrypted '$sanitizedName' with AES-256-GCM (${base64Chunks.size} chunk(s)).",
                    fileId = fileId,
                    fileName = sanitizedName
                )

                _transferProgress.value = TransferProgress(
                    active = true,
                    stageLabel = "Uploading encrypted chunks (0/${base64Chunks.size})...",
                    currentChunk = 0,
                    totalChunks = base64Chunks.size,
                    fraction = 0.25f
                )

                val record = EncryptedFileRecord(
                    id = fileId,
                    ownerId = currentUserId,
                    ownerName = profile.fullName,
                    ownerEmail = profile.email,
                    fileName = sanitizedName,
                    description = description.trim(),
                    mimeType = mimeType,
                    originalSizeBytes = plaintextBytes.size.toLong(),
                    encryptedSizeBytes = encryptionResult.ciphertext.size.toLong(),
                    chunkCount = base64Chunks.size,
                    algorithm = encryptionResult.algorithm,
                    ivBase64 = encryptionResult.ivBase64,
                    ciphertextSha256 = encryptionResult.ciphertextSha256,
                    ownerKeyEnvelope = ownerKeyEnvelope
                )

                val uploadResult = fileRepository.uploadEncryptedFileWithChunks(
                    fileId = fileId,
                    record = record,
                    base64Chunks = base64Chunks
                ) { uploaded, total ->
                    val progress = 0.25f + (0.75f * uploaded.toFloat() / total.toFloat())
                    _transferProgress.value = TransferProgress(
                        active = true,
                        stageLabel = "Uploading encrypted chunks ($uploaded/$total)...",
                        currentChunk = uploaded,
                        totalChunks = total,
                        fraction = progress
                    )
                }

                uploadResult.fold(
                    onSuccess = {
                        auditLogRepository.recordEvent(
                            actorUid = currentUserId,
                            actorEmail = userEmail,
                            fileOwnerUid = currentUserId,
                            eventType = AuditEventType.FILE_UPLOADED,
                            status = AuditResultStatus.SUCCESS,
                            summary = "Uploaded ${InputValidator.formatByteSize(record.encryptedSizeBytes)} ciphertext to cloud vault.",
                            fileId = fileId,
                            fileName = sanitizedName
                        )
                        _transferProgress.value = TransferProgress()
                        _feedback.value = VaultOperationFeedback(
                            busy = false,
                            message = "'$sanitizedName' encrypted and uploaded securely."
                        )
                        onUploaded(fileId)
                    },
                    onFailure = { error ->
                        _transferProgress.value = TransferProgress()
                        _feedback.value = VaultOperationFeedback(
                            busy = false,
                            error = toUserFriendlyError(error, "Encrypted file upload failed.")
                        )
                    }
                )
            } catch (e: CancellationException) {
                _transferProgress.value = TransferProgress()
                throw e
            } catch (e: Exception) {
                _transferProgress.value = TransferProgress()
                _feedback.value = VaultOperationFeedback(
                    busy = false,
                    error = toUserFriendlyError(e, "Encryption failed. No plaintext was uploaded.")
                )
            }
        }
    }

    fun downloadAndDecryptFile(
        file: EncryptedFileRecord,
        shareRecord: SharePermissionRecord?,
        requiredPermission: FilePermission = FilePermission.VIEW,
        onDecrypted: (DecryptedFilePayload) -> Unit = {}
    ) {
        viewModelScope.launch {
            _feedback.value = VaultOperationFeedback(busy = true)

            // Step 1: Refresh authoritative share permission from Firestore if non-owner
            val latestShare = if (file.ownerId == currentUserId) {
                null
            } else {
                shareRepository.getShare(file.id, currentUserId).getOrNull() ?: shareRecord
            }

            // Step 2: Evaluate RBAC & fine-grained permissions before touching ciphertext
            val evaluation = PermissionEvaluator.evaluateAccess(
                userId = currentUserId,
                file = file,
                share = latestShare,
                requiredPermission = requiredPermission
            )
            if (!evaluation.allowed) {
                auditLogRepository.recordEvent(
                    actorUid = currentUserId,
                    actorEmail = userEmail,
                    fileOwnerUid = file.ownerId,
                    eventType = AuditEventType.UNAUTHORIZED_ACCESS_ATTEMPT,
                    status = AuditResultStatus.DENIED,
                    summary = evaluation.denialReason ?: "Unauthorized decryption attempt blocked.",
                    fileId = file.id,
                    fileName = file.fileName
                )
                _feedback.value = VaultOperationFeedback(
                    busy = false,
                    error = evaluation.denialReason ?: "Access denied."
                )
                return@launch
            }

            val wrappedEnvelope = if (file.ownerId == currentUserId) {
                file.ownerKeyEnvelope
            } else {
                latestShare?.recipientKeyEnvelope.orEmpty()
            }
            if (wrappedEnvelope.isBlank()) {
                _feedback.value = VaultOperationFeedback(
                    busy = false,
                    error = "Encrypted key envelope is missing for your account."
                )
                return@launch
            }

            _transferProgress.value = TransferProgress(
                active = true,
                stageLabel = "Downloading encrypted chunks (0/${file.chunkCount})...",
                currentChunk = 0,
                totalChunks = file.chunkCount,
                fraction = 0.1f
            )

            val downloadResult = fileRepository.downloadEncryptedChunks(
                fileId = file.id,
                chunkCount = file.chunkCount
            ) { downloaded, total ->
                val progress = 0.1f + (0.7f * downloaded.toFloat() / total.toFloat())
                _transferProgress.value = TransferProgress(
                    active = true,
                    stageLabel = "Downloading encrypted chunks ($downloaded/$total)...",
                    currentChunk = downloaded,
                    totalChunks = total,
                    fraction = progress
                )
            }

            downloadResult.fold(
                onSuccess = { chunks ->
                    auditLogRepository.recordEvent(
                        actorUid = currentUserId,
                        actorEmail = userEmail,
                        fileOwnerUid = file.ownerId,
                        eventType = AuditEventType.FILE_DOWNLOADED,
                        status = AuditResultStatus.SUCCESS,
                        summary = "Downloaded ${chunks.size} encrypted chunk(s) for '${file.fileName}'.",
                        fileId = file.id,
                        fileName = file.fileName
                    )
                    _transferProgress.value = TransferProgress(
                        active = true,
                        stageLabel = "Unwrapping key & verifying AES-256-GCM integrity...",
                        fraction = 0.9f
                    )
                    try {
                        val plaintext = withContext(cryptoDispatcher) {
                            val rawKey = envelopeKeyManager.unwrapAesKey(currentUserId, wrappedEnvelope)
                            try {
                                val ciphertext = cryptoEngine.reassembleFromBase64Chunks(chunks)
                                val iv = Base64.getDecoder().decode(file.ivBase64)
                                cryptoEngine.decrypt(
                                    ciphertext = ciphertext,
                                    rawKey = rawKey,
                                    iv = iv,
                                    expectedSha256 = file.ciphertextSha256,
                                    aad = file.id.toByteArray(Charsets.UTF_8)
                                )
                            } finally {
                                rawKey.fill(0)
                            }
                        }
                        val payload = DecryptedFilePayload(
                            fileId = file.id,
                            fileName = file.fileName,
                            mimeType = file.mimeType,
                            bytes = plaintext,
                            integrityVerified = true
                        )
                        clearDecryptedMemoryCache()
                        _decryptedPayload.value = payload
                        auditLogRepository.recordEvent(
                            actorUid = currentUserId,
                            actorEmail = userEmail,
                            fileOwnerUid = file.ownerId,
                            eventType = AuditEventType.FILE_DECRYPTED,
                            status = AuditResultStatus.SUCCESS,
                            summary = "Decrypted '${file.fileName}' with verified GCM tag & SHA-256 digest.",
                            fileId = file.id,
                            fileName = file.fileName
                        )
                        _transferProgress.value = TransferProgress()
                        _feedback.value = VaultOperationFeedback(
                            busy = false,
                            message = "File decrypted and integrity verified."
                        )
                        onDecrypted(payload)
                    } catch (e: CancellationException) {
                        _transferProgress.value = TransferProgress()
                        throw e
                    } catch (e: Exception) {
                        auditLogRepository.recordEvent(
                            actorUid = currentUserId,
                            actorEmail = userEmail,
                            fileOwnerUid = file.ownerId,
                            eventType = AuditEventType.FILE_DECRYPTED,
                            status = AuditResultStatus.FAILED,
                            summary = "Decryption or integrity check failed for '${file.fileName}'.",
                            fileId = file.id,
                            fileName = file.fileName
                        )
                        _transferProgress.value = TransferProgress()
                        _feedback.value = VaultOperationFeedback(
                            busy = false,
                            error = toUserFriendlyError(e, "Decryption failed.")
                        )
                    }
                },
                onFailure = { error ->
                    auditLogRepository.recordEvent(
                        actorUid = currentUserId,
                        actorEmail = userEmail,
                        fileOwnerUid = file.ownerId,
                        eventType = AuditEventType.UNAUTHORIZED_ACCESS_ATTEMPT,
                        status = AuditResultStatus.DENIED,
                        summary = "Backend rejected encrypted chunk download for '${file.fileName}'.",
                        fileId = file.id,
                        fileName = file.fileName
                    )
                    _transferProgress.value = TransferProgress()
                    _feedback.value = VaultOperationFeedback(
                        busy = false,
                        error = toUserFriendlyError(error, "Unable to download encrypted file chunks.")
                    )
                }
            )
        }
    }

    fun updateMetadata(
        file: EncryptedFileRecord,
        shareRecord: SharePermissionRecord?,
        newFileName: String,
        newDescription: String
    ) {
        val evaluation = PermissionEvaluator.evaluateAccess(
            userId = currentUserId,
            file = file,
            share = shareRecord,
            requiredPermission = FilePermission.EDIT_METADATA
        )
        if (!evaluation.allowed) {
            _feedback.value = VaultOperationFeedback(error = evaluation.denialReason)
            return
        }
        val cleanName = InputValidator.sanitizeFileName(newFileName)
        val validation = InputValidator.validateFileMetadata(
            fileName = cleanName,
            sizeBytes = file.originalSizeBytes.coerceAtLeast(1L),
            mimeType = file.mimeType,
            description = newDescription
        )
        if (!validation.isValid) {
            _feedback.value = VaultOperationFeedback(error = validation.errorMessage)
            return
        }

        viewModelScope.launch {
            _feedback.value = VaultOperationFeedback(busy = true)
            val result = fileRepository.updateFileMetadata(file.id, cleanName, newDescription)
            result.fold(
                onSuccess = {
                    auditLogRepository.recordEvent(
                        actorUid = currentUserId,
                        actorEmail = userEmail,
                        fileOwnerUid = file.ownerId,
                        eventType = AuditEventType.METADATA_UPDATED,
                        status = AuditResultStatus.SUCCESS,
                        summary = "Updated metadata for '$cleanName'.",
                        fileId = file.id,
                        fileName = cleanName
                    )
                    _feedback.value = VaultOperationFeedback(
                        busy = false,
                        message = "File metadata updated."
                    )
                },
                onFailure = { e ->
                    _feedback.value = VaultOperationFeedback(
                        busy = false,
                        error = toUserFriendlyError(e, "Failed to update file metadata.")
                    )
                }
            )
        }
    }

    fun deleteFile(file: EncryptedFileRecord, onDeleted: () -> Unit = {}) {
        if (!PermissionEvaluator.canDeleteFile(currentUserId, file)) {
            _feedback.value = VaultOperationFeedback(error = "Only the file owner can delete this encrypted file.")
            return
        }
        viewModelScope.launch {
            _feedback.value = VaultOperationFeedback(busy = true)
            val result = fileRepository.deleteEncryptedFile(file.id, file.chunkCount)
            result.fold(
                onSuccess = {
                    if (_decryptedPayload.value?.fileId == file.id) {
                        clearDecryptedMemoryCache()
                    }
                    auditLogRepository.recordEvent(
                        actorUid = currentUserId,
                        actorEmail = userEmail,
                        fileOwnerUid = currentUserId,
                        eventType = AuditEventType.FILE_DELETED,
                        status = AuditResultStatus.SUCCESS,
                        summary = "Deleted encrypted file '${file.fileName}' and ${file.chunkCount} chunk(s).",
                        fileId = file.id,
                        fileName = file.fileName
                    )
                    _feedback.value = VaultOperationFeedback(
                        busy = false,
                        message = "'${file.fileName}' permanently deleted."
                    )
                    onDeleted()
                },
                onFailure = { e ->
                    _feedback.value = VaultOperationFeedback(
                        busy = false,
                        error = toUserFriendlyError(e, "Failed to delete file.")
                    )
                }
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        clearDecryptedMemoryCache()
    }

    private companion object {
        const val TAG = "VaultVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
