package com.vinyl.personalization

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vinyl.library.LibraryRepository
import com.vinyl.shared.database.AlbumOverride
import com.vinyl.shared.database.AlbumSummary
import com.vinyl.shared.database.PLAYER_STYLE_DEFAULT
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class AlbumEditUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val album: AlbumSummary? = null,
    val override: AlbumOverride? = null,
    val titleInput: String = "",
    val artistInput: String = "",
    val yearInput: String = "",
    val useGeneratedArt: Boolean = false,
    val playerStyle: String = PLAYER_STYLE_DEFAULT,
    val customArtPath: String? = null,
    val errorMessage: String? = null,
    val savedSuccessfully: Boolean = false,
)

internal class AlbumEditViewModel(
    private val albumId: String,
    private val libraryRepository: LibraryRepository,
    private val personalizationRepository: PersonalizationRepository,
) : ViewModel() {
    private val mutableUiState = MutableStateFlow(AlbumEditUiState())
    val uiState = mutableUiState.asStateFlow()
    private var loadJob: Job? = null
    private var formInitialized = false

    init { observeAlbum() }

    private fun observeAlbum() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                combine(
                    libraryRepository.observeAlbums(),
                    personalizationRepository.observeOverride(albumId),
                ) { albums, override ->
                    albums.find { it.albumId == albumId } to override
                }.collect { (album, override) ->
                    mutableUiState.update { state ->
                        if (!formInitialized && album != null) {
                            formInitialized = true
                            state.copy(
                                isLoading = false,
                                album = album,
                                override = override,
                                titleInput = override?.title ?: album.title,
                                artistInput = override?.artist ?: album.artist,
                                yearInput = override?.year?.toString().orEmpty(),
                                useGeneratedArt = override?.useGeneratedArt ?: false,
                                playerStyle = override?.playerStyle ?: PLAYER_STYLE_DEFAULT,
                                customArtPath = override?.customArtPath,
                                errorMessage = null,
                            )
                        } else {
                            state.copy(
                                isLoading = false,
                                album = album,
                                override = override,
                                customArtPath = override?.customArtPath,
                                useGeneratedArt = if (override != null && state.customArtPath != override.customArtPath) {
                                    override.useGeneratedArt
                                } else {
                                    state.useGeneratedArt
                                },
                            )
                        }
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableUiState.update { it.copy(isLoading = false, errorMessage = error.message ?: "Không tải được album") }
            }
        }
    }

    fun setTitleInput(value: String) {
        mutableUiState.update { it.copy(titleInput = value, savedSuccessfully = false) }
    }

    fun setArtistInput(value: String) {
        mutableUiState.update { it.copy(artistInput = value, savedSuccessfully = false) }
    }

    fun setYearInput(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(4)
        mutableUiState.update { it.copy(yearInput = digitsOnly, savedSuccessfully = false) }
    }

    fun setUseGeneratedArt(enabled: Boolean) {
        mutableUiState.update { it.copy(useGeneratedArt = enabled, savedSuccessfully = false) }
    }

    fun setPlayerStyle(style: String) {
        mutableUiState.update { it.copy(playerStyle = style, savedSuccessfully = false) }
    }

    fun saveDetails() {
        val state = uiState.value
        if (state.isSaving) return
        val yearValue = state.yearInput.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
        if (state.yearInput.isNotBlank() && (yearValue == null || yearValue !in 1900..2100)) {
            mutableUiState.update { it.copy(errorMessage = "Năm phát hành phải nằm trong khoảng 1900–2100") }
            return
        }
        // The field is prefilled; saving it untouched must not override every song's artist.
        val isArtistUntouched = state.override?.artist == null && state.artistInput == state.album?.artist
        launchCommand("Không lưu được thông tin album") {
            personalizationRepository.setAlbumDetails(
                albumId = albumId,
                title = state.titleInput,
                artist = if (isArtistUntouched) null else state.artistInput,
                year = yearValue,
                useGeneratedArt = state.useGeneratedArt,
                playerStyle = state.playerStyle,
            )
            mutableUiState.update { it.copy(savedSuccessfully = true) }
        }
    }

    fun saveCroppedArtwork(sourceUri: Uri, cropRect: CropRect) {
        launchCommand("Không lưu được ảnh bìa") {
            personalizationRepository.setCustomArtwork(albumId, sourceUri, cropRect)
            mutableUiState.update { it.copy(useGeneratedArt = false, savedSuccessfully = false) }
        }
    }

    fun resetAlbum() {
        launchCommand("Không khôi phục được album gốc") {
            personalizationRepository.resetAlbum(albumId)
            formInitialized = false
            mutableUiState.update { it.copy(savedSuccessfully = true) }
        }
    }

    private fun launchCommand(fallback: String, block: suspend () -> Unit) {
        if (uiState.value.isSaving) return
        mutableUiState.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                block()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableUiState.update { it.copy(errorMessage = error.message ?: fallback) }
            } finally {
                mutableUiState.update { it.copy(isSaving = false) }
            }
        }
    }
}
