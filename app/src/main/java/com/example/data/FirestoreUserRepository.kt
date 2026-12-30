package com.example.data

import com.example.domain.UserLookupEntry
import com.example.domain.UserProfile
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

class FirestoreUserRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : UserRepository {

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "User ID cannot be blank." }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun getUserProfile(userId: String): Result<UserProfile?> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user profile fetch." }
            val snap = db.collection("users").document(userId).get().await()
            val profile = if (snap.exists()) {
                snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    override suspend fun createUserProfileAndLookup(profile: UserProfile): Result<Unit> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        val userPath = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == profile.uid) { "Authenticated UID does not match profile UID." }

            val userPayload = mutableMapOf<String, Any?>(
                "uid" to activeUid,
                "fullName" to profile.fullName.trim(),
                "username" to profile.username.trim(),
                "email" to profile.email.trim().lowercase(),
                "emailHash" to profile.emailHash,
                "emailVerified" to profile.emailVerified,
                "role" to "USER",
                "publicKeyBase64" to profile.publicKeyBase64,
                "keyFingerprint" to profile.keyFingerprint,
                "keyAlgorithm" to profile.keyAlgorithm,
                "vaultPassphraseHash" to profile.vaultPassphraseHash,
                "termsAccepted" to true,
                "onboardingCompleted" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val lookupPayload = mapOf<String, Any>(
                "uid" to activeUid,
                "displayName" to profile.fullName.trim(),
                "username" to profile.username.trim(),
                "emailHash" to profile.emailHash,
                "publicKeyBase64" to profile.publicKeyBase64,
                "keyFingerprint" to profile.keyFingerprint,
                "emailVerified" to profile.emailVerified,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val batch = db.batch()
            batch.set(db.collection("users").document(activeUid), userPayload)
            batch.set(db.collection("user_lookup").document(profile.emailHash), lookupPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, userPath)
            Result.failure(e)
        }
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
        val path = "users/$userId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == userId) { "Refusing cross-user profile update." }

            val userUpdates = mutableMapOf<String, Any>(
                "fullName" to fullName.trim(),
                "username" to username.trim(),
                "emailVerified" to emailVerified,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (publicKeyBase64 != null) userUpdates["publicKeyBase64"] = publicKeyBase64
            if (keyFingerprint != null) userUpdates["keyFingerprint"] = keyFingerprint
            if (vaultPassphraseHash != null) userUpdates["vaultPassphraseHash"] = vaultPassphraseHash

            val lookupUpdates = mutableMapOf<String, Any>(
                "displayName" to fullName.trim(),
                "username" to username.trim(),
                "emailVerified" to emailVerified,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (publicKeyBase64 != null) lookupUpdates["publicKeyBase64"] = publicKeyBase64
            if (keyFingerprint != null) lookupUpdates["keyFingerprint"] = keyFingerprint

            val batch = db.batch()
            batch.update(db.collection("users").document(activeUid), userUpdates)
            if (emailHash.length == 64) {
                batch.update(db.collection("user_lookup").document(emailHash), lookupUpdates)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun lookupRecipientByEmailHash(emailHash: String): Result<UserLookupEntry?> {
        val path = "user_lookup/$emailHash"
        return try {
            requireUserId()
            require(emailHash.length == 64) { "Invalid email lookup hash." }
            val snap = db.collection("user_lookup").document(emailHash).get().await()
            val entry = if (snap.exists()) {
                snap.toObject(UserLookupEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(entry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }
}
