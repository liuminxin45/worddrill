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
import com.worddrill.app.domain.scheduler.ReviewLoop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PracticeSessionUiState(
    val currentItem: QuizItem? = null,
    val currentIndex: Int = 0,
    val totalPlanned: Int = 0,
    val position: Int = 0,
    val repeating: Boolean = false,
    val waiting: Boolean = false,
    val canUndo: Boolean = false,
    val unresolved: Set<Long> = emptySet(),
    val answered: Boolean = false,
    val timedOut: Boolean = false,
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
    private var deck: QuickDeck? = null
    private var wordsById = emptyMap<Long, Word>()
    private var loop = ReviewLoop(emptyList())
    private val records = mutableListOf<AnswerRecord>()
    var clock = QuestionClock(SystemClock::elapsedRealtime)
        private set
    private var alarm: Job? = null
    val needsExitConfirmation: Boolean
        get() = hasRound && !state.value.finished && state.value.error == null
    private var write: Job? = null
    private val snapshots = mutableListOf<Deferred<ReviewRepository.WordProgressSnapshot?>>()

    fun start(bookId: Long, selectedMode: PracticeMode, count: Int) {
        require(selectedMode == PracticeMode.FLASHCARD || selectedMode == PracticeMode.EN_ZH)
        pauseQuestion()
        loader?.cancel()
        hasRound = true
        leaving = false
        wordsById = emptyMap()
        loop = ReviewLoop(emptyList())
        records.clear()
        snapshots.clear()
        deck = null
        state.value = PracticeSessionUiState()
        loader = viewModelScope.launch {
            try {
                write?.join()
                val repo = container.wordBookRepository
                val words = repo.wordsOfBooks(setOf(bookId), limit = Int.MAX_VALUE)
                val plan = container.reviewRepository.studyOrder(bookId, count)
                val initialStreaks = container.reviewRepository.activeStreaks(bookId)
                val (selected, bank) = withContext(container.dispatchers.default) {
                    val pool = words.filter { it.text.isNotBlank() && it.meaning.isNotBlank() }
                    val byId = pool.associateBy { it.id }
                    val page = plan.mapNotNull { byId[it] }
                    page to if (selectedMode == PracticeMode.EN_ZH) QuickDeck(pool, Confuse.Pool(pool)) else null
                }
                if (selected.isEmpty()) {
                    state.update { it.copy(error = if (count == -2) "暂时没有错题。" else if (count == -1) "暂时没有可复习的词。" else "没有可练习的单词，请到设置中切换词库。") }
                } else if (bank != null && !bank.usable) {
                    state.update { it.copy(error = "英译汉需要至少 4 个不同的中文释义。这本词库可以用闪卡快刷。") }
                } else {
                    wordsById = selected.associateBy { it.id }
                    loop = ReviewLoop(selected.map { it.id }, initialStreaks)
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
    private fun show(index: Int, afterBreak: Boolean = false) {
        pauseQuestion()
        val word = loop.current?.let { wordsById.getValue(it) }
        if (word == null) {
            state.update { PracticeSessionUiState(writeFailed = it.writeFailed, finished = true, records = records.toList(), unresolved = loop.unresolved) }
            return
        }
        if (!afterBreak && loop.needsBreak) {
            // Remove the previous answer (and its effects) before the same word
            // returns. Only foreground time counts and no question clock runs here.
            state.update { PracticeSessionUiState(currentIndex = index, waiting = true, writeFailed = it.writeFailed) }
            return
        }
        val item = deck?.question(word) ?: QuizItem(
            word = word, prompt = word.text, answer = word.meaningWithPos,
            mode = PracticeMode.FLASHCARD, flashcard = true,
        )
        clock = QuestionClock(SystemClock::elapsedRealtime)
        state.update {
            PracticeSessionUiState(
                currentItem = item, currentIndex = index, totalPlanned = loop.total,
                position = loop.position, repeating = loop.repeating, canUndo = loop.canUndo, writeFailed = it.writeFailed,
            )
        }
    }

    fun retryWrong() {
        if (!state.value.finished || leaving) return
        if (state.value.unresolved.isEmpty()) return
        loop.continueUnresolved()
        snapshots.clear()
        show(records.size)
    }

    fun finishBreak(index: Int) {
        val s = state.value
        if (!leaving && s.waiting && s.currentIndex == index) show(index, afterBreak = true)
    }

    fun leave(onDone: () -> Unit) {
        if (leaving) return
        leaving = true
        loader?.cancel()
        pauseQuestion()
        viewModelScope.launch {
            write?.join()
            hasRound = false
            wordsById = emptyMap()
            loop = ReviewLoop(emptyList())
            snapshots.clear()
            records.clear()
            deck = null
            state.value = PracticeSessionUiState()
            onDone()
        }
    }

    fun stopSpeech() = container.recordedVoice.stop()

    // Start on display, not while reading the book or laying out the previous question.
    fun resumeQuestion(item: QuizItem) {
        if (leaving || state.value.currentItem !== item || state.value.answered) return
        clock.resume()
        val currentClock = clock
        alarm?.cancel()
        alarm = viewModelScope.launch {
            while (currentClock === clock && !leaving && state.value.currentItem === item && !state.value.answered) {
                val remaining = currentClock.remaining()
                if (remaining == 0L) {
                    takeTime(item, onlyIfDue = true)
                    break
                }
                delay(remaining)
            }
        }
    }

    fun pauseQuestion() {
        clock.pause()
        alarm?.cancel()
        alarm = null
        stopSpeech()
    }

    private fun takeTime(item: QuizItem, onlyIfDue: Boolean = false): Long? {
        val elapsed = clock.claim(onlyIfDue) ?: return null
        if (elapsed < QuestionClock.LIMIT_MS) return elapsed
        record(item, false, "超时", elapsed)
        // Keep the solution visible. An unattended phone must not lose the whole book.
        state.update {
            it.copy(answered = true, timedOut = true, cardFlipped = item.flashcard, lastCorrect = false)
        }
        return null
    }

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
        val elapsed = takeTime(item) ?: return
        val correct = choice == item.correctOption
        record(item, correct, item.options.getOrNull(choice) ?: "不认识", elapsed)
        state.update {
            it.copy(answered = true, selectedOption = choice, lastCorrect = correct)
        }
    }

    fun advanceAnswered(index: Int) {
        val s = state.value
        if (!leaving && s.currentIndex == index && s.answered) show(index + 1)
    }

    fun flipFlashcard() {
        if (!leaving && !state.value.answered && state.value.currentItem?.flashcard == true) state.update { it.copy(cardFlipped = !it.cardFlipped) }
    }

    fun rateCard(index: Int, remembered: Boolean) {
        val s = state.value
        val item = s.currentItem ?: return
        if (leaving || s.currentIndex != index || !item.flashcard || s.answered) return
        val elapsed = takeTime(item) ?: return
        record(item, remembered, if (remembered) "记得" else "忘了", elapsed)
        if (!remembered && !s.cardFlipped) {
            state.update { it.copy(answered = true, cardFlipped = true) }
        } else show(index + 1)
    }

    // Persist gestures in order, including fast swipes immediately followed by undo/exit.
    private fun record(item: QuizItem, correct: Boolean, answer: String, elapsed: Long) {
        val repeat = loop.repeating
        loop.answer(correct)
        records.add(AnswerRecord(
            wordId = item.word.id, word = item.word.text, meaning = item.word.meaningWithPos,
            answer = item.answer, userAnswer = answer, correct = correct, elapsedMs = elapsed,
        ))
        val previous = write
        val task = container.appScope.async {
            previous?.join()
            try {
                container.reviewRepository.recordAnswer(item.word.id, item.mode, correct, elapsed, response = answer, automaticRepeat = repeat)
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
        if (leaving || s.answered || s.currentItem?.flashcard != true || s.currentIndex < 1 || snapshots.isEmpty()) return
        val snapshot = snapshots.removeAt(snapshots.lastIndex)
        records.removeAt(records.lastIndex)
        loop.undo()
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
        pauseQuestion()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            PracticeSessionViewModel(container) as T
    }
}
