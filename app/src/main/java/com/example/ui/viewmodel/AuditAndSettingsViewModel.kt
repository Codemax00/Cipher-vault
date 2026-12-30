package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuditLogRepository
import com.example.data.ThemePreferencesRepository
import com.example.data.VaultSettingsState
import com.example.data.toUserFriendlyError
import com.example.domain.AuditLogRecord
import com.example.domain.ThemeMode
import com.example.domain.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AuditViewModel(
    private val currentUserId: String,
    private val auditLogRepository: AuditLogRepository
) : ViewModel() {

    val auditLogsState: StateFlow<UiState<List<AuditLogRecord>>> =
        auditLogRepository.observeUserAuditLogs(currentUserId)
            .map<List<AuditLogRecord>, UiState<List<AuditLogRecord>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing audit logs", rootError)
                emit(UiState.Error(toUserFriendlyError(rootError, "Unable to load security activity history.")))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    private companion object {
        const val TAG = "AuditVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}

class SettingsViewModel(
    private val preferencesRepository: ThemePreferencesRepository
) : ViewModel() {

    val settingsState: StateFlow<VaultSettingsState> = preferencesRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = VaultSettingsState()
        )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun setRequirePassphrase(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setRequirePassphrase(enabled)
        }
    }
}
