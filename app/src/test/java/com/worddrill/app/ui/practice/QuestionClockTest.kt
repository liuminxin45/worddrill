package com.worddrill.app.ui.practice

import org.junit.Assert.*
import org.junit.Test

class QuestionClockTest {
    @Test fun timeoutCannotWinBeforeDeadlineOrBeRecordedTwice() {
        var time = 1_000L
        val clock = QuestionClock { time }
        clock.resume()
        time += 9_999
        assertNull(clock.claim(onlyIfDue = true))
        assertEquals(1L, clock.remaining())
        time++
        assertEquals(10_000L, requireNotNull(clock.claim(onlyIfDue = true)))
        assertNull(clock.claim())
        clock.resume()
        assertNull(clock.claim(onlyIfDue = true))
    }

    @Test fun backgroundAndExitDialogPreserveBudgetAcrossResume() {
        var time = 10_000L
        val clock = QuestionClock { time }
        time += 500L
        assertEquals(10_000L, clock.remaining())
        clock.resume()
        time += 3_700L
        clock.pause()
        clock.pause()
        time += 100_000L
        assertEquals(6_300L, clock.remaining())
        assertNull(clock.claim())
        clock.resume()
        time += 4_000L
        clock.resume()
        time += 2_299L
        assertEquals(9_999L, requireNotNull(clock.claim()))
        time += 100_000L
        assertNull(clock.claim(onlyIfDue = true))
        assertNull(clock.claim())
    }

    @Test fun tapProcessedAfterTenSecondsIsMissEvenBeforeAlarmFires() {
        var time = 0L
        val clock = QuestionClock { time }
        clock.resume()
        time += 10_150L
        assertEquals(10_000L, requireNotNull(clock.claim()))
        assertNull(clock.claim(onlyIfDue = true))
        assertEquals(0L, clock.remaining())
    }
}
