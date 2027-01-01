package com.worddrill.app.domain.scheduler

import com.worddrill.app.domain.scheduler.RecallPlan.Card
import org.junit.Assert.*
import org.junit.Test

class RecallPlanTest {
    @Test fun forgettingShortensReviewAndSpacedSuccessRecovers() {
        assertEquals(listOf(10L, 5L, 2L, 2L), (1..4).map { RecallPlan.delayMs(0, it) / 60_000 })
        assertEquals(listOf(1L, 2L, 4L, 7L, 15L, 30L, 60L), (1..7).map {
            RecallPlan.delayMs(it, 0) / RecallPlan.DAY
        })
        assertEquals(listOf(24L, 12L, 8L, 6L), (0..3).map { RecallPlan.delayMs(1, it) / RecallPlan.HOUR })
        assertEquals(RecallPlan.delayMs(7, 0), RecallPlan.delayMs(7, 27))
    }

    @Test fun dueOnlyAndMixedQueuesRespectTimeAndDoNotStarveUnseenWords() {
        val due = (1L..100L).map { Card(it, true, 1000L, it.toInt()) }
        val fresh = (101L..1200L).map { Card(it, false, null, 0) }
        val cards = due + fresh + Card(1201L, true, 1001L, 0)
        assertTrue(RecallPlan.select(cards, -1, 999L).isEmpty())
        assertEquals((100L downTo 1L).toList(), RecallPlan.select(cards, -1, 1000L))
        val mixed = RecallPlan.select(cards, 100, 1000L)
        assertEquals(100, mixed.distinct().size)
        assertEquals(34, mixed.count { it <= 100L })
        assertFalse(1201L in mixed)
        assertEquals(1000, RecallPlan.select(cards, 1000, 1000L).distinct().size)
        assertEquals(1201, RecallPlan.select(cards, 0, 1000L).distinct().size)
    }

    @Test fun forgettingCurveUsesEachWordsActualReviewWindow() {
        assertEquals(0.85, RecallPlan.retention(0, RecallPlan.DAY, RecallPlan.DAY), 1e-6)
        assertTrue(RecallPlan.retention(0, RecallPlan.DAY, 2 * RecallPlan.DAY) < 0.85)
        val t = RecallPlan.Timeline(longArrayOf(-1, 0, RecallPlan.DAY, RecallPlan.DAY * 2))
        repeat(10) {
            t.add(0, RecallPlan.DAY, RecallPlan.DAY)
            t.add(RecallPlan.DAY, 3 * RecallPlan.DAY, 2 * RecallPlan.DAY)
        }
        assertEquals(listOf(0, 10, 10, 0), t.values())
    }
}
