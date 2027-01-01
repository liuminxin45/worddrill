package com.worddrill.app.domain.scheduler

import kotlin.math.pow
import kotlin.math.roundToInt

/** Review windows are goals, not a clinical measurement of someone's vocabulary. */
object RecallPlan {
    const val DUE_ONLY = -1
    const val WRONG_ONLY = -2
    const val HOUR = 3_600_000L
    const val DAY = 24 * HOUR

    /** Wrong answers reset the stage. A successful relearn starts at a shorter first interval.
     * Each spaced success removes one unit of penalty. A rapid repeat never skips a stage. */
    fun delayMs(nextLevel: Int, lapses: Int): Long {
        if (nextLevel <= 0) {
            return when (lapses) {
                0, 1 -> 10L
                2 -> 5L
                else -> 2L
            } * 60_000L
        }
        val penalty = (lapses.coerceIn(0, 6) - (nextLevel - 1)).coerceIn(0, 3)
        return ReviewScheduler.intervalDays(nextLevel, true) * DAY / (1 + penalty)
    }

    data class Card(val id: Long, val covered: Boolean, val dueAt: Long?, val lapses: Int, val mistakes: Int = 0, val lastWrongAt: Long = 0)

    /** Mix one due card per three positions, retaining guaranteed progress even when overdue.
     * Never count the same card twice in a single request. The rest of the deck fills short sets. */
    fun select(cards: List<Card>, count: Int, now: Long): List<Long> {
        if (count == WRONG_ONLY) return cards.filter { it.mistakes > 0 }
            .sortedWith(compareByDescending<Card> { it.mistakes }.thenByDescending { it.lastWrongAt })
            .map { it.id }
        val (due, rest) = cards.partition { it.dueAt != null && it.dueAt <= now }
        val urgent = due.sortedWith(compareBy<Card> { it.dueAt }.thenByDescending { it.lapses })
        if (count == DUE_ONLY) return urgent.map { it.id }
        val size = if (count <= 0) cards.size else count.coerceAtMost(cards.size)
        val (new, seen) = rest.shuffled().partition { !it.covered }
        val ordered = ArrayList<Long>(size)
        var i = 0
        var j = 0
        while (ordered.size < size && (i < urgent.size || j < new.size)) {
            if (i < urgent.size && (j == new.size || ordered.size % 3 == 0)) {
                ordered.add(urgent[i++].id)
            } else {
                ordered.add(new[j++].id)
            }
        }
        if (ordered.size < size) {
            ordered.addAll(seen.sortedBy { it.dueAt ?: Long.MAX_VALUE }.take(size - ordered.size).map { it.id })
        }
        return ordered
    }

    /** P(recall) = 0.85 ^ (time since successful review / interval).
     * One word contributes at most 1; a lapse closes the old interval immediately. */
    fun retention(start: Long, due: Long, at: Long): Double {
        if (at < start) return 0.0
        val interval = (due - start).coerceIn(60_000L, DAY * 365)
        return 0.85.pow((at - start).toDouble() / interval)
    }

    /** Samples are ordered from oldest to newest. Closed windows are half open to avoid
     * counting a word twice at the exact instant that it is reviewed again. */
    class Timeline(private val times: LongArray) {
        private val totals = DoubleArray(times.size)
        fun add(start: Long, due: Long, end: Long = Long.MAX_VALUE) {
            var i = times.lastIndex
            while (i >= 0 && times[i] >= start) {
                if (times[i] < end) totals[i] += retention(start, due, times[i])
                i--
            }
        }
        fun values(): List<Int> = totals.map { it.roundToInt() }
    }
}

data class MemorySummary(
    val completed: Int = 0,
    val covered: Int = 0,
    val current: Int = 0,
    val day: List<Int> = emptyList(),
    val month: List<Int> = emptyList(),
    val nextDue: Long? = null,
)
