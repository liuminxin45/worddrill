package com.worddrill.app.domain.scheduler

import java.util.TreeSet

/**
 * One base pass plus optional, bounded retrieval practice. Due positions count all
 * answered questions, not just new words. Never consume the next base slot for a retry.
 * Outstanding streaks live in the existing mistakes table across sessions; positions
 * and retry budgets belong only to this session.
 */
internal class ReviewLoop(
    private val base: List<Long>,
    initialStreaks: Map<Long, Int> = emptyMap(),
) {
    private data class Repeat(val id: Long, val due: Int, val number: Int, val order: Int)
    private data class Change(val id: Long, val prior: Int?, val consumed: Repeat?, val added: Repeat?)

    // Same pending items, sorted by due position for the main pass and by
    // least-recent appearance for the short end-of-group rotation.
    private val due = TreeSet(compareBy<Repeat> { it.due }.thenBy { it.order })
    private val rotation = TreeSet(compareBy<Repeat> { it.order })
    private fun add(item: Repeat) { due.add(item); rotation.add(item) }
    private fun remove(item: Repeat) { due.remove(item); rotation.remove(item) }
    private val history = ArrayList<Change>()
    private val streaks = HashMap<Long, Int>().apply {
        for (id in base) initialStreaks[id]?.let { put(id, it) }
    }
    private var cursor = 0
    private var lastWordBeforeContinuation: Long? = null
    private val lastWord: Long? get() = history.lastOrNull()?.id ?: lastWordBeforeContinuation

    private fun ready(): Repeat? = when {
        due.isEmpty() -> null
        cursor < base.size -> due.first().takeIf { it.due <= history.size }
        else -> rotation.first()
    }

    val needsBreak: Boolean get() = current != null && current == lastWord
    val canUndo: Boolean get() = history.isNotEmpty()

    val current: Long? get() = ready()?.id ?: base.getOrNull(cursor)
    val repeating: Boolean get() = ready() != null
    val position: Int get() = if (repeating) cursor else cursor + 1
    val total: Int get() = base.size
    val unresolved: Set<Long> get() = streaks.keys.toSet()

    fun answer(correct: Boolean) {
        val id = checkNotNull(current)
        val repeat = ready()
        if (repeat != null) remove(repeat) else cursor++
        val prior = streaks[id]
        val streak = when {
            !correct -> 0
            prior == 0 -> 1
            else -> null
        }
        if (streak == null) streaks.remove(id) else streaks[id] = streak
        val used = repeat?.number ?: 0
        val added = if (streak != null && used < MAX_EXTRA) {
            val gap = if (streak == 0) 10 else 20
            Repeat(id, history.size + 1 + gap, used + 1, history.size).also(::add)
        } else null
        history.add(Change(id, prior, repeat, added))
    }

    /** Explicit same-session extension: no new base words and no automatic recursion. */
    fun continueUnresolved() {
        check(current == null && streaks.isNotEmpty())
        lastWordBeforeContinuation = lastWord
        history.clear()
        val remaining = base.filter { it in streaks }.sortedBy { it == lastWordBeforeContinuation }
        remaining.forEachIndexed { i, id ->
            add(Repeat(id, 0, 1, i - remaining.size))
        }
    }

    /** Restore even a collision between two due cards, without rebuilding the deck. */
    fun undo() {
        val change = history.removeAt(history.lastIndex)
        change.added?.let(::remove)
        if (change.consumed != null) add(change.consumed) else cursor--
        if (change.prior == null) streaks.remove(change.id) else streaks[change.id] = change.prior
    }

    private companion object {
        const val MAX_EXTRA = 3
    }
}
