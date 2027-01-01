package com.worddrill.app.domain.quiz

import com.worddrill.app.domain.model.Word
import kotlin.random.Random

/** Fast English → Chinese drills use the selected book only, including its distractors. */
internal class QuickDeck(words: List<Word>, private val pool: Confuse.Pool) {
    private val choices = words.filter { it.text.isNotBlank() && it.meaning.isNotBlank() }
        .distinctBy { it.meaning.trim() }

    val usable = choices.size >= QuizEngine.OPTION_COUNT

    fun question(word: Word, random: Random = Random.Default): QuizItem {
        val picks = mutableListOf(word)
        val target = pool.entryOf(word)
        fun add(candidate: Word) {
            if (picks.any { it.text.equals(candidate.text, ignoreCase = true) ||
                    it.meaning.trim() == candidate.meaning.trim() }) return
            val other = pool.entryOf(candidate)
            if (target != null && other != null && Confuse.isAmbiguous(target, other)) return
            picks.add(candidate)
        }
        // Avoid scoring and sorting the entire dictionary for every single question.
        if (choices.isNotEmpty()) {
            for (attempt in 1..12) {
                if (picks.size == QuizEngine.OPTION_COUNT) break
                add(choices.random(random))
            }
            // Tiny or synonym-heavy lists may have fewer safe answers. Do not borrow
            // vocabulary from another exam to pad out those options.
            for (candidate in choices) {
                if (picks.size == QuizEngine.OPTION_COUNT) break
                add(candidate)
            }
        }
        picks.shuffle(random)
        return QuizItem(
            word = word,
            prompt = word.text,
            answer = word.meaningWithPos,
            options = picks.map { it.meaningWithPos },
            correctOption = picks.indexOf(word),
            optionWords = picks,
        )
    }
}
