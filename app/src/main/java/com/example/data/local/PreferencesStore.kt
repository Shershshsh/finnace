package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.balanceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "balance_preferences"
)

enum class ThemeMode(val storageKey: String, val labelRu: String) {
    SYSTEM("SYSTEM", "Системная"),
    LIGHT("LIGHT", "Светлая"),
    DARK("DARK", "Тёмная")
}

data class AppPreferences(
    val creditRemindersEnabled: Boolean = true,
    val depositRemindersEnabled: Boolean = true
)

class PreferencesStore(private val context: Context) {

    private object Keys {
        val CREDIT_REMINDERS = booleanPreferencesKey("credit_reminders_enabled")
        val DEPOSIT_REMINDERS = booleanPreferencesKey("deposit_reminders_enabled")
    }

    val preferencesFlow: Flow<AppPreferences> = context.balanceDataStore.data.map { prefs ->
        AppPreferences(
            creditRemindersEnabled = prefs[Keys.CREDIT_REMINDERS] ?: true,
            depositRemindersEnabled = prefs[Keys.DEPOSIT_REMINDERS] ?: true
        )
    }

    suspend fun setCreditRemindersEnabled(enabled: Boolean) {
        context.balanceDataStore.edit { it[Keys.CREDIT_REMINDERS] = enabled }
    }

    suspend fun setDepositRemindersEnabled(enabled: Boolean) {
        context.balanceDataStore.edit { it[Keys.DEPOSIT_REMINDERS] = enabled }
    }
}
