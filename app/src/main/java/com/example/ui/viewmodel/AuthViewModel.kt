package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.AesGcmCryptoEngine
import com.example.crypto.EnvelopeKeyManager
import com.example.crypto.PassphraseCrypto
import com.example.data.AuditLogRepository
import com.example.data.UserRepository
import com.example.data.toUserFriendlyError
import com.example.domain.AuditEventType
import com.example.domain.AuditResultStatus
import com.example.domain.InputValidator
import com.example.domain.UiState
import com.example.domain.UserProfile
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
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
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class ProfileActionState(
    val busy: Boolean = false,
    val successMessage: String? = null,
    val errorMessage: String? = null,
    val hasLocalPrivateKey: Boolean = false
)

class UserSessionViewModel(
    private val currentUserId: String,
    private val userEmail: String,
    private val defaultDisplayName: String,
    private val initialEmailVerified: Boolean,
    private val userRepository: UserRepository,
    private val auditLogRepository: AuditLogRepository,
    private val cryptoEngine: AesGcmCryptoEngine,
    private val envelopeKeyManager: EnvelopeKeyManager,
    private val cryptoDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = userRepository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing user profile", rootError)
            emit(UiState.Error(toUserFriendlyError(rootError, "Unable to load your security profile.")))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _actionState = MutableStateFlow(
        ProfileActionState(hasLocalPrivateKey = runCatching { envelopeKeyManager.hasLocalPrivateKey(currentUserId) }.getOrDefault(false))
    )
    val actionState: StateFlow<ProfileActionState> = _actionState.asStateFlow()

    private val _emailVerified = MutableStateFlow(initialEmailVerified)
    val emailVerified: StateFlow<Boolean> = _emailVerified.asStateFlow()

    fun clearMessages() {
        _actionState.value = _actionState.value.copy(successMessage = null, errorMessage = null)
    }

    fun completeOnboardingRegistration(
        fullName: String,
        username: String,
        passphrase: String,
        confirmPassphrase: String,
        termsAccepted: Boolean,
        onComplete: () -> Unit = {}
    ) {
        val nameCheck = InputValidator.validateFullName(fullName)
        if (!nameCheck.isValid) {
            _actionState.value = _actionState.value.copy(errorMessage = nameCheck.errorMessage)
            return
        }
        val usernameCheck = InputValidator.validateUsername(username)
        if (!usernameCheck.isValid) {
            _actionState.value = _actionState.value.copy(errorMessage = usernameCheck.errorMessage)
            return
        }
        val emailCheck = InputValidator.validateEmail(userEmail)
        if (!emailCheck.isValid) {
            _actionState.value = _actionState.value.copy(errorMessage = emailCheck.errorMessage)
            return
        }
        val (_, passCheck) = InputValidator.validatePassphrase(passphrase, confirmPassphrase)
        if (!passCheck.isValid) {
            _actionState.value = _actionState.value.copy(errorMessage = passCheck.errorMessage)
            return
        }
        if (!termsAccepted) {
            _actionState.value = _actionState.value.copy(
                errorMessage = "Please accept the Terms of Use and Privacy Notice to activate your vault."
            )
            return
        }

        viewModelScope.launch {
            _actionState.value = _actionState.value.copy(busy = true, errorMessage = null, successMessage = null)
            try {
                val (keyIdentity, passphraseHash, emailHash) = withContext(cryptoDispatcher) {
                    val keyId = envelopeKeyManager.getOrCreateUserKeyPair(currentUserId)
                    val hash = PassphraseCrypto.hashPassphrase(passphrase.toCharArray())
                    val eHash = cryptoEngine.hashNormalizedEmail(userEmail)
                    Triple(keyId, hash, eHash)
                }

                val profile = UserProfile(
                    uid = currentUserId,
                    fullName = fullName.trim(),
                    username = username.trim(),
                    email = userEmail.trim().lowercase(),
                    emailHash = emailHash,
                    emailVerified = _emailVerified.value,
                    role = "USER",
                    publicKeyBase64 = keyIdentity.publicKeyBase64,
                    keyFingerprint = keyIdentity.fingerprint,
                    keyAlgorithm = keyIdentity.algorithm,
                    vaultPassphraseHash = passphraseHash,
                    termsAccepted = true,
                    onboardingCompleted = true
                )

                val result = userRepository.createUserProfileAndLookup(profile)
                result.fold(
                    onSuccess = {
                        auditLogRepository.recordEvent(
                            actorUid = currentUserId,
                            actorEmail = userEmail,
                            fileOwnerUid = currentUserId,
                            eventType = AuditEventType.KEYPAIR_GENERATED,
                            status = AuditResultStatus.SUCCESS,
                            summary = "Generated RSA-2048 Keystore keypair and registered vault profile (${keyIdentity.fingerprint.take(14)}...)"
                        )
                        auditLogRepository.recordEvent(
                            actorUid = currentUserId,
                            actorEmail = userEmail,
                            fileOwnerUid = currentUserId,
                            eventType = AuditEventType.LOGIN_SUCCESS,
                            status = AuditResultStatus.SUCCESS,
                            summary = "Completed vault registration and authenticated session."
                        )
                        _actionState.value = ProfileActionState(
                            busy = false,
                            successMessage = "Vault initialized with Android Keystore RSA-2048 keypair.",
                            hasLocalPrivateKey = true
                        )
                        onComplete()
                    },
                    onFailure = { error ->
                        _actionState.value = _actionState.value.copy(
                            busy = false,
                            errorMessage = toUserFriendlyError(error, "Failed to register vault profile.")
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionState.value = _actionState.value.copy(
                    busy = false,
                    errorMessage = toUserFriendlyError(e, "Failed to generate Android Keystore keypair.")
                )
            }
        }
    }

    fun updateProfileDetails(
        currentProfile: UserProfile,
        newFullName: String,
        newUsername: String
    ) {
        val nameCheck = InputValidator.validateFullName(newFullName)
        if (!nameCheck.isValid) {
            _actionState.value = _actionState.value.copy(errorMessage = nameCheck.errorMessage)
            return
        }
        val usernameCheck = InputValidator.validateUsername(newUsername)
        if (!usernameCheck.isValid) {
            _actionState.value = _actionState.value.copy(errorMessage = usernameCheck.errorMessage)
            return
        }

        viewModelScope.launch {
            _actionState.value = _actionState.value.copy(busy = true, errorMessage = null, successMessage = null)
            val result = userRepository.updateUserProfile(
                userId = currentUserId,
                emailHash = currentProfile.emailHash,
                fullName = newFullName,
                username = newUsername,
                emailVerified = _emailVerified.value
            )
            result.fold(
                onSuccess = {
                    auditLogRepository.recordEvent(
                        actorUid = currentUserId,
                        actorEmail = userEmail,
                        fileOwnerUid = currentUserId,
                        eventType = AuditEventType.PROFILE_UPDATED,
                        status = AuditResultStatus.SUCCESS,
                        summary = "Updated profile display name and username."
                    )
                    _actionState.value = _actionState.value.copy(
                        busy = false,
                        successMessage = "Profile updated."
                    )
                },
                onFailure = { e ->
                    _actionState.value = _actionState.value.copy(
                        busy = false,
                        errorMessage = toUserFriendlyError(e, "Unable to update profile.")
                    )
                }
            )
        }
    }

    fun updateVaultPassphrase(
        currentProfile: UserProfile,
        newPassphrase: String,
        confirmPassphrase: String
    ) {
        val (_, passCheck) = InputValidator.validatePassphrase(newPassphrase, confirmPassphrase)
        if (!passCheck.isValid) {
            _actionState.value = _actionState.value.copy(errorMessage = passCheck.errorMessage)
            return
        }

        viewModelScope.launch {
            _actionState.value = _actionState.value.copy(busy = true, errorMessage = null, successMessage = null)
            try {
                val hash = withContext(cryptoDispatcher) {
                    PassphraseCrypto.hashPassphrase(newPassphrase.toCharArray())
                }
                val result = userRepository.updateUserProfile(
                    userId = currentUserId,
                    emailHash = currentProfile.emailHash,
                    fullName = currentProfile.fullName,
                    username = currentProfile.username,
                    emailVerified = _emailVerified.value,
                    vaultPassphraseHash = hash
                )
                result.fold(
                    onSuccess = {
                        auditLogRepository.recordEvent(
                            actorUid = currentUserId,
                            actorEmail = userEmail,
                            fileOwnerUid = currentUserId,
                            eventType = AuditEventType.PROFILE_UPDATED,
                            status = AuditResultStatus.SUCCESS,
                            summary = "Rotated local vault PBKDF2 passphrase verifier."
                        )
                        _actionState.value = _actionState.value.copy(
                            busy = false,
                            successMessage = "Vault recovery passphrase updated securely."
                        )
                    },
                    onFailure = { e ->
                        _actionState.value = _actionState.value.copy(
                            busy = false,
                            errorMessage = toUserFriendlyError(e, "Failed to update vault passphrase.")
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionState.value = _actionState.value.copy(
                    busy = false,
                    errorMessage = toUserFriendlyError(e, "Failed to derive passphrase hash.")
                )
            }
        }
    }

    fun ensureOrRegenerateDeviceKeypair(currentProfile: UserProfile) {
        viewModelScope.launch {
            _actionState.value = _actionState.value.copy(busy = true, errorMessage = null, successMessage = null)
            try {
                val keyIdentity = withContext(cryptoDispatcher) {
                    envelopeKeyManager.getOrCreateUserKeyPair(currentUserId)
                }
                val result = userRepository.updateUserProfile(
                    userId = currentUserId,
                    emailHash = currentProfile.emailHash,
                    fullName = currentProfile.fullName,
                    username = currentProfile.username,
                    emailVerified = _emailVerified.value,
                    publicKeyBase64 = keyIdentity.publicKeyBase64,
                    keyFingerprint = keyIdentity.fingerprint
                )
                result.fold(
                    onSuccess = {
                        auditLogRepository.recordEvent(
                            actorUid = currentUserId,
                            actorEmail = userEmail,
                            fileOwnerUid = currentUserId,
                            eventType = AuditEventType.KEYPAIR_GENERATED,
                            status = AuditResultStatus.SUCCESS,
                            summary = "Synchronized Android Keystore RSA-2048 public key (${keyIdentity.fingerprint.take(14)}...)"
                        )
                        _actionState.value = ProfileActionState(
                            busy = false,
                            successMessage = "Device keypair verified and synchronized with cloud directory.",
                            hasLocalPrivateKey = true
                        )
                    },
                    onFailure = { e ->
                        _actionState.value = _actionState.value.copy(
                            busy = false,
                            errorMessage = toUserFriendlyError(e, "Unable to sync public key.")
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionState.value = _actionState.value.copy(
                    busy = false,
                    errorMessage = toUserFriendlyError(e, "Android Keystore key generation failed.")
                )
            }
        }
    }

    fun refreshEmailVerification(firebaseUser: FirebaseUser?, currentProfile: UserProfile?) {
        if (firebaseUser == null) return
        viewModelScope.launch {
            _actionState.value = _actionState.value.copy(busy = true, errorMessage = null, successMessage = null)
            try {
                firebaseUser.reload().await()
                val verified = firebaseUser.isEmailVerified
                _emailVerified.value = verified
                if (currentProfile != null && currentProfile.emailVerified != verified) {
                    userRepository.updateUserProfile(
                        userId = currentUserId,
                        emailHash = currentProfile.emailHash,
                        fullName = currentProfile.fullName,
                        username = currentProfile.username,
                        emailVerified = verified
                    )
                }
                _actionState.value = _actionState.value.copy(
                    busy = false,
                    successMessage = if (verified) {
                        "Email address is verified by Firebase Authentication."
                    } else {
                        "Email is still unverified. Check your inbox and refresh again."
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionState.value = _actionState.value.copy(
                    busy = false,
                    errorMessage = toUserFriendlyError(e, "Unable to refresh verification status.")
                )
            }
        }
    }

    fun sendVerificationEmail(firebaseUser: FirebaseUser?) {
        if (firebaseUser == null) return
        viewModelScope.launch {
            _actionState.value = _actionState.value.copy(busy = true, errorMessage = null, successMessage = null)
            try {
                firebaseUser.sendEmailVerification().await()
                _actionState.value = _actionState.value.copy(
                    busy = false,
                    successMessage = "Verification email sent to ${firebaseUser.email}."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actionState.value = _actionState.value.copy(
                    busy = false,
                    errorMessage = toUserFriendlyError(e, "Failed to send verification email.")
                )
            }
        }
    }

    suspend fun recordLogoutEvent() {
        auditLogRepository.recordEvent(
            actorUid = currentUserId,
            actorEmail = userEmail,
            fileOwnerUid = currentUserId,
            eventType = AuditEventType.LOGOUT,
            status = AuditResultStatus.SUCCESS,
            summary = "User signed out and cleared in-memory session state."
        )
    }

    fun suggestedDisplayName(): String = defaultDisplayName.ifBlank {
        userEmail.substringBefore("@").replaceFirstChar { it.uppercase() }
    }

    fun suggestedUsername(): String = userEmail
        .substringBefore("@")
        .lowercase()
        .replace(Regex("[^a-z0-9_.\\-]"), "_")
        .take(24)
        .let { if (it.length < 3) "${it}_vault" else it }

    private companion object {
        const val TAG = "UserSessionVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
