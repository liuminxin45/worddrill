package com.worddrill.app.ui.practice

/**
 * A single question owns the budget. Time is sampled on the UI thread using a monotonic
 * clock, never by counting animation frames. At 10,000 ms the timeout wins even when the
 * tap callback arrived before the pending timeout coroutine.
 */
internal class QuestionClock(private val now: () -> Long) {
    private var startedAt: Long? = null
    private var spent = 0L
    private var committed = false

    fun resume() {
        if (startedAt == null && !committed) startedAt = now()
    }

    fun pause() {
        spent = elapsed()
        startedAt = null
    }

    private fun elapsed(): Long {
        val start = startedAt ?: return spent
        return (spent + (now() - start).coerceAtLeast(0L)).coerceAtMost(LIMIT_MS)
    }

    fun remaining(): Long = LIMIT_MS - elapsed()

    /** Null = background, not due, or already committed. LIMIT_MS = automatically missed. */
    fun claim(onlyIfDue: Boolean = false): Long? {
        if (committed || startedAt == null) return null
        val used = elapsed()
        if (onlyIfDue && used < LIMIT_MS) return null
        committed = true
        spent = used
        startedAt = null
        return used
    }

    companion object {
        const val LIMIT_MS = 10_000L
    }
}
