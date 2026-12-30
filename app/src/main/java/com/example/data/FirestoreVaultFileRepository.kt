package com.example.data

import com.example.domain.EncryptedFileRecord
import com.google.firebase.Firebase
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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreVaultFileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : VaultFileRepository {

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing encrypted files.")

    override fun observeOwnedFiles(userId: String): Flow<List<EncryptedFileRecord>> = flow {
        require(userId.isNotBlank()) { "User ID cannot be blank." }
        val path = "encrypted_files"
        emitAll(
            db.collection(path)
                .whereEqualTo("ownerId", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EncryptedFileRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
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

    override fun observeSharedWithMeFiles(userId: String): Flow<List<EncryptedFileRecord>> = flow {
        require(userId.isNotBlank()) { "User ID cannot be blank." }
        val path = "encrypted_files"
        emitAll(
            db.collection(path)
                .whereArrayContains("activeRecipientUids", userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EncryptedFileRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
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

    override suspend fun getEncryptedFile(fileId: String): Result<EncryptedFileRecord?> {
        val path = "encrypted_files/$fileId"
        return try {
            requireUserId()
            require(fileId.isNotBlank()) { "File ID must not be blank." }
            val snap = db.collection("encrypted_files").document(fileId).get().await()
            val record = if (snap.exists()) {
                snap.toObject(
                    EncryptedFileRecord::class.java,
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

    override suspend fun uploadEncryptedFileWithChunks(
        fileId: String,
        record: EncryptedFileRecord,
        base64Chunks: List<String>,
        onChunkUploaded: (Int, Int) -> Unit
    ): Result<Unit> {
        val filePath = "encrypted_files/$fileId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == record.ownerId) { "Owner UID mismatch during upload." }
            require(base64Chunks.isNotEmpty()) { "At least one encrypted chunk is required." }

            val fileRef = db.collection("encrypted_files").document(fileId)
            val filePayload = mapOf<String, Any>(
                "ownerId" to activeUid,
                "ownerName" to record.ownerName,
                "ownerEmail" to record.ownerEmail,
                "fileName" to record.fileName,
                "description" to record.description,
                "mimeType" to record.mimeType,
                "originalSizeBytes" to record.originalSizeBytes,
                "encryptedSizeBytes" to record.encryptedSizeBytes,
                "chunkCount" to base64Chunks.size,
                "algorithm" to record.algorithm,
                "ivBase64" to record.ivBase64,
                "ciphertextSha256" to record.ciphertextSha256,
                "ownerKeyEnvelope" to record.ownerKeyEnvelope,
                "activeRecipientUids" to emptyList<String>(),
                "editRecipientUids" to emptyList<String>(),
                "reshareRecipientUids" to emptyList<String>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            // Commit file metadata first so parent-gated chunk creates satisfy existsAfter/getAfter.
            fileRef.set(filePayload).await()

            val total = base64Chunks.size
            for ((index, chunkBase64) in base64Chunks.withIndex()) {
                val chunkRef = fileRef.collection("chunks").document("chunk_$index")
                val chunkPayload = mapOf<String, Any>(
                    "fileId" to fileId,
                    "ownerId" to activeUid,
                    "chunkIndex" to index,
                    "payloadBase64" to chunkBase64,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                chunkRef.set(chunkPayload).await()
                onChunkUploaded(index + 1, total)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, filePath)
            Result.failure(e)
        }
    }

    override suspend fun downloadEncryptedChunks(
        fileId: String,
        chunkCount: Int,
        onChunkDownloaded: (Int, Int) -> Unit
    ): Result<List<String>> {
        val basePath = "encrypted_files/$fileId/chunks"
        return try {
            requireUserId()
            require(chunkCount in 1..20) { "Invalid encrypted chunk count: $chunkCount" }
            val fileRef = db.collection("encrypted_files").document(fileId)
            val result = mutableListOf<String>()
            for (index in 0 until chunkCount) {
                val chunkSnap = fileRef.collection("chunks").document("chunk_$index").get().await()
                if (!chunkSnap.exists()) {
                    throw IllegalStateException("Encrypted chunk $index is missing or corrupted.")
                }
                val payload = chunkSnap.getString("payloadBase64")
                    ?: throw IllegalStateException("Encrypted chunk $index payload is invalid.")
                result.add(payload)
                onChunkDownloaded(index + 1, chunkCount)
            }
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, basePath)
            Result.failure(e)
        }
    }

    override suspend fun updateFileMetadata(
        fileId: String,
        newFileName: String,
        newDescription: String
    ): Result<Unit> {
        val path = "encrypted_files/$fileId"
        return try {
            requireUserId()
            require(fileId.isNotBlank()) { "File ID must not be blank." }
            db.collection("encrypted_files").document(fileId).update(
                mapOf(
                    "fileName" to newFileName.trim(),
                    "description" to newDescription.trim(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteEncryptedFile(fileId: String, chunkCount: Int): Result<Unit> {
        val path = "encrypted_files/$fileId"
        return try {
            requireUserId()
            val fileRef = db.collection("encrypted_files").document(fileId)
            for (index in 0 until chunkCount.coerceIn(0, 20)) {
                runCatching { fileRef.collection("chunks").document("chunk_$index").delete().await() }
            }
            fileRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
