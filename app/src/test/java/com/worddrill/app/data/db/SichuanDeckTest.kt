package com.worddrill.app.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.worddrill.app.data.repo.WordBookRepository
import com.worddrill.app.di.AppDispatchers
import com.worddrill.app.domain.quiz.Confuse
import com.worddrill.app.domain.quiz.QuickDeck
import com.worddrill.app.util.VoiceIndex
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SichuanDeckTest {
    @Test fun everySichuanCardHasARecordingAndFourValidOptions() = runTest {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val audio = app.assets.open("recordings.tsv").bufferedReader().useLines { VoiceIndex(it) }
        WordDb(app).use { db ->
            val books = WordBookRepository(app, db, AppDispatchers())
            val available = books.books()
            val first = available.first()
            assertEquals(WordDb.SICHUAN_NAME, first.name)
            assertFalse(available.any { it.name == WordDb.EXTRA_NAME || it.name == WordDb.BASIC_NAME })
            val expected = mapOf(WordDb.SICHUAN_NAME to 3920, WordDb.ADVANCED_NAME to 4500)
            var base = emptyMap<String, String>()
            for ((title, count) in expected) {
                val words = books.wordsOfBooks(setOf(available.single { it.name == title }.id), limit = Int.MAX_VALUE)
                assertEquals(count, words.map { it.text }.toSet().size)
                val meanings = words.associate { it.text to it.meaning }
                assertTrue(meanings.keys.containsAll(listOf("encouragement","theirs","prices rose","in March","Monday")))
                if (base.isEmpty()) base = meanings else assertTrue(meanings.entries.containsAll(base.entries))
                val quiz = QuickDeck(words, Confuse.Pool(words))
                val random = Random(20270101)
                assertTrue(quiz.usable)
                for (word in words) {
                    assertTrue(word.text, word.meaning.isNotBlank())
                    assertNotNull(word.text, audio[word.text])
                    val item = quiz.question(word, random)
                    assertEquals(word.text, 4, item.options.distinct().size)
                    assertEquals(word.text, word.meaningWithPos, item.options[item.correctOption])
                }
            }
            assertNotEquals(audio["AD"], audio["ad"])
            assertNotEquals(audio["IT"], audio["it"])
        }
    }
}
