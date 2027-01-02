package com.worddrill.app.domain.scheduler

import org.junit.Assert.*
import org.junit.Test

class ReviewLoopTest {
    @Test fun twoSuccessesSeparatedByOtherAnswersClearWithoutReplacingBaseSlots() {
        val loop = ReviewLoop((1L..100L).toList())
        loop.answer(false)
        for (id in 2L..11L) {
            assertEquals(id, loop.current)
            loop.answer(true)
        }
        assertEquals(1L, loop.current)
        assertTrue(loop.repeating)
        assertEquals(11, loop.position)
        loop.answer(true)
        assertEquals(setOf(1L), loop.unresolved)
        for (id in 12L..31L) {
            assertEquals(id, loop.current)
            loop.answer(true)
        }
        assertEquals(1L, loop.current)
        loop.answer(true)
        assertTrue(loop.unresolved.isEmpty())
        assertEquals(32L, loop.current)
        loop.undo()
        assertEquals(1L, loop.current)
        assertEquals(setOf(1L), loop.unresolved)
        loop.answer(true)
        assertTrue(loop.unresolved.isEmpty())
        for (id in 32L..100L) {
            assertEquals(id, loop.current)
            assertEquals(id.toInt(), loop.position)
            loop.answer(true)
        }
        assertNull(loop.current)
    }

    @Test fun lapseRestartsShortGapAndCapLeavesPartialStreakForNextSession() {
        val loop = ReviewLoop((1L..100L).toList())
        loop.answer(false)
        repeat(10) { loop.answer(true) }
        loop.answer(true)
        repeat(20) { loop.answer(true) }
        assertEquals(1L, loop.current)
        loop.answer(false)
        repeat(10) { loop.answer(true) }
        assertEquals(1L, loop.current)
        loop.answer(true)
        while (loop.current != null) {
            assertFalse(loop.repeating)
            loop.answer(true)
        }
        assertEquals(setOf(1L), loop.unresolved)
        val next = ReviewLoop(listOf(1L), mapOf(1L to 1, 2L to 0))
        next.answer(true)
        assertTrue(next.unresolved.isEmpty())
        assertNull(next.current)
    }

    @Test fun finalWordIncludingSingleWordGetsTwoMoreChancesBeforeFinishing() {
        for (count in listOf(1, 10, 100)) {
            val loop = ReviewLoop((1L..count.toLong()).toList())
            repeat(count - 1) { loop.answer(true) }
            loop.answer(false)
            repeat(2) {
                assertTrue(loop.needsBreak)
                assertEquals(count.toLong(), loop.current)
                assertEquals(count, loop.position)
                assertTrue(loop.repeating)
                assertFalse(loop.unresolved.isEmpty())
                loop.answer(true)
            }
            assertNull(loop.current)
            assertTrue(loop.unresolved.isEmpty())
        }
    }

    @Test fun shortTailRotatesAndOffersAnotherBoundedBlockOnlyWhenRequested() {
        val loop = ReviewLoop(listOf(1L, 2L))
        repeat(2) { loop.answer(false) }
        for ((index, id) in listOf(1L,2L,1L,2L,2L).withIndex()) {
            assertEquals(id, loop.current)
            assertEquals(index == 4, loop.needsBreak)
            loop.answer(id == 1L)
        }
        assertNull(loop.current)
        assertEquals(setOf(2L), loop.unresolved)
        loop.continueUnresolved()
        assertFalse(loop.canUndo)
        assertTrue(loop.needsBreak)
        loop.answer(true)
        loop.undo()
        assertEquals(2L, loop.current)
        repeat(2) { loop.answer(true) }
        assertNull(loop.current)
        assertTrue(loop.unresolved.isEmpty())
    }

    @Test fun collisionUsesFifoAndUndoRemovesPendingRetry() {
        val loop = ReviewLoop((1L..50L).toList(), mapOf(1L to 0))
        loop.answer(true) // +20
        repeat(9) { loop.answer(true) }
        loop.answer(false) // +10, same target as word 1
        repeat(10) { loop.answer(true) }
        assertEquals(1L, loop.current)
        loop.answer(true)
        assertEquals(11L, loop.current)
        loop.undo()
        assertEquals(1L, loop.current)
        loop.answer(true)
        loop.answer(false)
        loop.undo()
        assertEquals(11L, loop.current)
        loop.answer(true)
        repeat(20) {
            assertFalse(loop.repeating)
            loop.answer(true)
        }
        assertEquals(11L, loop.current)
        loop.answer(true)
        assertTrue(loop.unresolved.isEmpty())
    }

    @Test fun heavyMissLoadIsBoundedAndEveryOriginalAppearsExactlyOnce() {
        val base = (1L..1000L).toList()
        val loop = ReviewLoop(base)
        val seen = mutableListOf<Long>()
        val last = mutableMapOf<Long, Int>()
        var n = 0
        while (loop.current != null) {
            val id = requireNotNull(loop.current)
            if (!loop.repeating) seen.add(id)
            last.put(id, n)?.let { if (seen.size < 1000) assertTrue(n - it >= 11) }
            loop.answer(false)
            assertTrue(++n <= 4000)
        }
        assertEquals(base, seen)
        assertEquals(base.toSet(), loop.unresolved)
        assertEquals(4000, n)
    }
}
