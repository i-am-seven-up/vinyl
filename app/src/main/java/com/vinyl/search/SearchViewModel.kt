package com.vinyl.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vinyl.library.LibraryRepository
import com.vinyl.shared.database.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val songs: List<Song> = emptyList(),
    val errorMessage: String? = null,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
internal class SearchViewModel(private val repository: LibraryRepository, private val savedState: SavedStateHandle) : ViewModel() {
    private val mutableUiState = MutableStateFlow(SearchUiState(query = savedState["query"] ?: ""))
    val uiState = mutableUiState.asStateFlow()
    private var searchJob: Job? = null

    init { observeResults() }

    fun setQuery(query: String) {
        if (query == uiState.value.query) return
        savedState["query"] = query
        mutableUiState.update { it.copy(query = query, songs = emptyList(), isLoading = query.isNotBlank(), errorMessage = null) }
        if (searchJob?.isActive != true) observeResults()
    }

    fun retry() {
        mutableUiState.update { it.copy(isLoading = it.query.isNotBlank(), errorMessage = null) }
        observeResults()
    }

    private fun observeResults() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            savedState.getStateFlow("query", "").debounce(300).flatMapLatest { query ->
                if (query.isBlank()) {
                    flowOf(SearchBatch.Success(query, emptyList()))
                } else {
                    repository.observeSearchSongs(query)
                        .map<List<Song>, SearchBatch> { SearchBatch.Success(query, it) }
                        .catch { error ->
                            if (error is CancellationException) throw error
                            emit(SearchBatch.Failure(query, error.message ?: "Không tìm được nhạc"))
                        }
                }
            }.collect { batch ->
                // A result from before the debounce must not replace a newer query.
                if (batch.query != uiState.value.query) return@collect
                when (batch) {
                    is SearchBatch.Success -> mutableUiState.update {
                        it.copy(songs = batch.songs, isLoading = false, errorMessage = null)
                    }
                    is SearchBatch.Failure -> mutableUiState.update {
                        it.copy(songs = emptyList(), isLoading = false, errorMessage = batch.message)
                    }
                }
            }
        }
    }
}

private sealed interface SearchBatch {
    val query: String
    data class Success(override val query: String, val songs: List<Song>) : SearchBatch
    data class Failure(override val query: String, val message: String) : SearchBatch
}
