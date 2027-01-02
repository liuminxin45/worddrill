package com.worddrill.app.data.db

import android.content.Context
import com.worddrill.app.daily.StudyDay
import com.worddrill.app.daily.StudyReport
import androidx.test.core.app.ApplicationProvider
import com.worddrill.app.data.repo.BackupRepository
import com.worddrill.app.data.repo.ReviewRepository
import com.worddrill.app.data.repo.StatsRepository
import com.worddrill.app.data.repo.WordBookRepository
import com.worddrill.app.di.AppDispatchers
import com.worddrill.app.domain.model.PracticeMode
import com.worddrill.app.domain.parser.VocabEntry
import com.worddrill.app.domain.scheduler.RecallPlan
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MemoryLedgerTest {
    @Test fun realAttemptSnapshotsAreExportedAndUndoRemovesThem() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WordDb(context).use { db ->
            val dispatchers = AppDispatchers()
            val books = WordBookRepository(context, db, dispatchers)
            val repo = ReviewRepository(db, dispatchers)
            val id = books.importEntries(null, "练习用书", listOf(
                VocabEntry("encouragement", "n.", "鼓励"),
            )).bookId
            val card = books.words(id, limit = 1).first()
            val snap = requireNotNull(repo.recordAnswer(card.id, PracticeMode.EN_ZH, false, 10000L, response = "超时"))
            val date = StudyDay()
            val day = date.date(repo.progressFor(longArrayOf(card.id)).getValue(card.id).lastAt)
            fun report() = StudyReport.build(db.readableDatabase, day, date)
            db.readableDatabase.rawQuery("SELECT book_snapshot,word_snapshot,response,elapsed_ms,lapse_count,rounds_after,round_completed FROM practice_event WHERE word_id=?", arrayOf(card.id.toString())).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("练习用书", c.getString(0))
                assertEquals("encouragement", c.getString(1))
                assertEquals("超时", c.getString(2))
                assertEquals(10000L, c.getLong(3))
                assertEquals(1,c.getInt(4))
                assertEquals(1,c.getInt(5))
                assertEquals(1,c.getInt(6))
            }
            assertEquals(1,report().getInt("attempts"))
            assertEquals(1,report().getInt("rounds"))
            repo.restoreSnapshot(snap)
            assertEquals(0,report().getInt("attempts"))
            assertEquals(0,report().getInt("rounds"))
        }
    }

    @Test fun automaticRepeatsSurviveUndoButNeverAdvanceTheNextRound() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WordDb(context).use { db ->
            val dispatchers = AppDispatchers()
            val books = WordBookRepository(context, db, dispatchers)
            val repo = ReviewRepository(db, dispatchers)
            val book = books.importEntries(null, "跨轮回练", listOf(
                VocabEntry("hello", "n.", "招呼"), VocabEntry("world", "n.", "世界"),
            )).bookId
            val (a, b) = books.words(book, limit = 2)
            repo.recordAnswer(a.id, PracticeMode.FLASHCARD, false)
            repo.recordAnswer(b.id, PracticeMode.EN_ZH, true)
            assertEquals(mapOf(a.id to 0), repo.activeStreaks(book))
            repo.recordAnswer(a.id, PracticeMode.FLASHCARD, true, automaticRepeat = true)
            assertEquals(mapOf(a.id to 1), repo.activeStreaks(book))
            // Even a group left paused past the next due date cannot skip a stage.
            db.writableDatabase.execSQL("UPDATE review SET due_at=1 WHERE word_id=?", arrayOf(a.id))
            val undo = requireNotNull(repo.recordAnswer(a.id, PracticeMode.EN_ZH, true, automaticRepeat = true))
            assertEquals(1L, repo.progressFor(longArrayOf(a.id)).getValue(a.id).dueAt)
            assertTrue(repo.activeStreaks(book).isEmpty())
            assertEquals(0, repo.memorySummary(book).covered)
            assertEquals(1, repo.memorySummary(book).completed)
            assertEquals(4, StatsRepository(db, dispatchers).studySummary(1, 100).totalAnswered)
            assertEquals(1, repo.progressFor(longArrayOf(a.id)).getValue(a.id).level)
            repo.restoreSnapshot(undo)
            assertEquals(mapOf(a.id to 1), repo.activeStreaks(book))
            assertEquals(3, StatsRepository(db, dispatchers).studySummary(1, 100).totalAnswered)
        }
    }

    @Test fun roundsSpanModesUndoResetAndRestoreWithoutCountingDuplicates() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WordDb(context).use { db ->
            val dispatchers = AppDispatchers()
            val books = WordBookRepository(context, db, dispatchers)
            val repo = ReviewRepository(db, dispatchers)
            val stats = StatsRepository(db, dispatchers)
            val backups = BackupRepository(context, db, books, repo, dispatchers)
            val base = books.books().first()
            val first = books.words(base.id, limit = 1).first()
            val id = books.importEntries(null, "2 行测试", listOf(
                VocabEntry(first.text, "n.", "第一项"), VocabEntry("xyz", "n.", "第二项"),
            )).bookId
            val (a, b) = books.words(id, limit = 2)
            repo.recordAnswer(a.id, PracticeMode.FLASHCARD, true)
            repo.recordAnswer(a.id, PracticeMode.EN_ZH, true)
            assertEquals(1, repo.progressFor(longArrayOf(a.id)).getValue(a.id).level)
            assertEquals(0, repo.memorySummary(id).completed)
            assertEquals(1, repo.memorySummary(id).covered)
            assertEquals(listOf(b.id), repo.studyOrder(id, 1))
            val snap = requireNotNull(repo.recordAnswer(b.id, PracticeMode.EN_ZH, false, 10_000L))
            assertEquals(1, repo.memorySummary(id).completed)
            assertEquals(0, repo.memorySummary(id).covered)
            assertEquals(1, repo.memorySummary(id).current)
            val progress = repo.progressFor(longArrayOf(b.id)).getValue(b.id)
            assertEquals(600_000L, progress.dueAt - progress.lastAt)
            assertEquals(listOf(b.id), repo.studyOrder(id, -1, progress.dueAt))
            repo.restoreSnapshot(snap)
            assertEquals(0, repo.memorySummary(id).completed)
            assertEquals(1, repo.memorySummary(id).covered)
            assertEquals(2, stats.studySummary(1, 100).totalAnswered)
            repo.recordAnswer(b.id, PracticeMode.FLASHCARD, false)
            repo.recordAnswer(b.id, PracticeMode.FLASHCARD, false)
            assertEquals(1, repo.memorySummary(id).completed)
            assertEquals(1, repo.memorySummary(id).covered)
            val second = repo.progressFor(longArrayOf(b.id)).getValue(b.id)
            assertEquals(300_000L, second.dueAt - second.lastAt)
            val json = backups.exportBackupJson()
            backups.replaceFromBackupJson(json)
            val restored = books.books().first { it.name == "2 行测试" }.id
            assertEquals(1, repo.memorySummary(restored).completed)
            assertEquals(1, repo.memorySummary(restored).covered)
            assertEquals(0, repo.memorySummary(base.id).current)
            assertEquals(1, repo.memorySummary(restored).current)
            assertEquals(4, stats.studySummary(1, 100).totalAnswered)
            repo.recordAnswer(first.id, PracticeMode.EN_ZH, true)
            repo.resetRounds(restored)
            assertEquals(0, repo.memorySummary(restored).completed)
            assertEquals(0, repo.memorySummary(restored).covered)
            assertEquals(1, repo.memorySummary(base.id).covered)
            assertEquals(1, repo.memorySummary(restored).current)
            assertEquals(5, stats.studySummary(1, 100).totalAnswered)
            assertEquals(1, repo.studyOrder(restored, -1, second.lastAt + RecallPlan.HOUR).size)
        }
    }
    @Test fun wrongOnlyTracksUnresolvedMistakesAcrossModesAndNotJustDueWords() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WordDb(context).use { db ->
            val dispatchers = AppDispatchers()
            val books = WordBookRepository(context, db, dispatchers)
            val repo = ReviewRepository(db, dispatchers)
            val main = books.books().first()
            val words = books.words(main.id, limit = 4)
            val (a,b,c) = words
            val otherBook = books.books().last()
            val d = books.words(otherBook.id, limit = 1).first()
            repo.recordAnswer(a.id, PracticeMode.FLASHCARD, false)
            repo.recordAnswer(a.id, PracticeMode.EN_ZH, false)
            repo.recordAnswer(b.id, PracticeMode.EN_ZH, true)
            repo.recordAnswer(c.id, PracticeMode.EN_ZH, false)
            repo.recordAnswer(d.id, PracticeMode.FLASHCARD, false)
            val now = System.currentTimeMillis()
            assertEquals(2, repo.mistakeCount(main.id))
            assertEquals(listOf(a.id,c.id), repo.studyOrder(main.id, RecallPlan.WRONG_ONLY, now))
            assertTrue(repo.studyOrder(main.id, RecallPlan.DUE_ONLY, now).isEmpty())
            assertTrue(b.id in repo.studyOrder(main.id, RecallPlan.DUE_ONLY, now + 2*RecallPlan.DAY))
            assertFalse(b.id in repo.studyOrder(main.id, RecallPlan.WRONG_ONLY, now + 2*RecallPlan.DAY))
            repo.recordAnswer(a.id, PracticeMode.EN_ZH, true)
            assertEquals(2, repo.mistakeCount(main.id))
            val snap = requireNotNull(repo.recordAnswer(a.id, PracticeMode.FLASHCARD, true))
            assertEquals(listOf(c.id), repo.studyOrder(main.id, RecallPlan.WRONG_ONLY))
            repo.restoreSnapshot(snap)
            assertEquals(listOf(a.id,c.id), repo.studyOrder(main.id, RecallPlan.WRONG_ONLY))
            repo.recordAnswer(a.id, PracticeMode.FLASHCARD, false)
            repo.recordAnswer(a.id, PracticeMode.EN_ZH, true)
            assertEquals(2, repo.mistakeCount(main.id))
            repo.recordAnswer(a.id, PracticeMode.FLASHCARD, true)
            assertEquals(listOf(c.id), repo.studyOrder(main.id, RecallPlan.WRONG_ONLY))
            assertEquals(listOf(d.id), repo.studyOrder(otherBook.id, RecallPlan.WRONG_ONLY))
        }
    }
}
