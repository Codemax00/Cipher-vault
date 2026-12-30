package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.vaultPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ciphervault_preferences"
)

data class VaultSettingsState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val requirePassphraseOnSensitiveActions: Boolean = false
)

class ThemePreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REQUIRE_PASSPHRASE = booleanPreferencesKey("require_passphrase")
    }

    val settingsFlow: Flow<VaultSettingsState> = context.vaultPrefsDataStore.data.map { prefs ->
        VaultSettingsState(
            themeMode = ThemeMode.fromRaw(prefs[Keys.THEME_MODE]),
            requirePassphraseOnSensitiveActions = prefs[Keys.REQUIRE_PASSPHRASE] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vaultPrefsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setRequirePassphrase(enabled: Boolean) {
        context.vaultPrefsDataStore.edit { prefs ->
            prefs[Keys.REQUIRE_PASSPHRASE] = enabled
        }
    }
}
