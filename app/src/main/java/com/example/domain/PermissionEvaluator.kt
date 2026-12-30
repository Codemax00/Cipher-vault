package com.example.domain

import com.google.firebase.Timestamp

data class AccessEvaluation(
    val allowed: Boolean,
    val role: UserRole,
    val effectiveStatus: ShareStatus,
    val grantedPermissions: Set<FilePermission>,
    val denialReason: String? = null
)

/**
 * Pure, deterministic RBAC and fine-grained access-control evaluator.
 * Mirrors backend Firestore Security Rules so every protected operation is verified
 * both locally before cryptographic execution and remotely on Firestore.
 */
object PermissionEvaluator {

    fun isExpired(share: SharePermissionRecord, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val expiresAt: Timestamp = share.expiresAt ?: return false
        return expiresAt.toDate().time <= nowMillis
    }

    fun isRevoked(share: SharePermissionRecord): Boolean =
        ShareStatus.fromRaw(share.status) == ShareStatus.REVOKED

    fun effectiveShareStatus(
        share: SharePermissionRecord,
        nowMillis: Long = System.currentTimeMillis()
    ): ShareStatus {
        if (isRevoked(share)) return ShareStatus.REVOKED
        if (isExpired(share, nowMillis)) return ShareStatus.EXPIRED
        return ShareStatus.ACTIVE
    }

    fun evaluateAccess(
        userId: String,
        file: EncryptedFileRecord,
        share: SharePermissionRecord?,
        requiredPermission: FilePermission,
        nowMillis: Long = System.currentTimeMillis()
    ): AccessEvaluation {
        if (userId.isBlank()) {
            return AccessEvaluation(
                allowed = false,
                role = UserRole.USER,
                effectiveStatus = ShareStatus.REVOKED,
                grantedPermissions = emptySet(),
                denialReason = "Authentication required to access encrypted files."
            )
        }

        if (file.ownerId == userId) {
            return AccessEvaluation(
                allowed = true,
                role = UserRole.FILE_OWNER,
                effectiveStatus = ShareStatus.ACTIVE,
                grantedPermissions = FilePermission.entries.toSet()
            )
        }

        if (share == null || share.fileId != file.id || share.recipientUid != userId) {
            return AccessEvaluation(
                allowed = false,
                role = UserRole.USER,
                effectiveStatus = ShareStatus.REVOKED,
                grantedPermissions = emptySet(),
                denialReason = "You do not have permission to access this file."
            )
        }

        if (isRevoked(share)) {
            return AccessEvaluation(
                allowed = false,
                role = UserRole.AUTHORIZED_RECIPIENT,
                effectiveStatus = ShareStatus.REVOKED,
                grantedPermissions = emptySet(),
                denialReason = "Access to this file has been revoked by the owner."
            )
        }

        if (isExpired(share, nowMillis)) {
            return AccessEvaluation(
                allowed = false,
                role = UserRole.AUTHORIZED_RECIPIENT,
                effectiveStatus = ShareStatus.EXPIRED,
                grantedPermissions = emptySet(),
                denialReason = "Your share permission for this file has expired."
            )
        }

        if (userId !in file.activeRecipientUids) {
            return AccessEvaluation(
                allowed = false,
                role = UserRole.AUTHORIZED_RECIPIENT,
                effectiveStatus = ShareStatus.REVOKED,
                grantedPermissions = emptySet(),
                denialReason = "Your active access grant has been removed from this file."
            )
        }

        val granted = share.parsedPermissions()
        val hasPerm = requiredPermission in granted ||
            (requiredPermission == FilePermission.VIEW && FilePermission.DOWNLOAD in granted)

        return if (hasPerm) {
            AccessEvaluation(
                allowed = true,
                role = UserRole.AUTHORIZED_RECIPIENT,
                effectiveStatus = ShareStatus.ACTIVE,
                grantedPermissions = granted
            )
        } else {
            AccessEvaluation(
                allowed = false,
                role = UserRole.AUTHORIZED_RECIPIENT,
                effectiveStatus = ShareStatus.ACTIVE,
                grantedPermissions = granted,
                denialReason = "Missing required permission: ${requiredPermission.label}."
            )
        }
    }

    fun canModifyShare(userId: String, share: SharePermissionRecord): Boolean =
        userId.isNotBlank() && share.ownerId == userId

    fun canDeleteFile(userId: String, file: EncryptedFileRecord): Boolean =
        userId.isNotBlank() && file.ownerId == userId
}
