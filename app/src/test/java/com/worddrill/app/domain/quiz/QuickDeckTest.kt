package com.worddrill.app.domain.quiz

import com.worddrill.app.domain.model.PracticeMode
import com.worddrill.app.domain.model.Word
import com.worddrill.app.domain.parser.VocabMarkdownParser
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class QuickDeckTest {
    private val words = listOf(
        Word(1, 7, 1, "book", "n.", "书本", false),
        Word(2, 7, 2, "blue", "adj.", "蓝色", false),
        Word(3, 7, 3, "apple", "n.", "苹果", false),
        Word(4, 7, 4, "walk", "v.", "行走", false),
    )

    @Test fun windowsTextPreservesTheFirstHeadwordAndItsChosenMeaning() {
        val rows = "\uFEFFaccount for | phr. | 占（比例）\r\n" +
            "Account for | phr. | 解释\r\nmeasure | n. | 措施\r\n"
        val entries = VocabMarkdownParser.parse(rows)
        assertEquals(listOf("account for", "measure"), entries.map { it.word })
        assertEquals("占（比例）", entries.first().meaning)
    }

    @Test fun smallDeckKeepsItsOwnMeaningsAndAnswerIndices() {
        val pool = Confuse.Pool(words + Word(5, 8, 1, "door", "n.", "大门", false))
        val deck = QuickDeck(words, pool)
        assertTrue(deck.usable)
        val random = Random(123)
        repeat(1001) { n ->
            val target = words[n % words.size]
            val item = deck.question(target, random)
            assertEquals(target.meaningWithPos, item.options[item.correctOption])
            assertEquals(4, item.options.distinct().size)
            assertTrue(item.optionWords.all { it.bookId == 7L })
        }
    }

    @Test fun largeImportedDeckHasNoTwoHundredWordCutoff() {
        fun gloss(n: Int) = (0x6000 + n).toChar().toString()
        val rows = (1..1200).joinToString("\n") { "sample$it | n. | ${gloss(it)}" }
        val imported = VocabMarkdownParser.parse(rows).mapIndexed { i, row ->
            Word(i + 1L, 9L, i + 1, row.word, row.pos, row.meaning, false)
        }
        val random = Random(2027)
        val selected = QuizEngine.selectWords(imported, 1200, PracticeMode.EN_ZH, random)
        assertEquals(1200, selected.distinctBy { it.id }.size)
        val deck = QuickDeck(imported, Confuse.Pool(imported))
        for (word in selected) {
            val item = deck.question(word, random)
            assertEquals("n. ${gloss(word.id.toInt())}", item.options[item.correctOption])
            assertEquals(4, item.options.distinct().size)
        }
    }

    @Test fun identicalChineseMeaningsAreNotDistinctChoices() {
        val duplicate = words.take(3) + words.last().copy(meaning = "苹果")
        assertFalse(QuickDeck(duplicate, Confuse.Pool(duplicate)).usable)
    }
}
