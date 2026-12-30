package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.AesGcmCryptoEngine
import com.example.crypto.EnvelopeKeyManager
import com.example.data.AuditLogRepository
import com.example.data.ShareRepository
import com.example.data.UserRepository
import com.example.data.VaultFileRepository
import com.example.data.toUserFriendlyError
import com.example.domain.AuditEventType
import com.example.domain.AuditResultStatus
import com.example.domain.EncryptedFileRecord
import com.example.domain.ExpiryOption
import com.example.domain.FilePermission
import com.example.domain.InputValidator
import com.example.domain.PermissionEvaluator
import com.example.domain.SharePermissionRecord
import com.example.domain.UiState
import com.example.domain.UserLookupEntry
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.Date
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

data class RecipientLookupState(
    val searching: Boolean = false,
    val queryEmail: String = "",
    val foundRecipient: UserLookupEntry? = null,
    val error: String? = null
)

data class ShareActionFeedback(
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

class SharingViewModel(
    private val currentUserId: String,
    private val userEmail: String,
    private val userRepository: UserRepository,
    private val fileRepository: VaultFileRepository,
    private val shareRepository: ShareRepository,
    private val auditLogRepository: AuditLogRepository,
    private val cryptoEngine: AesGcmCryptoEngine,
    private val envelopeKeyManager: EnvelopeKeyManager,
    private val cryptoDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    val outboundSharesState: StateFlow<UiState<List<SharePermissionRecord>>> =
        shareRepository.observeOutboundShares(currentUserId)
            .map<List<SharePermissionRecord>, UiState<List<SharePermissionRecord>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing outbound shares", rootError)
                emit(UiState.Error(toUserFriendlyError(rootError, "Unable to load shared files.")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val inboundSharesState: StateFlow<UiState<List<SharePermissionRecord>>> =
        shareRepository.observeInboundShares(currentUserId)
            .map<List<SharePermissionRecord>, UiState<List<SharePermissionRecord>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing inbound shares", rootError)
                emit(UiState.Error(toUserFriendlyError(rootError, "Unable to load received files.")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private val _lookupState = MutableStateFlow(RecipientLookupState())
    val lookupState: StateFlow<RecipientLookupState> = _lookupState.asStateFlow()

    private val _feedback = MutableStateFlow(ShareActionFeedback())
    val feedback: StateFlow<ShareActionFeedback> = _feedback.asStateFlow()

    fun clearFeedback() {
        _feedback.value = _feedback.value.copy(message = null, error = null)
    }

    fun resetLookup() {
        _lookupState.value = RecipientLookupState()
    }

    fun lookupRecipientByEmail(rawEmail: String) {
        val emailCheck = InputValidator.validateEmail(rawEmail)
        if (!emailCheck.isValid) {
            _lookupState.value = RecipientLookupState(queryEmail = rawEmail, error = emailCheck.errorMessage)
            return
        }
        val normalized = rawEmail.trim().lowercase()
        if (normalized == userEmail.trim().lowercase()) {
            _lookupState.value = RecipientLookupState(
                queryEmail = normalized,
                error = "You cannot share a file with your own account."
            )
            return
        }

        viewModelScope.launch {
            _lookupState.value = RecipientLookupState(searching = true, queryEmail = normalized)
            val hash = withContext(cryptoDispatcher) { cryptoEngine.hashNormalizedEmail(normalized) }
            val result = userRepository.lookupRecipientByEmailHash(hash)
            result.fold(
                onSuccess = { entry ->
                    if (entry == null) {
                        _lookupState.value = RecipientLookupState(
                            queryEmail = normalized,
                            error = "No registered CipherVault user found with that exact email address."
                        )
                    } else if (entry.uid == currentUserId) {
                        _lookupState.value = RecipientLookupState(
                            queryEmail = normalized,
                            error = "You cannot share a file with yourself."
                        )
                    } else {
                        _lookupState.value = RecipientLookupState(
                            queryEmail = normalized,
                            foundRecipient = entry
                        )
                    }
                },
                onFailure = { e ->
                    _lookupState.value = RecipientLookupState(
                        queryEmail = normalized,
                        error = toUserFriendlyError(e, "Failed to look up recipient.")
                    )
                }
            )
        }
    }

    fun shareFileWithRecipient(
        file: EncryptedFileRecord,
        sourceShareIfResharing: SharePermissionRecord?,
        recipient: UserLookupEntry,
        recipientEmail: String,
        permissions: Set<FilePermission>,
        expiryOption: ExpiryOption,
        emailVerified: Boolean,
        onShared: () -> Unit = {}
    ) {
        if (!emailVerified) {
            _feedback.value = ShareActionFeedback(
                error = "Email verification is required before sharing encrypted files."
            )
            return
        }
        if (permissions.isEmpty()) {
            _feedback.value = ShareActionFeedback(error = "Select at least one permission to grant.")
            return
        }

        val isOwner = file.ownerId == currentUserId
        if (!isOwner) {
            val eval = PermissionEvaluator.evaluateAccess(
                userId = currentUserId,
                file = file,
                share = sourceShareIfResharing,
                requiredPermission = FilePermission.RESHARE
            )
            if (!eval.allowed) {
                _feedback.value = ShareActionFeedback(
                    error = eval.denialReason ?: "You are not permitted to re-share this file."
                )
                return
            }
        }

        val sourceEnvelope = if (isOwner) {
            file.ownerKeyEnvelope
        } else {
            sourceShareIfResharing?.recipientKeyEnvelope.orEmpty()
        }

        viewModelScope.launch {
            _feedback.value = ShareActionFeedback(busy = true)
            try {
                // Step 1: Unwrap AES file key using local AndroidKeyStore private key,
                // then re-wrap with the recipient's RSA-2048 OAEP-SHA256 public key.
                val recipientKeyEnvelope = withContext(cryptoDispatcher) {
                    val rawAesKey = envelopeKeyManager.unwrapAesKey(currentUserId, sourceEnvelope)
                    try {
                        envelopeKeyManager.wrapAesKeyForPublicKey(
                            rawAesKey = rawAesKey,
                            recipientPublicKeyBase64 = recipient.publicKeyBase64
                        )
                    } finally {
                        rawAesKey.fill(0)
                    }
                }

                val expiresAt = expiryOption.durationMillis?.let { duration ->
                    Timestamp(Date(System.currentTimeMillis() + duration))
                }

                val existingShare = shareRepository.getShare(file.id, recipient.uid).getOrNull()
                val latestFile = fileRepository.getEncryptedFile(file.id).getOrNull() ?: file

                val result = shareRepository.grantOrUpdateShare(
                    file = latestFile,
                    recipient = recipient,
                    recipientEmail = recipientEmail,
                    grantedByUid = currentUserId,
                    permissions = permissions,
                    recipientKeyEnvelope = recipientKeyEnvelope,
                    expiresAt = expiresAt,
                    isUpdate = existingShare != null
                )

                result.fold(
                    onSuccess = {
                        auditLogRepository.recordEvent(
                            actorUid = currentUserId,
                            actorEmail = userEmail,
                            fileOwnerUid = file.ownerId,
                            eventType = if (existingShare != null) AuditEventType.PERMISSION_MODIFIED else AuditEventType.FILE_SHARED,
                            status = AuditResultStatus.SUCCESS,
                            summary = "Shared '${file.fileName}' with ${recipient.displayName} (${permissions.joinToString { it.label }}).",
                            fileId = file.id,
                            fileName = file.fileName
                        )
                        _feedback.value = ShareActionFeedback(
                            busy = false,
                            message = "Encrypted key envelope shared with ${recipient.displayName}."
                        )
                        resetLookup()
                        onShared()
                    },
                    onFailure = { e ->
                        _feedback.value = ShareActionFeedback(
                            busy = false,
                            error = toUserFriendlyError(e, "Unable to complete encrypted share.")
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feedback.value = ShareActionFeedback(
                    busy = false,
                    error = toUserFriendlyError(e, "Failed to wrap encryption key for recipient.")
                )
            }
        }
    }

    fun updateExistingSharePermissions(
        file: EncryptedFileRecord,
        share: SharePermissionRecord,
        newPermissions: Set<FilePermission>,
        expiryOption: ExpiryOption
    ) {
        if (!PermissionEvaluator.canModifyShare(currentUserId, share)) {
            _feedback.value = ShareActionFeedback(error = "Only the file owner can modify permissions.")
            return
        }
        if (newPermissions.isEmpty()) {
            _feedback.value = ShareActionFeedback(error = "Select at least one permission or revoke access.")
            return
        }

        viewModelScope.launch {
            _feedback.value = ShareActionFeedback(busy = true)
            val expiresAt = expiryOption.durationMillis?.let { duration ->
                Timestamp(Date(System.currentTimeMillis() + duration))
            }
            val latestFile = fileRepository.getEncryptedFile(file.id).getOrNull() ?: file
            val recipientStub = UserLookupEntry(
                uid = share.recipientUid,
                displayName = share.recipientName,
                username = share.recipientEmail.substringBefore("@")
            )
            val result = shareRepository.grantOrUpdateShare(
                file = latestFile,
                recipient = recipientStub,
                recipientEmail = share.recipientEmail,
                grantedByUid = currentUserId,
                permissions = newPermissions,
                recipientKeyEnvelope = share.recipientKeyEnvelope,
                expiresAt = expiresAt,
                isUpdate = true
            )
            result.fold(
                onSuccess = {
                    auditLogRepository.recordEvent(
                        actorUid = currentUserId,
                        actorEmail = userEmail,
                        fileOwnerUid = currentUserId,
                        eventType = AuditEventType.PERMISSION_MODIFIED,
                        status = AuditResultStatus.SUCCESS,
                        summary = "Modified permissions for ${share.recipientEmail} on '${share.fileName}' to ${newPermissions.joinToString { it.label }}.",
                        fileId = share.fileId,
                        fileName = share.fileName
                    )
                    _feedback.value = ShareActionFeedback(
                        busy = false,
                        message = "Updated permissions for ${share.recipientName}."
                    )
                },
                onFailure = { e ->
                    _feedback.value = ShareActionFeedback(
                        busy = false,
                        error = toUserFriendlyError(e, "Unable to update share permissions.")
                    )
                }
            )
        }
    }

    fun revokeAccess(file: EncryptedFileRecord, share: SharePermissionRecord) {
        if (!PermissionEvaluator.canModifyShare(currentUserId, share)) {
            _feedback.value = ShareActionFeedback(error = "Only the file owner can revoke access.")
            return
        }

        viewModelScope.launch {
            _feedback.value = ShareActionFeedback(busy = true)
            val latestFile = fileRepository.getEncryptedFile(file.id).getOrNull() ?: file
            val result = shareRepository.revokeShare(latestFile, share)
            result.fold(
                onSuccess = {
                    auditLogRepository.recordEvent(
                        actorUid = currentUserId,
                        actorEmail = userEmail,
                        fileOwnerUid = currentUserId,
                        eventType = AuditEventType.PERMISSION_REVOKED,
                        status = AuditResultStatus.SUCCESS,
                        summary = "Revoked access for ${share.recipientEmail} on '${share.fileName}'.",
                        fileId = share.fileId,
                        fileName = share.fileName
                    )
                    _feedback.value = ShareActionFeedback(
                        busy = false,
                        message = "Access revoked for ${share.recipientName}. Future downloads are blocked."
                    )
                },
                onFailure = { e ->
                    _feedback.value = ShareActionFeedback(
                        busy = false,
                        error = toUserFriendlyError(e, "Unable to revoke access.")
                    )
                }
            )
        }
    }

    private companion object {
        const val TAG = "SharingVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
