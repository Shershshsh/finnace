package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
    val depositRemindersEnabled: Boolean = true,
    val githubRepoOverride: String = ""
)

class PreferencesStore(private val context: Context) {

    private object Keys {
        val CREDIT_REMINDERS = booleanPreferencesKey("credit_reminders_enabled")
        val DEPOSIT_REMINDERS = booleanPreferencesKey("deposit_reminders_enabled")
        val GITHUB_REPO_OVERRIDE = stringPreferencesKey("github_repo_override")
    }

    val preferencesFlow: Flow<AppPreferences> = context.balanceDataStore.data.map { prefs ->
        AppPreferences(
            creditRemindersEnabled = prefs[Keys.CREDIT_REMINDERS] ?: true,
            depositRemindersEnabled = prefs[Keys.DEPOSIT_REMINDERS] ?: true,
            githubRepoOverride = prefs[Keys.GITHUB_REPO_OVERRIDE].orEmpty()
        )
    }

    suspend fun setCreditRemindersEnabled(enabled: Boolean) {
        context.balanceDataStore.edit { it[Keys.CREDIT_REMINDERS] = enabled }
    }

    suspend fun setDepositRemindersEnabled(enabled: Boolean) {
        context.balanceDataStore.edit { it[Keys.DEPOSIT_REMINDERS] = enabled }
    }

    suspend fun setGithubRepoOverride(repoSlug: String) {
        val normalized = normalizeGithubRepoSlug(repoSlug)
        context.balanceDataStore.edit { it[Keys.GITHUB_REPO_OVERRIDE] = normalized }
    }

    suspend fun restorePreferences(creditEnabled: Boolean, depositEnabled: Boolean) {
        context.balanceDataStore.edit {
            it[Keys.CREDIT_REMINDERS] = creditEnabled
            it[Keys.DEPOSIT_REMINDERS] = depositEnabled
        }
    }

    companion object {
        fun normalizeGithubRepoSlug(raw: String): String {
            val trimmed = raw.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("github.com/")
                .removeSuffix(".git")
                .trim('/')
            val parts = trimmed.split('/').filter { it.isNotBlank() }
            return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else ""
        }
    }
}
