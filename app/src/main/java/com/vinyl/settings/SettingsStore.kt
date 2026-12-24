package com.vinyl.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal val Context.settingsDataStore by preferencesDataStore(name = "settings")

internal enum class AppTheme { SYSTEM, LIGHT, DARK }

internal data class AppPreferences(
    val theme: AppTheme = AppTheme.SYSTEM,
    val sortDescending: Boolean = false,
    val crossfadeDurationSec: Int = 0,
    val crossfadeSkipSameAlbum: Boolean = true,
)

internal class SettingsStore(private val dataStore: DataStore<Preferences>) {
    private val themeKey = stringPreferencesKey("theme")
    private val sortDescendingKey = booleanPreferencesKey("sort_descending")
    private val crossfadeDurationKey = intPreferencesKey("crossfade_duration_sec")
    private val crossfadeSkipSameAlbumKey = booleanPreferencesKey("crossfade_skip_same_album")

    fun observeTheme(): Flow<AppTheme> = dataStore.data.map { preferences ->
        AppTheme.entries.find { it.name == preferences[themeKey] } ?: AppTheme.SYSTEM
    }

    fun observePreferences(): Flow<AppPreferences> = dataStore.data.map { preferences ->
        AppPreferences(
            theme = AppTheme.entries.find { it.name == preferences[themeKey] } ?: AppTheme.SYSTEM,
            sortDescending = preferences[sortDescendingKey] ?: false,
            crossfadeDurationSec = (preferences[crossfadeDurationKey] ?: 0).coerceIn(0, MAX_CROSSFADE_SECONDS),
            crossfadeSkipSameAlbum = preferences[crossfadeSkipSameAlbumKey] ?: true,
        )
    }

    suspend fun setTheme(theme: AppTheme) {
        dataStore.edit { it[themeKey] = theme.name }
    }

    suspend fun setSortDescending(descending: Boolean) {
        dataStore.edit { it[sortDescendingKey] = descending }
    }

    suspend fun setCrossfadeDurationSec(seconds: Int) {
        val clamped = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS)
        dataStore.edit { it[crossfadeDurationKey] = clamped }
    }

    suspend fun setCrossfadeSkipSameAlbum(skip: Boolean) {
        dataStore.edit { it[crossfadeSkipSameAlbumKey] = skip }
    }

    companion object {
        const val MAX_CROSSFADE_SECONDS = 12
    }
}
