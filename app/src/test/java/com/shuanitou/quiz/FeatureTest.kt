package com.shuanitou.quiz

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 新功能：按题型定量组卷 + 刷掉题目 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FeatureTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        BrushedStore.clear(ctx)
        HistoryStore.clear(ctx)
        QuestionStatsStore.clear(ctx)
    }

    @After
    fun tearDown() {
        BrushedStore.clear(ctx)
        HistoryStore.clear(ctx)
        QuestionStatsStore.clear(ctx)
    }

    private fun vm() = QuizViewModel(ctx.applicationContext as android.app.Application)

    @Test
    fun quotaSessionHonorsPerTypeCounts() {
        val session = vm().startSession(
            Mode.PRACTICE,
            mapOf(QType.SINGLE to 3, QType.JUDGE to 5, QType.FILL to 0)
        )!!
        assertEquals(8, session.questions.size)
        assertEquals(3, session.questions.count { it.type == QType.SINGLE })
        assertEquals(5, session.questions.count { it.type == QType.JUDGE })
        assertTrue(session.questions.none { it.type == QType.FILL })
    }

    @Test
    fun brushedQuestionLeavesPoolAndPersists() {
        val first = vm()
        val session = first.startSession(Mode.PRACTICE, mapOf(QType.SINGLE to 2))!!
        val id = session.questions[0].id
        session.brush(0)
        first.markBrushed(id)
        assertEquals(1, session.activeCount())

        // 同一进程内新组卷不再抽到
        val next = first.startSession(Mode.PRACTICE, setOf(QType.SINGLE), 5)!!
        assertTrue(next.questions.none { it.id == id })

        // 换一个 ViewModel（相当于重启 App）标记仍在
        val second = vm()
        assertTrue(second.brushed.contains(id))
        assertTrue(second.bank.filter { it.type == QType.SINGLE }.any { it.id == id })
        assertTrue(second.availableFor(setOf(QType.SINGLE)) < second.totalCountOf(QType.SINGLE))
    }

    /** 斩了再点一次就撤回：本卷恢复计分，本地标记移除，新卷重新能抽到 */
    @Test
    fun brushingCanBeUndone() {
        val vm = vm()
        val session = vm.startSession(Mode.PRACTICE, mapOf(QType.SINGLE to 3))!!
        val id = session.questions[0].id
        session.brush(0)
        vm.markBrushed(id)
        assertTrue(session.isBrushed(0))
        assertEquals(2, session.activeCount())
        assertEquals(vm.totalCountOf(QType.SINGLE) - 1, vm.countOf(QType.SINGLE))

        // 再点一次「斩」：撤回
        session.unbrush(0)
        vm.unmarkBrushed(id)
        assertFalse(session.isBrushed(0))
        assertEquals(3, session.activeCount())
        assertEquals(0, session.brushedCount())
        assertEquals(vm.totalCountOf(QType.SINGLE), vm.countOf(QType.SINGLE))
        assertFalse(vm().brushed.contains(id))

        // 撤回后这题又能正常判分计分
        session.setChosen(0, Grading.answerLetters(session.questions[0]))
        assertTrue(session.judgeOne(0))
        assertEquals(1, session.correctCount())
    }

    /** 斩题保留已获积分：刷掉前已判分，分数照旧计入 */
    @Test
    fun brushingKeepsEarnedScore() {
        val bank = Bank.load(ctx).filter { it.type == QType.SINGLE }.take(4)
        val session = Session(Mode.EXAM, bank)
        bank.forEachIndexed { i, q -> session.setChosen(i, Grading.answerLetters(q)) }
        session.judgeAll()
        assertEquals(4, session.correctCount())
        assertEquals(100, session.scorePercent())

        session.brush(0)
        // 已判分的题被刷后仍计入成绩
        assertEquals(4, session.activeCount())
        assertEquals(4, session.correctCount())
        assertEquals(4, session.answeredCount())
        assertEquals(100, session.scorePercent())
        assertTrue(session.isAnswered(0))
    }

    /** 刷掉未判分的题不计入：分母、分子、已答数都不算它 */
    @Test
    fun brushingUnjudgedQuestionExcludesFromScore() {
        val bank = Bank.load(ctx).filter { it.type == QType.SINGLE }.take(4)
        val session = Session(Mode.EXAM, bank)
        bank.forEachIndexed { i, q -> session.setChosen(i, Grading.answerLetters(q)) }
        session.judgeAll()
        session.resetAnswers() // 清空全部作答
        session.setChosen(0, Grading.answerLetters(bank[0]))
        session.judgeOne(0)
        assertEquals(1, session.correctCount())
        assertEquals(25, session.scorePercent())

        session.brush(1) // 未作答未判分
        assertEquals(3, session.activeCount())
        assertEquals(1, session.correctCount())
        assertEquals(1, session.answeredCount())
        assertEquals(33, session.scorePercent())
        assertFalse(session.isAnswered(1))
    }

    /** 置顶、删除、重置：都要落盘，且置顶状态不能被答题进度同步覆盖 */
    @Test
    fun historyPinResetDeletePersist() {
        val vm = vm()
        val session = vm.startSession(Mode.PRACTICE, mapOf(QType.SINGLE to 2))!!
        val name = session.name
        val original = vm.history.first { it.name == name }
        assertFalse(original.pinned)

        vm.togglePin(name)
        assertTrue(vm.history.first { it.name == name }.pinned)

        session.setChosen(0, "A")
        session.judgeOne(0)
        vm.syncCurrentRecord()
        assertTrue("答题进度同步后置顶不能丢", vm.history.first { it.name == name }.pinned)
        assertEquals(1, vm.history.first { it.name == name }.answered)

        vm.resetRecord(name)
        val reset = vm.history.first { it.name == name }
        assertEquals(0, reset.answered)
        assertEquals(0, reset.correct)
        assertFalse(reset.submitted)
        assertTrue(reset.pinned)
        assertEquals(0, session.answeredCount())

        vm.deleteRecord(name)
        assertTrue(vm.history.none { it.name == name })
        assertTrue(vm.session == null)

        // 重启后的 ViewModel 也看不到删掉的记录
        assertTrue(vm().history.none { it.name == name })
    }

    /** 删除历史后，新卷名不能和已有记录撞车 */
    @Test
    fun deletedHistoryDoesNotCauseNameCollision() {
        val vm = vm()
        vm.startSession(Mode.EXAM, setOf(QType.SINGLE), 1) // 1-1
        vm.startSession(Mode.PRACTICE, setOf(QType.SINGLE), 1) // 2-1
        vm.startSession(Mode.PRACTICE, setOf(QType.SINGLE), 1) // 3-2
        vm.deleteRecord("2-1")
        val next = vm.startSession(Mode.PRACTICE, setOf(QType.SINGLE), 1)!!
        assertEquals("4-2", next.name)
        assertEquals(1, vm.history.count { it.name == next.name })
    }

    /** 组卷后题目按题型分区排列，答题卡的题号才连续 */
    @Test
    fun sessionQuestionsAreGroupedByType() {
        val session = vm().startSession(
            Mode.PRACTICE,
            mapOf(QType.SINGLE to 2, QType.JUDGE to 2, QType.FILL to 1)
        )!!
        val order = session.questions.map { it.type.ordinal }
        assertEquals(order.sorted(), order)
        assertEquals(listOf(0, 0, 2, 2, 3), order)
    }

    /** 刷题答错：记一次作答+一次错误；交卷重复判分不能重复累计 */
    @Test
    fun practiceWrongAnswerRecordsOneAttempt() {
        val vm = vm()
        val session = vm.startSession(Mode.PRACTICE, mapOf(QType.SINGLE to 1))!!
        val q = session.questions[0]
        session.setChosen(0, wrongLetter(q))
        session.judgeOne(0)

        val stat = vm.questionStats[q.id]!!
        assertEquals(1, stat.attempts)
        assertEquals(1, stat.wrongs)
        assertEquals(100, stat.errorRate)
        assertTrue(stat.lastWrongChosen.isNotBlank())

        session.judgeAll()
        assertEquals(1, vm.questionStats[q.id]!!.attempts)
        assertEquals(1, vm.questionStats[q.id]!!.wrongs)

        // 重启（新 ViewModel）后统计还在
        assertEquals(1, vm().questionStats[q.id]!!.attempts)
    }

    /** 交卷时没作答的题不算一次作答，不进错题本 */
    @Test
    fun examSubmitSkipsUnansweredQuestionsInStats() {
        val vm = vm()
        val session = vm.startSession(Mode.EXAM, mapOf(QType.SINGLE to 2))!!
        session.setChosen(0, Grading.answerLetters(session.questions[0]))
        session.judgeAll()

        val answered = vm.questionStats[session.questions[0].id]!!
        assertEquals(1, answered.attempts)
        assertEquals(0, answered.wrongs)
        assertFalse(vm.questionStats.containsKey(session.questions[1].id))
    }

    /** 错题按错误次数从多到少排 */
    @Test
    fun wrongBookSortsByWrongCount() {
        val singles = Bank.load(ctx).filter { it.type == QType.SINGLE }.take(2)
        QuestionStatsStore.record(ctx, singles[0].id, false, "A")
        QuestionStatsStore.record(ctx, singles[1].id, false, "A")
        QuestionStatsStore.record(ctx, singles[1].id, false, "B")

        val list = vm().wrongQuestions()
        assertEquals(2, list.size)
        assertEquals(singles[1].id, list[0].first.id)
        assertEquals(2, list[0].second.wrongs)
    }

    /** 斩题本：只列斩掉的题，按题型顺序排 */
    @Test
    fun brushedBookListsCutQuestionsInTypeOrder() {
        val bank = Bank.load(ctx)
        val judge = bank.first { it.type == QType.JUDGE }
        val single = bank.first { it.type == QType.SINGLE }
        val vm = vm()
        vm.markBrushed(judge.id)
        vm.markBrushed(single.id)

        val list = vm.brushedQuestions()
        assertEquals(listOf(single.id, judge.id), list.map { it.id })
        assertEquals(2, vm.brushedCount())
    }

    /** 斩题详情带着“已斩”标记打开 */
    @Test
    fun brushedDetailCarriesCutFlag() {
        val f = QuestionDetailFragment.forBrushed(42)
        assertEquals(42, f.arguments!!.getInt("question_id"))
        assertTrue(f.arguments!!.getBoolean("brushed"))
    }

    /** 统计落盘：错误率四舍五入，答对不覆盖上次错选 */
    @Test
    fun statsStoreKeepsErrorRateAndLastWrong() {
        val q = Bank.load(ctx).first()
        QuestionStatsStore.record(ctx, q.id, false, "A. 错误选项")
        QuestionStatsStore.record(ctx, q.id, false, "B. 错误选项")
        var stat = QuestionStatsStore.load(ctx)[q.id]!!
        assertEquals(2, stat.attempts)
        assertEquals(2, stat.wrongs)
        assertEquals(100, stat.errorRate)
        assertEquals("B. 错误选项", stat.lastWrongChosen)

        QuestionStatsStore.record(ctx, q.id, true, "")
        stat = QuestionStatsStore.load(ctx)[q.id]!!
        assertEquals(3, stat.attempts)
        assertEquals(2, stat.wrongs)
        assertEquals(67, stat.errorRate)
        assertEquals("B. 错误选项", stat.lastWrongChosen)
    }

    /** 答题卡按题型分区，点圈能拿到对应题号 */
    @Test
    fun answerCardGroupsSectionsAndReportsPickedIndex() {
        val singles = Bank.load(ctx).filter { it.type == QType.SINGLE }.take(2)
        val judges = Bank.load(ctx).filter { it.type == QType.JUDGE }.take(2)
        val session = Session(Mode.EXAM, singles + judges)
        val card = AnswerCardView(ctx)
        var picked = -1
        card.onPick = { picked = it }
        card.bind(session, 0)

        // 两个分区 = 两块「分区头 + 题号区」
        assertEquals(4, card.childCount)
        val third = findNumber(card, "3")!!
        third.performClick()
        assertEquals(2, picked)
    }

    private fun wrongLetter(q: Question): String {
        val right = Grading.answerLetters(q)
        return ('A'..('A' + q.options.size - 1)).map { it.toString() }
            .firstOrNull { !right.contains(it) } ?: "Z"
    }

    private fun findNumber(root: ViewGroup, text: String): TextView? {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is TextView && child.text.toString() == text) return child
            if (child is ViewGroup) findNumber(child, text)?.let { return it }
        }
        return null
    }
}
