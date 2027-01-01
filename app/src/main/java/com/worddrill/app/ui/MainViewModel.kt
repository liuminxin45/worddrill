package com.worddrill.app.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.worddrill.app.di.AppContainer
import com.worddrill.app.domain.model.Book
import com.worddrill.app.domain.model.MasteryStats
import com.worddrill.app.domain.model.StudySummary
import com.worddrill.app.domain.scheduler.MemorySummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class MainUiState(
    val loading: Boolean = true,
    val books: List<Book> = emptyList(),
    val selectedBook: Book? = null,
    val summary: StudySummary = StudySummary(0, 30, 0, 0, 0, 0, emptyList()),
    val mastery: MasteryStats = MasteryStats(0, 0, 0, 0, 0, 0),
    val noticeMessage: String? = null,
    val memory: MemorySummary = MemorySummary(),
    val wrongCount: Int = 0,
)

class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(MainUiState())
    val uiState = state.asStateFlow()
    private var refreshJob: Job? = null
    private var pulse: Job? = null

    init { refreshAll() }

    fun refreshAll() {
        pulse?.cancel()
        refreshJob?.cancel()
        state.update { it.copy(loading = true) }
        refreshJob = viewModelScope.launch {
            try {
                val books = container.wordBookRepository.books()
                val snap = container.settingsStore.snapshot()
                val selected = books.firstOrNull { it.id == snap.selectedBookId } ?: books.firstOrNull()
                if (selected != null && selected.id != snap.selectedBookId) {
                    container.settingsStore.setSelectedBookId(selected.id)
                }
                val summary = container.statsRepository.studySummary(1, snap.dailyGoal, selected?.id)
                val mastery = container.statsRepository.masteryStats(selected?.id)
                val memory = selected?.let { container.reviewRepository.memorySummary(it.id) } ?: MemorySummary()
                val wrongCount = selected?.let { container.reviewRepository.mistakeCount(it.id) } ?: 0
                state.update {
                    it.copy(loading = false, books = books, selectedBook = selected, summary = summary, mastery = mastery, memory = memory, wrongCount = wrongCount)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.update { it.copy(loading = false, noticeMessage = "读取词库失败，请重新打开应用") }
            }
        }
    }

    fun refreshMemory() {
        val selected = state.value.selectedBook ?: return
        if (state.value.loading || pulse?.isActive == true) return
        pulse = viewModelScope.launch {
            try {
                val summary = container.statsRepository.studySummary(1, state.value.summary.dailyGoal, selected.id)
                val memory = container.reviewRepository.memorySummary(selected.id)
                val wrongCount = container.reviewRepository.mistakeCount(selected.id)
                state.update { current ->
                    if (current.loading || current.selectedBook?.id != selected.id) current
                    else current.copy(memory = memory, summary = summary, wrongCount = wrongCount)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Leave the last successful snapshot visible; the next pulse will retry.
            }
        }
    }

    fun selectBook(book: Book) {
        container.settingsStore.setSelectedBookId(book.id)
        refreshAll()
    }

    fun showNotice(message: String) { state.update { it.copy(noticeMessage = message) } }

    fun consumeNotice() { state.update { it.copy(noticeMessage = null) } }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(container) as T
    }
}
