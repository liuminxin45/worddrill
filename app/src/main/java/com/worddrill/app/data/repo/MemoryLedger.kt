package com.worddrill.app.data.repo

import android.database.sqlite.SQLiteDatabase
import com.worddrill.app.domain.scheduler.MemorySummary
import com.worddrill.app.domain.scheduler.RecallPlan
import java.util.Calendar

/** All mutations here participate in the caller's answer/undo transaction. */
internal object MemoryLedger {
    fun order(db: SQLiteDatabase, bookId: Long, count: Int, now: Long): List<Long> {
        val cards = db.rawQuery("""
            SELECT w._id, w.seen_round > b.rounds, r.due_at, COALESCE(r.lapses,0),
                   CASE WHEN m.streak < 2 THEN m.wrong ELSE 0 END, COALESCE(m.last_at,0)
            FROM words w JOIN books b ON b._id=w.book_id LEFT JOIN review r ON r.word_id=w._id LEFT JOIN mistakes m ON m.word_id=w._id
            WHERE w.book_id=? AND w.blocked=0
        """.trimIndent(), arrayOf(bookId.toString())).use { c ->
            buildList {
                while (c.moveToNext()) add(RecallPlan.Card(
                    c.getLong(0), c.getInt(1) != 0,
                    if (c.isNull(2)) null else c.getLong(2), c.getInt(3), c.getInt(4), c.getLong(5),
                ))
            }
        }
        return RecallPlan.select(cards, count, now)
    }

    fun mark(db: SQLiteDatabase, id: Long, now: Long, automaticRepeat: Boolean = false): ReviewRepository.RoundSnapshot {
        val prior = db.rawQuery("""
            SELECT b._id, b.rounds, b.round_at, w.seen_round
            FROM words w JOIN books b ON b._id=w.book_id WHERE w._id=?
        """.trimIndent(), arrayOf(id.toString())).use { c ->
            check(c.moveToFirst())
            ReviewRepository.RoundSnapshot(c.getLong(0), c.getInt(1), c.getLong(2), c.getInt(3))
        }
        // A generation stamp avoids clearing the entire deck, and makes boundary undo O(1).
        // A scheduled repeat can land after the base pass completes a round.
        // Count its attempt, but never start or advance the next round with it.
        if (!automaticRepeat && prior.stamp <= prior.completed) {
            val current = prior.completed + 1
            db.execSQL("UPDATE words SET seen_round=? WHERE _id=?", arrayOf(current, id))
            db.execSQL("""
                UPDATE books SET round_at=?, rounds=rounds+CASE WHEN NOT EXISTS(
                    SELECT 1 FROM words WHERE book_id=? AND blocked=0 AND seen_round<?
                ) THEN 1 ELSE 0 END WHERE _id=?
            """.trimIndent(), arrayOf(now, prior.bookId, current, prior.bookId))
        }
        return prior
    }

    fun reset(db: SQLiteDatabase, bookId: Long) {
        db.beginTransaction()
        try {
            db.execSQL("UPDATE words SET seen_round=0 WHERE book_id=?", arrayOf(bookId))
            db.execSQL("UPDATE books SET rounds=0, round_at=? WHERE _id=?", arrayOf(System.currentTimeMillis(), bookId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun close(db: SQLiteDatabase, id: Long, previous: ReviewRepository.ReviewRowSnapshot?, now: Long): Long? {
        if (previous == null || previous.level <= 0 || previous.lastAt >= now) return null
        db.execSQL("DELETE FROM recall_segment WHERE end_ms<?", arrayOf(now - 32 * RecallPlan.DAY))
        db.execSQL("INSERT INTO recall_segment(word_id,start_ms,due_ms,end_ms) VALUES(?,?,?,?)",
            arrayOf(id, previous.lastAt, previous.dueAt, now))
        return db.rawQuery("SELECT last_insert_rowid()", null).use { c -> c.moveToFirst(); c.getLong(0) }
    }

    fun undo(db: SQLiteDatabase, snapshot: ReviewRepository.WordProgressSnapshot) {
        snapshot.round?.let { r ->
            db.execSQL("UPDATE words SET seen_round=? WHERE _id=?", arrayOf(r.stamp, snapshot.wordId))
            db.execSQL("UPDATE books SET rounds=?, round_at=? WHERE _id=?", arrayOf(r.completed, r.at, r.bookId))
        }
        snapshot.segmentId?.let { db.execSQL("DELETE FROM recall_segment WHERE _id=?", arrayOf(it)) }
    }

    fun summary(db: SQLiteDatabase, bookId: Long, now: Long): MemorySummary {
        val key = arrayOf(bookId.toString())
        val (cycles, covered) = db.rawQuery("""
            SELECT rounds, (SELECT COUNT(*) FROM words WHERE book_id=books._id AND blocked=0 AND seen_round>rounds)
            FROM books WHERE _id=?
        """.trimIndent(), key).use { c ->
            if (c.moveToFirst()) c.getInt(0) to c.getInt(1) else 0 to 0
        }
        val day = RecallPlan.Timeline(LongArray(25) { now - (24 - it) * RecallPlan.HOUR })
        val midnight = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dates = LongArray(30) { now }
        for (i in 28 downTo 0) {
            dates[i] = midnight.timeInMillis - 1
            midnight.add(Calendar.DATE, -1)
        }
        val month = RecallPlan.Timeline(dates)
        var nearest: Long? = null
        db.rawQuery("""
            SELECT r.last_at, r.due_at, r.level
            FROM review r JOIN words w ON w._id=r.word_id WHERE w.book_id=? AND w.blocked=0
        """.trimIndent(), key).use { c ->
            while (c.moveToNext()) {
                val last = c.getLong(0)
                val due = c.getLong(1)
                if (due > now && due < (nearest ?: Long.MAX_VALUE)) nearest = due
                if (c.getInt(2) > 0) {
                    day.add(last, due)
                    month.add(last, due)
                }
            }
        }
        db.rawQuery("""
            SELECT s.start_ms, s.due_ms, s.end_ms FROM recall_segment s
            JOIN words w ON w._id=s.word_id WHERE w.book_id=? AND w.blocked=0 AND s.end_ms>?
        """.trimIndent(), arrayOf(bookId.toString(), dates.first().toString())).use { c ->
            while (c.moveToNext()) {
                day.add(c.getLong(0), c.getLong(1), c.getLong(2))
                month.add(c.getLong(0), c.getLong(1), c.getLong(2))
            }
        }
        val values = month.values()
        return MemorySummary(cycles, covered, values.last(), day.values(), values, nearest)
    }
}
