package com.worddrill.app.ui.practice

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.worddrill.app.data.repo.ReviewRepository
import com.worddrill.app.di.AppContainer
import com.worddrill.app.domain.model.AnswerRecord
import com.worddrill.app.domain.model.PracticeMode
import com.worddrill.app.domain.model.Word
import com.worddrill.app.domain.quiz.Confuse
import com.worddrill.app.domain.quiz.QuickDeck
import com.worddrill.app.domain.quiz.QuizItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PracticeSessionUiState(
    val currentItem: QuizItem? = null,
    val currentIndex: Int = 0,
    val totalPlanned: Int = 0,
    val answered: Boolean = false,
    val lastCorrect: Boolean = false,
    val selectedOption: Int = -1,
    val cardFlipped: Boolean = false,
    val voiceHint: String? = null,
    val error: String? = null,
    val writeFailed: Boolean = false,
    val finished: Boolean = false,
    val records: List<AnswerRecord> = emptyList(),
)

internal class PracticeSessionViewModel(private val container: AppContainer) : ViewModel() {
    private val state = MutableStateFlow(PracticeSessionUiState())
    val uiState = state.asStateFlow()
    var hasRound = false
        private set

    private var loader: Job? = null
    private var leaving = false
    private var book = -1L
    private var mode = PracticeMode.FLASHCARD
    private var deck: QuickDeck? = null
    private val queue = mutableListOf<Word>()
    private val requeued = mutableSetOf<Long>()
    private val records = mutableListOf<AnswerRecord>()
    private var shownAt = 0L
    private var write: Job? = null
    private val snapshots = mutableListOf<Deferred<ReviewRepository.WordProgressSnapshot?>>()

