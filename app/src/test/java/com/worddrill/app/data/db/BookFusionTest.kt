package com.worddrill.app.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.worddrill.app.data.repo.MemoryBackup
import com.worddrill.app.data.repo.MemoryLedger
import com.worddrill.app.domain.scheduler.RecallPlan
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BookFusionTest {
    @Test fun mergePreservesReviewIdentityWithoutAddingSeparateBookRounds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WordDb(context).use { helper ->
            val db = helper.writableDatabase
            fun number(sql: String) = db.rawQuery(sql, null).use { c -> check(c.moveToFirst()); c.getLong(0) }
            val main = number("SELECT _id FROM books WHERE name='四川专升本 · 大学英语'")
            val word = number("SELECT _id FROM words WHERE word='encouragement' AND book_id=$main")
            // Recreate previous 3640/200/80 boundaries without touching another book.
            db.execSQL("DELETE FROM books WHERE name=?", arrayOf(WordDb.ADVANCED_NAME))
            for ((name,lo,hi) in listOf(Triple(WordDb.EXTRA_NAME,3640,3840),Triple(WordDb.BASIC_NAME,3840,3920))) {
                db.execSQL("INSERT INTO books(name,builtin,created_at) VALUES(?,1,0)",arrayOf(name))
                val id = number("SELECT last_insert_rowid()")
                db.execSQL("UPDATE words SET book_id=$id,ord=ord-$lo WHERE book_id=$main AND ord>$lo AND ord<=$hi")
            }
            db.execSQL("UPDATE words SET seen_round=1 WHERE _id=$word")
            db.execSQL("INSERT INTO mistakes(word_id,mode,wrong,last_at,streak) VALUES($word,'EN_ZH',3,1,0)")
            helper.onUpgrade(db,15,16)
            assertEquals(3920L, number("SELECT COUNT(*) FROM words WHERE book_id=$main"))
            assertEquals(4500L, number("SELECT COUNT(*) FROM words WHERE book_id=(SELECT _id FROM books WHERE name='专升本进阶 · 4,500')"))
            assertEquals(listOf(word), MemoryLedger.order(db,main,RecallPlan.WRONG_ONLY,10L))
            assertEquals(1, MemoryLedger.summary(db,main,10L).covered)
            val old = JSONArray()
            fun add(name: String, id: Long, seen: String, cycles: Int) {
                old.put(JSONObject().put("name", name).put("id", id).put("builtin",true)
                    .put("seen",JSONArray().put(seen)).put("completed", cycles).put("at",100L))
            }
            add(WordDb.EXTRA_NAME,42,"encouragement",3)
            add(WordDb.SICHUAN_NAME,41,"able",1)
            add(WordDb.BASIC_NAME,43,"Monday",1)
            val map = mutableMapOf<Long,Long>()
            MemoryBackup.restoreRounds(db,JSONObject().put("rounds",old),map)
            assertEquals(setOf(main),map.values.toSet())
            assertEquals(3,map.size)
            val stats = MemoryLedger.summary(db,main,200L)
            assertEquals(1,stats.completed)
            assertEquals(3,stats.covered)
        }
    }
}
