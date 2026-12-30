package com.example.data

import com.example.domain.AuditEventType
import com.example.domain.AuditLogRecord
import com.example.domain.AuditResultStatus
import com.example.domain.EncryptedFileRecord
import com.example.domain.FilePermission
import com.example.domain.SharePermissionRecord
import com.example.domain.UserLookupEntry
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreShareRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : ShareRepository {

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before managing shares.")

    override fun observeOutboundShares(ownerId: String): Flow<List<SharePermissionRecord>> = flow {
        require(ownerId.isNotBlank()) { "Owner ID cannot be blank." }
        val path = "share_permissions"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", ownerId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SharePermissionRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == ownerId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeInboundShares(recipientId: String): Flow<List<SharePermissionRecord>> = flow {
        require(recipientId.isNotBlank()) { "Recipient ID cannot be blank." }
        val path = "share_permissions"
        emitAll(
            db.collection(path)
                .whereEqualTo("recipientUid", recipientId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SharePermissionRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == recipientId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun getShare(fileId: String, recipientUid: String): Result<SharePermissionRecord?> {
        val shareId = "${fileId}_${recipientUid}"
        val path = "share_permissions/$shareId"
        return try {
            requireUserId()
            val snap = db.collection("share_permissions").document(shareId).get().await()
            val record = if (snap.exists()) {
                snap.toObject(
                    SharePermissionRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            } else null
            Result.success(record)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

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
        val sharePath = "share_permissions/$shareId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == grantedByUid) { "Grantor UID does not match authenticated user." }
            require(recipient.uid != file.ownerId) { "Cannot share a file with its own owner." }
            require(permissions.isNotEmpty()) { "Select at least one permission." }

            val permissionStrings = permissions.map { it.name }.sorted()
            val updatedActive = (file.activeRecipientUids + recipient.uid).distinct().take(25)
            val updatedEditors = if (FilePermission.EDIT_METADATA in permissions) {
                (file.editRecipientUids + recipient.uid).distinct().take(25)
            } else {
                file.editRecipientUids.filterNot { it == recipient.uid }
            }
            val updatedResharers = if (FilePermission.RESHARE in permissions) {
                (file.reshareRecipientUids + recipient.uid).distinct().take(25)
            } else {
                file.reshareRecipientUids.filterNot { it == recipient.uid }
            }

            val shareRef = db.collection("share_permissions").document(shareId)
            val fileRef = db.collection("encrypted_files").document(file.id)

            val batch = db.batch()
            if (isUpdate) {
                val shareUpdates = mutableMapOf<String, Any?>(
                    "permissions" to permissionStrings,
                    "expiresAt" to expiresAt,
                    "status" to "ACTIVE",
                    "recipientKeyEnvelope" to recipientKeyEnvelope,
                    "fileName" to file.fileName,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.update(shareRef, shareUpdates)
            } else {
                val shareCreate = mutableMapOf<String, Any?>(
                    "fileId" to file.id,
                    "fileName" to file.fileName,
                    "mimeType" to file.mimeType,
                    "originalSizeBytes" to file.originalSizeBytes,
                    "ownerId" to file.ownerId,
                    "ownerName" to file.ownerName,
                    "ownerEmail" to file.ownerEmail,
                    "grantedByUid" to activeUid,
                    "recipientUid" to recipient.uid,
                    "recipientName" to recipient.displayName,
                    "recipientEmail" to recipientEmail.trim().lowercase(),
                    "permissions" to permissionStrings,
                    "recipientKeyEnvelope" to recipientKeyEnvelope,
                    "status" to "ACTIVE",
                    "expiresAt" to expiresAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(shareRef, shareCreate)
            }

            batch.update(
                fileRef,
                mapOf(
                    "activeRecipientUids" to updatedActive,
                    "editRecipientUids" to updatedEditors,
                    "reshareRecipientUids" to updatedResharers,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isUpdate) OperationType.UPDATE else OperationType.CREATE, sharePath)
            Result.failure(e)
        }
    }

    override suspend fun revokeShare(
        file: EncryptedFileRecord,
        share: SharePermissionRecord
    ): Result<Unit> {
        val shareId = "${share.fileId}_${share.recipientUid}"
        val sharePath = "share_permissions/$shareId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == share.ownerId) { "Only the file owner can revoke access permissions." }

            val shareRef = db.collection("share_permissions").document(shareId)
            val fileRef = db.collection("encrypted_files").document(share.fileId)

            val batch = db.batch()
            batch.update(
                shareRef,
                mapOf(
                    "status" to "REVOKED",
                    "revokedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                fileRef,
                mapOf(
                    "activeRecipientUids" to file.activeRecipientUids.filterNot { it == share.recipientUid },
                    "editRecipientUids" to file.editRecipientUids.filterNot { it == share.recipientUid },
                    "reshareRecipientUids" to file.reshareRecipientUids.filterNot { it == share.recipientUid },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, sharePath)
            Result.failure(e)
        }
    }
}

class FirestoreAuditLogRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : AuditLogRepository {

    override fun observeUserAuditLogs(userId: String): Flow<List<AuditLogRecord>> = flow {
        require(userId.isNotBlank()) { "User ID cannot be blank." }
        val path = "audit_logs"
        val actorStream = db.collection(path)
            .whereEqualTo("actorUid", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(AuditLogRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        val ownerStream = db.collection(path)
            .whereEqualTo("fileOwnerUid", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(AuditLogRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

        emitAll(
            combine(actorStream, ownerStream) { actorLogs, ownerLogs ->
                (actorLogs + ownerLogs)
                    .associateBy { it.id }
                    .values
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }.catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val toLog = firestoreError ?: (error as? Exception)
                if (toLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(toLog, OperationType.LIST, path)
                }
                throw error
            }
        )
    }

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
        val path = "audit_logs"
        return try {
            val activeUid = auth.currentUser?.uid
                ?: return Result.failure(IllegalStateException("Cannot record audit event while signed out."))
            check(activeUid == actorUid) { "Actor UID must match authenticated user." }
            val docRef = db.collection(path).document()
            val payload = mutableMapOf<String, Any?>(
                "actorUid" to activeUid,
                "actorEmail" to actorEmail.take(254),
                "fileOwnerUid" to fileOwnerUid.ifBlank { activeUid },
                "fileId" to fileId?.take(128),
                "fileName" to fileName?.take(160),
                "eventType" to eventType.name,
                "status" to status.name,
                "summary" to summary.take(300).ifBlank { eventType.label },
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