    fun start(bookId: Long, selectedMode: PracticeMode, count: Int, retry: Set<Long>? = null) {
        require(selectedMode == PracticeMode.FLASHCARD || selectedMode == PracticeMode.EN_ZH)
        stopSpeech()
        loader?.cancel()
        hasRound = true
        leaving = false
        book = bookId
        mode = selectedMode
        queue.clear()
        requeued.clear()
        records.clear()
        snapshots.clear()
        deck = null
        state.value = PracticeSessionUiState()
        loader = viewModelScope.launch {
            try {
                write?.join()
                val repo = container.wordBookRepository
                val words = repo.wordsOfBooks(setOf(bookId), limit = Int.MAX_VALUE)
                val seen = if (retry == null) repo.practicedWordIds() else emptySet()
                val (selected, bank) = withContext(container.dispatchers.default) {
                    val pool = words.filter { it.text.isNotBlank() && it.meaning.isNotBlank() }
                    val ordered = if (retry != null) pool.filter { it.id in retry }.shuffled() else {
                        // Fill the requested round without duplicates; see unseen words first.
                        val (fresh, old) = pool.shuffled().partition { !it.known && it.id !in seen }
                        fresh + old
                    }
                    val page = if (count > 0) ordered.take(count) else ordered
                    page to if (selectedMode == PracticeMode.EN_ZH) QuickDeck(pool, Confuse.Pool(pool)) else null
                }
                if (selected.isEmpty()) {
                    state.update { it.copy(error = "没有可练习的单词，请到设置中切换词库。") }
                } else if (bank != null && !bank.usable) {
                    state.update { it.copy(error = "英译汉需要至少 4 个不同的中文释义。这本词库可以用闪卡快刷。") }
                } else {
                    queue.addAll(selected)
                    deck = bank
                    show(0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.update { it.copy(error = "词库读取失败，请返回重试。") }
            }
        }
    }

    // Construct only the visible question. No per-word dictionary lookup or full-deck sorting.
    private fun show(index: Int) {
        stopSpeech()
        val word = queue.getOrNull(index)
        if (word == null) {
            state.update { PracticeSessionUiState(writeFailed = it.writeFailed, finished = true, records = records.toList()) }
            return
        }
        val item = deck?.question(word) ?: QuizItem(
            word = word, prompt = word.text, answer = word.meaningWithPos,
            mode = PracticeMode.FLASHCARD, flashcard = true,
        )
        shownAt = SystemClock.elapsedRealtime()
        state.update {
            PracticeSessionUiState(
                currentItem = item, currentIndex = index, totalPlanned = queue.size, writeFailed = it.writeFailed,
            )
        }
    }

    fun retryWrong() {
        if (!state.value.finished || leaving) return
        val ids = records.filterNot { it.correct }.map { it.wordId }.toSet()
        if (ids.isNotEmpty()) start(book, mode, ids.size, ids)
    }

    fun leave(onDone: () -> Unit) {
        if (leaving) return
        leaving = true
        loader?.cancel()
        stopSpeech()
        viewModelScope.launch {
            write?.join()
            hasRound = false
            queue.clear()
            snapshots.clear()
            records.clear()
            deck = null
            state.value = PracticeSessionUiState()
            onDone()
        }
    }

    fun stopSpeech() = container.recordedVoice.stop()

    fun speakCurrent() {
        val item = state.value.currentItem ?: return
        if (leaving) return
        state.update { it.copy(voiceHint = null) }
        container.recordedVoice.play(item.word.text) { message ->
            state.update {
                if (it.currentItem !== item) it
                else it.copy(voiceHint = message.ifBlank { "此词暂无真人录音" })
            }
        }
    }

    fun chooseQuick(index: Int, choice: Int) {
        val s = state.value
        val item = s.currentItem ?: return
        if (leaving || s.currentIndex != index || item.flashcard || s.answered) return
        if (choice != -1 && choice !in item.options.indices) return
        val correct = choice == item.correctOption
        record(item, correct, item.options.getOrNull(choice) ?: "不认识")
        if (!correct && requeued.add(item.word.id)) queue.add(item.word)
        state.update {
            it.copy(answered = true, selectedOption = choice, lastCorrect = correct, totalPlanned = queue.size)
        }
    }

    fun advanceQuick(index: Int) {
        val s = state.value
        if (!leaving && s.currentIndex == index && s.answered) show(index + 1)
    }

    fun flipFlashcard() {
        if (state.value.currentItem?.flashcard == true) state.update { it.copy(cardFlipped = !it.cardFlipped) }
    }

    fun rateCard(index: Int, remembered: Boolean) {
        val s = state.value
        val item = s.currentItem ?: return
        if (leaving || s.currentIndex != index || !item.flashcard) return
        record(item, remembered, if (remembered) "记得" else "忘了")
        show(index + 1)
    }

    // Persist gestures in order, including fast swipes immediately followed by undo/exit.
    private fun record(item: QuizItem, correct: Boolean, answer: String) {
        val elapsed = (SystemClock.elapsedRealtime() - shownAt).coerceAtLeast(0)
        records.add(AnswerRecord(
            wordId = item.word.id, word = item.word.text, meaning = item.word.meaningWithPos,
            answer = item.answer, userAnswer = answer, correct = correct, elapsedMs = elapsed,
        ))
        val previous = write
        val task = container.appScope.async {
            previous?.join()
            try {
                container.reviewRepository.recordAnswer(item.word.id, item.mode, correct, elapsed)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.update { it.copy(writeFailed = true) }
                null
            }
        }
        write = task
        if (item.flashcard) snapshots.add(task)
    }

    fun undoCard() {
        val s = state.value
        if (leaving || s.currentItem?.flashcard != true || s.currentIndex < 1 || snapshots.isEmpty()) return
        val snapshot = snapshots.removeAt(snapshots.lastIndex)
        records.removeAt(records.lastIndex)
        val previous = write
        write = container.appScope.launch {
            previous?.join()
            try {
                snapshot.await()?.let { container.reviewRepository.restoreSnapshot(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.update { it.copy(writeFailed = true) }
            }
        }
        show(s.currentIndex - 1)
    }

    override fun onCleared() {
        stopSpeech()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PracticeSessionViewModel(container) as T
    }
}
