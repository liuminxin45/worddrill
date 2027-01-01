package com.worddrill.app.data.repo

import android.database.sqlite.SQLiteDatabase
import com.worddrill.app.data.db.WordDb
import com.worddrill.app.domain.scheduler.RecallPlan
import org.json.JSONArray
import org.json.JSONObject

/** Scope by dictionary and case: the same spelling in two books, or AD vs ad, is not one card.
 * Use export-local book ids only as references; the actual id can change after installation. */
internal object MemoryBackup {
    fun export(db: SQLiteDatabase, root: JSONObject) {
        val rounds = JSONArray()
        db.rawQuery("SELECT _id,name,builtin,rounds,round_at FROM books ORDER BY _id", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val seen = JSONArray()
                db.rawQuery("SELECT word FROM words WHERE book_id=? AND seen_round>?",
                    arrayOf(id.toString(), c.getInt(3).toString())).use { w ->
                    while (w.moveToNext()) seen.put(w.getString(0))
                }
                rounds.put(JSONObject().apply {
                    put("id", id)
                    put("name", c.getString(1))
                    put("builtin", c.getInt(2) == 1)
                    put("completed", c.getInt(3))
                    put("at", c.getLong(4))
                    put("seen", seen)
                })
            }
        }
        root.put("rounds", rounds)
        val history = JSONArray()
        db.rawQuery("""
            SELECT w.book_id,w.word,s.start_ms,s.due_ms,s.end_ms
            FROM recall_segment s JOIN words w ON w._id=s.word_id WHERE s.end_ms>? ORDER BY s.end_ms
        """.trimIndent(), arrayOf((System.currentTimeMillis() - 32 * RecallPlan.DAY).toString())).use { c ->
            while (c.moveToNext()) {
                history.put(JSONArray().put(c.getLong(0)).put(c.getString(1)).put(c.getLong(2))
                    .put(c.getLong(3)).put(c.getLong(4)))
            }
        }
        root.put("recall", history)
    }

    /** Older backups do not identify books. Do not invent completed rounds for ambiguous records. */
    fun restoreRounds(db: SQLiteDatabase, root: JSONObject, local: MutableMap<Long, Long>) {
        val rounds = root.optJSONArray("rounds") ?: return
        val legacyNames = setOf(WordDb.EXTRA_NAME, WordDb.BASIC_NAME)
        val allRows = (0 until rounds.length()).map { rounds.getJSONObject(it) }
        val extra = allRows.filter { it.optBoolean("builtin") && it.optString("name") in legacyNames }
        for (row in allRows - extra.toSet()) {
            val sourceId = row.getLong("id")
            if (row.optBoolean("builtin")) {
                db.rawQuery("SELECT _id FROM books WHERE builtin=1 AND name=?", arrayOf(row.getString("name"))).use { c ->
                    if (c.moveToFirst()) local[sourceId] = c.getLong(0)
                }
            }
            val id = local[sourceId] ?: continue
            val merged = if (row.optBoolean("builtin") && row.getString("name") == WordDb.SICHUAN_NAME) extra else emptyList()
            // Supplemental books no longer have a separate round counter. Only merge coverage.
            for (old in merged) local[old.getLong("id")] = id
            val at = maxOf(row.getLong("at"), merged.maxOfOrNull { it.getLong("at") } ?: 0L)
            val previous = db.rawQuery("SELECT round_at FROM books WHERE _id=?", arrayOf(id.toString()))
                .use { c -> c.moveToFirst(); c.getLong(0) }
            if (previous > 0 && previous >= at) continue
            val completed = row.getInt("completed").coerceIn(0, Int.MAX_VALUE - 1)
            db.execSQL("UPDATE books SET rounds=?,round_at=? WHERE _id=?", arrayOf<Any>(completed, at, id))
            db.execSQL("UPDATE words SET seen_round=0 WHERE book_id=?", arrayOf(id))
            val seen = row.getJSONArray("seen")
            for (old in merged) {
                val words = old.getJSONArray("seen")
                for (j in 0 until words.length()) seen.put(words.getString(j))
            }
            db.compileStatement("UPDATE words SET seen_round=? WHERE book_id=? AND word=?").use { stmt ->
                stmt.bindLong(1, completed + 1L)
                stmt.bindLong(2, id)
                for (j in 0 until seen.length()) {
                    stmt.bindString(3, seen.getString(j))
                    stmt.executeUpdateDelete()
                }
            }
        }
    }

    fun restoreHistory(db: SQLiteDatabase, root: JSONObject, local: Map<Long, Long>, restored: Map<Long, Long>) {
        val history = root.optJSONArray("recall") ?: return
        val previous = mutableMapOf<Long, Long>()
        val oldest = System.currentTimeMillis() - 32 * RecallPlan.DAY
        for (i in 0 until history.length()) {
            val row = history.getJSONArray(i)
            val book = local[row.getLong(0)] ?: continue
            val start = row.getLong(2)
            val due = row.getLong(3)
            val end = row.getLong(4)
            if (end <= oldest || start >= end || due <= start) continue
            val id = find(db, book, row.getString(1)) ?: continue
            val latest = restored[id] ?: continue
            if (end > latest || start < (previous[id] ?: 0L)) continue
            db.execSQL("INSERT OR IGNORE INTO recall_segment(word_id,start_ms,due_ms,end_ms) VALUES(?,?,?,?)",
                arrayOf(id, start, due, end))
            previous[id] = end
        }
    }

    fun find(db: SQLiteDatabase, book: Long, word: String): Long? =
        db.rawQuery("SELECT _id FROM words WHERE book_id=? AND word=? LIMIT 1", arrayOf(book.toString(), word))
            .use { c -> if (c.moveToFirst()) c.getLong(0) else null }
}
