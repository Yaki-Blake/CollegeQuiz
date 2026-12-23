package com.shuanitou.quiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class OptionShuffleTest {

    private val options = listOf("甲", "乙", "丙", "丁")

    @Test
    fun singleKeepsTheSameCorrectOptionAfterShuffle() {
        val q = Question(1, QType.SINGLE, "题干", options, "B", "正确答案是 B（乙）。", emptyList())
        val shuffled = OptionShuffle.shuffle(q, Random(7))
        val newAnswer = Grading.answerLetters(shuffled)

        assertNotEquals(q.options, shuffled.options)
        assertEquals(q.options.toSet(), shuffled.options.toSet())
        assertEquals(1, newAnswer.length)
        assertEquals("乙", shuffled.options[newAnswer[0] - 'A'])
        assertTrue(Grading.judge(shuffled, newAnswer))
        assertTrue(shuffled.analysis.contains("正确答案是 $newAnswer（乙）"))
    }

    @Test
    fun multipleKeepsTheSameCorrectSetAfterShuffle() {
        val q = Question(2, QType.MULTIPLE, "题干", options, "ABD", "正确选项为 ABD。", emptyList())
        val shuffled = OptionShuffle.shuffle(q, Random(7))
        val newAnswer = Grading.answerLetters(shuffled)
        val correctTexts = newAnswer.map { shuffled.options[it - 'A'] }.toSet()

        assertEquals(setOf("甲", "乙", "丁"), correctTexts)
        assertTrue(Grading.judge(shuffled, newAnswer))
        assertTrue(shuffled.analysis.contains("正确选项为 $newAnswer。"))
    }

    @Test
    fun analysisLettersFollowTheShuffledOrder() {
        val q = Question(
            3, QType.SINGLE, "题干", options, "C",
            "A项错误，B项错误，正确答案是 C（丙）。", emptyList()
        )
        val shuffled = OptionShuffle.shuffle(q, Random(7))
        val newAnswer = Grading.answerLetters(shuffled)
        val newA = 'A' + shuffled.options.indexOf("甲")
        val newB = 'A' + shuffled.options.indexOf("乙")

        assertTrue(shuffled.analysis.contains("${newA}项错误"))
        assertTrue(shuffled.analysis.contains("${newB}项错误"))
        assertTrue(shuffled.analysis.contains("正确答案是 $newAnswer（丙）"))
    }

    @Test
    fun twoOptionQuestionAlwaysSwaps() {
        val q = Question(4, QType.SINGLE, "题干", listOf("甲", "乙"), "A", "正确答案是 A。", emptyList())
        val shuffled = OptionShuffle.shuffle(q, Random(7))

        assertEquals(listOf("乙", "甲"), shuffled.options)
        assertEquals("B", Grading.answerLetters(shuffled))
    }

    @Test
    fun judgeIsNeverShuffled() {
        val q = Question(5, QType.JUDGE, "题干", listOf("对", "错"), "对", "判断题解析", emptyList())
        assertSame(q, OptionShuffle.shuffle(q, Random(7)))
    }

    @Test
    fun embeddedOptionLabelIsCleaned() {
        val q = Question(
            142, QType.MULTIPLE, "题干",
            listOf("光辐射", "冲击波", "早期核辐射", "核电磁脉冲", "E. 放射性沾染"),
            "ABCDE", "核武器杀伤方式包括E. 放射性沾染。正确选项为 ABCDE。", emptyList()
        )
        val shuffled = OptionShuffle.shuffle(q, Random(7))

        assertTrue(shuffled.options.contains("放射性沾染"))
        assertFalse(shuffled.options.any { it.startsWith("E. ") })
        assertEquals("ABCDE", Grading.answerLetters(shuffled))
    }
}
