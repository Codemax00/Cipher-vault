package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

/**
 * Mandatory structured JSON error logger for Firestore operations plus
 * friendly user-facing error translator for network, permission, and cryptographic failures.
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    runCatching { Log.e("FirestoreError", "Firestore Error: $jsonString") }
    return jsonString
}

fun toUserFriendlyError(error: Throwable, fallback: String = "Operation failed. Please try again."): String {
    val causes = generateSequence(error) { it.cause }.toList()
    val firestoreErr = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
    if (firestoreErr != null) {
        return when (firestoreErr.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Access denied: your permission may be missing, expired, or revoked."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Unable to reach cloud vault. Check your internet connection and retry."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "Requested encrypted record was not found or was deleted."
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Request timed out. Please retry with a stable connection."
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
                "Cloud Firestore daily free-tier quota exceeded. Quota resets tomorrow."
            else -> firestoreErr.localizedMessage ?: fallback
        }
    }
    if (causes.any { it is AEADBadTagException }) {
        return "Decryption integrity check failed (GCM tag mismatch). File ciphertext may be corrupted or tampered."
    }
    return error.message?.takeIf { it.isNotBlank() } ?: fallback
}
