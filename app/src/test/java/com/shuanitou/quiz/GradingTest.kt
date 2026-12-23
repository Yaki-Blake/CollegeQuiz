package com.shuanitou.quiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GradingTest {

    private fun q(
        type: QType,
        options: List<String> = emptyList(),
        answer: String = "",
        slots: List<String> = emptyList()
    ) = Question(1, type, "题干", options, answer, "", slots)

    private val single = q(QType.SINGLE, listOf("甲", "乙", "丙", "丁"), "C")
    private val multiple = q(QType.MULTIPLE, listOf("甲", "乙", "丙", "丁"), "ABD")
    private val judge = q(QType.JUDGE, listOf("对", "错"), "对")
    private val fill = q(QType.FILL, answer = "规模|性质", slots = listOf("规模", "性质"))
    private val essay = q(QType.ESSAY, answer = "既重视外部安全;又重视内部安全;既重视国土安全")
    private val noOptions = q(QType.MULTIPLE, answer = "ABD")

    @Test
    fun singleIsExactMatch() {
        assertTrue(Grading.judge(single, "C"))
        assertFalse(Grading.judge(single, "B"))
        assertFalse(Grading.judge(single, null))
    }

    @Test
    fun multipleIgnoresOrder() {
        assertTrue(Grading.judge(multiple, "ABD"))
        assertTrue(Grading.judge(multiple, "dab"))
        assertTrue(Grading.judge(multiple, "A,B,D"))
        assertFalse(Grading.judge(multiple, "AB"))
        assertFalse(Grading.judge(multiple, "ADBC"))
    }

    @Test
    fun judgeComparesText() {
        assertTrue(Grading.judge(judge, "对"))
        assertFalse(Grading.judge(judge, "错"))
    }

    @Test
    fun fillComparesEverySlot() {
        assertTrue(Grading.judge(fill, "规模|性质"))
        assertTrue(Grading.judge(fill, " 规模 | 性质。"))
        assertFalse(Grading.judge(fill, "规模"))
        assertFalse(Grading.judge(fill, "性质|规模"))
    }

    @Test
    fun essayUsesPointHits() {
        assertTrue(Grading.judge(essay, "要既重视外部安全，又重视内部安全，还要既重视国土安全。"))
        assertFalse(Grading.judge(essay, "随便写写"))
        assertEquals("要点命中 3 / 3（仅供参考）", Grading.essayHitText(essay, "既重视外部安全;又重视内部安全;既重视国土安全"))
    }

    @Test
    fun missingOptionsFallBackToLetters() {
        assertTrue(Grading.judge(noOptions, "bad"))
        assertFalse(Grading.judge(noOptions, "AB"))
    }

    @Test
    fun essayWithChineseEnumeration() {
        val q = q(QType.ESSAY, answer = "武装力量动员、国民经济动员、人民防空动员")
        assertEquals(3, Grading.essayPoints(q.answer).size)
        assertTrue(Grading.judge(q, "武装力量动员、国民经济动员、人民防空动员。"))
        assertFalse(Grading.judge(q, "只写了武装力量动员"))
    }

    @Test
    fun displayTextsAreReadable() {
        // 正确答案：字母连写，不换行；你的答案：只要字母，不带选项内容
        assertEquals("C", Grading.rightAnswerText(single))
        assertEquals("ABD", Grading.rightAnswerText(multiple))
        assertEquals("既重视外部安全；又重视内部安全；既重视国土安全", Grading.rightAnswerText(essay))
        assertEquals("C", Grading.yourAnswerText(single, "C"))
        assertEquals("未作答", Grading.yourAnswerText(single, null))
        assertEquals("题库暂无解析", Grading.analysisText(single))
    }
}