package com.vinyl.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vinyl.library.LibraryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class SettingsUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val sortDescending: Boolean = false,
    val crossfadeDurationSec: Int = 0,
    val crossfadeSkipSameAlbum: Boolean = true,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isScanning: Boolean = false,
    val scanCompleted: Boolean = false,
    val errorMessage: String? = null,
    val hasScanError: Boolean = false,
)

internal class SettingsViewModel(
    private val store: SettingsStore,
    private val library: LibraryRepository,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(SettingsUiState())
    val uiState = mutableUiState.asStateFlow()
    private var preferencesJob: Job? = null

    init { observePreferences() }

    fun retry() {
        if (uiState.value.hasScanError) {
            scanLibrary()
        } else {
            mutableUiState.update { it.copy(errorMessage = null) }
            observePreferences()
        }
    }

    private fun observePreferences() {
        preferencesJob?.cancel()
        preferencesJob = viewModelScope.launch {
            try {
                store.observePreferences().collect { prefs ->
                    mutableUiState.update {
                        it.copy(
                            theme = prefs.theme,
                            sortDescending = prefs.sortDescending,
                            crossfadeDurationSec = prefs.crossfadeDurationSec,
                            crossfadeSkipSameAlbum = prefs.crossfadeSkipSameAlbum,
                            isLoading = false,
                        )
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableUiState.update {
                    it.copy(isLoading = false, errorMessage = error.message ?: "Không đọc được cài đặt")
                }
            }
        }
    }

    fun setTheme(theme: AppTheme) {
        updatePreference("Không lưu được giao diện") { store.setTheme(theme) }
    }

    fun setSortDescending(descending: Boolean) {
        updatePreference("Không lưu được thứ tự sắp xếp") { store.setSortDescending(descending) }
    }

    fun setCrossfadeDurationSec(seconds: Int) {
        updatePreference("Không lưu được cài đặt crossfade") { store.setCrossfadeDurationSec(seconds) }
    }

    fun setCrossfadeSkipSameAlbum(skip: Boolean) {
        updatePreference("Không lưu được cài đặt crossfade") { store.setCrossfadeSkipSameAlbum(skip) }
    }

    private fun updatePreference(fallbackError: String, write: suspend () -> Unit) {
        if (uiState.value.isSaving) return
        mutableUiState.update { it.copy(isSaving = true, errorMessage = null, hasScanError = false) }
        viewModelScope.launch {
            try {
                write()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableUiState.update { it.copy(errorMessage = error.message ?: fallbackError) }
            } finally {
                mutableUiState.update { it.copy(isSaving = false) }
            }
        }
    }

    fun scanLibrary() {
        if (uiState.value.isScanning) return
        mutableUiState.update { it.copy(isScanning = true, scanCompleted = false, errorMessage = null, hasScanError = false) }
        viewModelScope.launch {
            try {
                library.scanLibrary()
                mutableUiState.update { it.copy(scanCompleted = true) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableUiState.update {
                    it.copy(
                        hasScanError = true,
                        errorMessage = if (error is SecurityException) {
                            "Cần cấp quyền đọc âm thanh trước khi quét"
                        } else {
                            "Không quét được nhạc. Thư viện cũ được giữ nguyên."
                        },
                    )
                }
            } finally {
                mutableUiState.update { it.copy(isScanning = false) }
            }
        }
    }
}
