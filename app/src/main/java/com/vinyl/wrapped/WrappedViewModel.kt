package com.vinyl.wrapped

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vinyl.shared.database.AlbumOverrideDao
import com.vinyl.shared.database.PlaybackDao
import com.vinyl.shared.database.SongDao
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class WrappedUiState(
    val isLoading: Boolean = true,
    val availableMonths: List<YearMonth> = listOf(YearMonth.now()),
    val selectedMonth: YearMonth = YearMonth.now(),
    val data: MonthlyWrappedData? = null,
    val isSharing: Boolean = false,
    val errorMessage: String? = null,
)

internal class WrappedViewModel(
    private val playbackDao: PlaybackDao,
    private val songDao: SongDao,
    private val albumOverrideDao: AlbumOverrideDao,
    private val shareCardRenderer: ShareCardRenderer,
) : ViewModel() {
    private val selectedMonthFlow = MutableStateFlow(YearMonth.now())
    private val mutableUiState = MutableStateFlow(WrappedUiState())
    val uiState = mutableUiState.asStateFlow()
    private var loadJob: Job? = null

    init { observeWrapped() }

    fun selectMonth(month: YearMonth) {
        selectedMonthFlow.value = month
        mutableUiState.update { it.copy(selectedMonth = month) }
    }

    fun retry() {
        mutableUiState.update { it.copy(isLoading = true, errorMessage = null) }
        observeWrapped()
    }

    fun clearError() {
        mutableUiState.update { it.copy(errorMessage = null) }
    }

    fun renderAndShare(format: ShareFormat, onRendered: (RenderedShareCard) -> Unit) {
        val data = uiState.value.data ?: return
        if (!data.hasData || uiState.value.isSharing) return
        mutableUiState.update { it.copy(isSharing = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val card = shareCardRenderer.renderCard(data, format)
                onRendered(card)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableUiState.update { it.copy(errorMessage = error.message ?: "Không tạo được ảnh chia sẻ") }
            } finally {
                mutableUiState.update { it.copy(isSharing = false) }
            }
        }
    }

    private fun observeWrapped() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                combine(
                    playbackDao.observePlayEvents(),
                    songDao.observeSongs(),
                    albumOverrideDao.observeAll(),
                    selectedMonthFlow,
                ) { events, songs, overrides, selectedMonth ->
                    val months = listAvailableWrappedMonths(events)
                    val activeMonth = if (selectedMonth in months) selectedMonth else months.first()
                    val wrapped = calculateMonthlyWrapped(activeMonth, events, songs, overrides)
                    Triple(months, activeMonth, wrapped)
                }.collect { (months, activeMonth, wrapped) ->
                    mutableUiState.update {
                        it.copy(
                            isLoading = false,
                            availableMonths = months,
                            selectedMonth = activeMonth,
                            data = wrapped,
                            errorMessage = null,
                        )
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableUiState.update { it.copy(isLoading = false, errorMessage = error.message ?: "Không tải được Wrapped") }
            }
        }
    }
}
