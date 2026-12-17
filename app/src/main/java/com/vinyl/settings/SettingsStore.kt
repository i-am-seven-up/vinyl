package com.vinyl.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal val Context.settingsDataStore by preferencesDataStore(name = "settings")

internal enum class AppTheme { SYSTEM, LIGHT, DARK }

internal data class AppPreferences(
    val theme: AppTheme = AppTheme.SYSTEM,
    val sortDescending: Boolean = false,
)

internal class SettingsStore(private val dataStore: DataStore<Preferences>) {
    private val themeKey = stringPreferencesKey("theme")
    private val sortDescendingKey = booleanPreferencesKey("sort_descending")

    fun observeTheme(): Flow<AppTheme> = dataStore.data.map { preferences ->
        AppTheme.entries.find { it.name == preferences[themeKey] } ?: AppTheme.SYSTEM
    }

    fun observePreferences(): Flow<AppPreferences> = dataStore.data.map { preferences ->
        AppPreferences(
            theme = AppTheme.entries.find { it.name == preferences[themeKey] } ?: AppTheme.SYSTEM,
            sortDescending = preferences[sortDescendingKey] ?: false,
        )
    }

    suspend fun setTheme(theme: AppTheme) {
        dataStore.edit { it[themeKey] = theme.name }
    }

    suspend fun setSortDescending(descending: Boolean) {
        dataStore.edit { it[sortDescendingKey] = descending }
    }
}
