package com.shuanitou.quiz

import android.content.Context
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager2.widget.ViewPager2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.random.Random

/** 真机之前先用 Robolectric 跑一遍：assets 读取、题库解析、首页能否正常起来 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppSmokeTest {

    @Test
    fun builtInBanksLoadAllThreeSubjects() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // 三套内置题库：湾区财经概论 / 劳动教育 / 军事理论
        assertEquals(listOf("bay", "labor", "military"), Bank.SUBJECTS.map { it.key })
        assertEquals(listOf("湾区财经概论", "劳动教育", "军事理论"), Bank.SUBJECTS.map { it.name })
        assertEquals("bay", Bank.activeSubject(ctx).key)

        val expected = mapOf(
            "bay" to mapOf(
                null to 723, QType.SINGLE to 302, QType.MULTIPLE to 168,
                QType.JUDGE to 234, QType.FILL to 12, QType.ESSAY to 7
            ),
            "labor" to mapOf(
                null to 894, QType.MULTIPLE to 159, QType.JUDGE to 215, QType.FILL to 520
            ),
            "military" to mapOf(
                null to 695, QType.SINGLE to 172, QType.MULTIPLE to 100,
                QType.JUDGE to 399, QType.FILL to 11, QType.ESSAY to 13
            )
        )
        val allIds = ArrayList<Int>()
        for (subject in Bank.SUBJECTS) {
            val list = Bank.loadSubject(ctx, subject)
            val exp = expected.getValue(subject.key)
            assertEquals("${subject.name} 总题数", exp[null], list.size)
            for (type in QType.entries) {
                assertEquals("${subject.name} ${type.label}", exp[type] ?: 0, list.count { it.type == type })
            }
            assertTrue(list.all { it.question.isNotBlank() && it.answer.isNotBlank() })
            // 判断题：选项固定“对/错”，答案“对/错”，题干不拖“()”尾巴
            assertTrue(list.filter { it.type == QType.JUDGE }.all {
                it.options == listOf("对", "错") && (it.answer == "对" || it.answer == "错") &&
                    !it.question.endsWith("()") && !it.question.endsWith("（）")
            })
            // 选择题要么有≥2个实打实的选项，要么整题缺选项（降级为填字母）
            assertTrue(list.filter { it.type == QType.SINGLE || it.type == QType.MULTIPLE }.all {
                it.missingOptions || it.options.size >= 2
            })
            assertTrue(list.filter { it.type == QType.FILL }.all {
                it.options.isEmpty() && it.answer.isNotBlank() && it.slots.isNotEmpty()
            })
            allIds.addAll(list.map { it.id })
        }
        // 三套题 id 全局唯一（按套加了固定偏移），跨科目不会撞号
        assertEquals(723 + 894 + 695, allIds.size)
        assertEquals(allIds.size, allIds.distinct().size)
    }

    @Test
    fun everyChoiceQuestionShufflesWithoutChangingCorrectOption() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val choices = Bank.SUBJECTS.flatMap { Bank.loadSubject(ctx, it) }.filter {
            (it.type == QType.SINGLE || it.type == QType.MULTIPLE) && it.options.size >= 2
        }
        assertTrue(choices.size > 700)
        for (q in choices) {
            val shuffled = OptionShuffle.shuffle(q, Random(q.id.toLong()))
            assertEquals("id=${q.id} 选项数量", q.options.size, shuffled.options.size)
            assertEquals(
                "id=${q.id} 选项集合",
                q.options.map(OptionShuffle::cleanOption).toSet(),
                shuffled.options.toSet()
            )
            val expected = Grading.answerLetters(q)
                .map { q.options[it - 'A'] }
                .map(OptionShuffle::cleanOption)
                .toSet()
            val actual = Grading.answerLetters(shuffled)
                .map { shuffled.options[it - 'A'] }
                .toSet()
            assertEquals("id=${q.id} 正确选项内容", expected, actual)
            assertTrue("id=${q.id} 打乱后判分", Grading.judge(shuffled, Grading.answerLetters(shuffled)))
        }
    }

    /** 鸳鸯盘切换时两个大按钮不能上下跳：面板区高度和按钮位置都要保持不变 */
    @Test
    fun homePanelSwitchKeepsActionButtonsFixed() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val home = activity.supportFragmentManager.fragments.firstOrNull() as HomeFragment
                val root = home.requireView()
                assertTrue("首页还没完成布局", root.width > 0 && root.height > 0)
                val switcher = root.findViewById<View>(R.id.panelSwitcher)
                val exam = root.findViewById<View>(R.id.examBtn)
                val beforeHeight = switcher.height
                val beforeTop = exam.top

                root.findViewById<View>(R.id.tabBank).performClick()
                activity.supportFragmentManager.executePendingTransactions()
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY)
                )
                root.layout(0, 0, root.width, root.height)

                assertEquals(beforeHeight, switcher.height)
                assertEquals(beforeTop, exam.top)
            }
        }
    }

    @Test
    fun badJsonIsRejected() {
        var message: String? = null
        try {
            Bank.parse("{不是题库}")
        } catch (t: Throwable) {
            message = t.message
        }
        assertNotNull(message)
    }

    @Test
    fun mainActivityShowsHomeWithBankInfo() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = activity.supportFragmentManager.fragments.firstOrNull()
                assertNotNull(fragment)
                val view = fragment!!.view
                assertNotNull(view)
                val info = view!!.findViewById<TextView>(R.id.bankInfo)
                assertNotNull(info)
                assertTrue("首页题库信息没显示出来：${info.text}", info.text.contains("723"))
                // 内置题库不再显示“来源：XX”，只保留题数与题型分布
                assertTrue("首页题库信息不应再出现来源：${info.text}", !info.text.contains("来源"))
                assertTrue(info.text.contains("判断"))
                assertTrue(
                    "首页累计右侧标签应为题库",
                    view.findViewById<TextView>(R.id.tabBank).text.contains("题库")
                )
                assertTrue(
                    "题库标题没显示当前科目",
                    view.findViewById<TextView>(R.id.bankTitle).text.contains("湾区财经概论")
                )
                assertTrue(
                    "副标题应显示当前科目与题数",
                    view.findViewById<TextView>(R.id.homeSubtitle).text.contains("湾区财经概论 · 723 题")
                )
                // 科目切换行：三套内置题库各一个按钮
                val subjectRow = view.findViewById<android.view.ViewGroup>(R.id.subjectRow)
                assertEquals(3, subjectRow.childCount)
                // 鸳鸯面板：累计在左默认打开，题库面板默认隐藏但保留占位
                assertNotNull(view.findViewById<TextView>(R.id.tabCumulative))
                assertNotNull(view.findViewById<TextView>(R.id.tabBank))
                assertNotNull(view.findViewById<TextView>(R.id.cumulativeInfo))
                assertEquals(
                    android.view.View.VISIBLE,
                    view.findViewById<android.view.View>(R.id.panelCumulative).visibility
                )
                assertEquals(
                    android.view.View.INVISIBLE,
                    view.findViewById<android.view.View>(R.id.panelBank).visibility
                )
            }
        }
    }

    @Test
    fun autoNamingFollowsRoundAndMode() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        HistoryStore.clear(ctx)
        val vm = QuizViewModel(ctx.applicationContext as android.app.Application)
        // 第1轮考试 → 1-1；第2轮刷题 → 2-1；第3轮刷题 → 3-2；第4轮考试 → 4-2
        val types = setOf(QType.SINGLE)
        assertEquals("1-1", vm.startSession(Mode.EXAM, types, 1)!!.name)
        assertEquals("2-1", vm.startSession(Mode.PRACTICE, types, 1)!!.name)
        assertEquals("3-2", vm.startSession(Mode.PRACTICE, types, 1)!!.name)
        assertEquals("4-2", vm.startSession(Mode.EXAM, types, 1)!!.name)
        assertEquals(4, vm.totalRounds())
        assertEquals(2, vm.practiceRounds())
        assertEquals(2, vm.examRounds())
        HistoryStore.clear(ctx)
    }

    @Test
    fun answerCardStatesRecognizeUnanswered() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bank = Bank.load(ctx)
        val session = Session(Mode.EXAM, bank.take(3), "1-1")
        session.setChosen(0, "A")
        session.judgeOne(0)
        assertTrue(session.isAnswered(0))
        assertTrue(!session.isAnswered(1) && !session.isAnswered(2))
        assertTrue(session.judged[0])
        assertTrue(!session.judged[1])
    }

    @Test
    fun sessionGradingCountsCorrectly() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bank = Bank.load(ctx)
        val session = Session(Mode.EXAM, bank.take(5))
        session.setChosen(0, "A")
        session.judgeAll()
        assertEquals(5, session.questions.size)
        assertTrue(session.correct[0] == Grading.judge(session.questions[0], "A"))
    }

    @Test
    fun resultShowsScoreTotalRateInOneRowAndAnswerCard() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[QuizViewModel::class.java]
                vm.startSession(Mode.EXAM, setOf(QType.SINGLE), 3)
                vm.submit()
                activity.openResult()
                activity.supportFragmentManager.executePendingTransactions()
                val result = activity.supportFragmentManager.findFragmentById(R.id.container) as ResultFragment
                val root = result.requireView()
                val score = root.findViewById<TextView>(R.id.scoreText)
                val total = root.findViewById<TextView>(R.id.totalText)
                val rate = root.findViewById<TextView>(R.id.rateText)
                val cardTitle = root.findViewById<TextView>(R.id.answerCardTitle)

                assertEquals("得分 0", score.text.toString())
                assertEquals("总分 3", total.text.toString())
                assertEquals("得分率 0%", rate.text.toString())
                assertEquals(score.parent, total.parent)
                assertEquals(total.parent, rate.parent)
                assertTrue(cardTitle.text.contains("答题卡"))
                assertNotNull(root.findViewById<android.view.View>(R.id.answerCard))
            }
        }
    }

    @Test
    fun practiceResultAlsoShowsScoreTotalRateAndAnswerCard() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[QuizViewModel::class.java]
                vm.startSession(Mode.PRACTICE, setOf(QType.SINGLE), 3)
                vm.submit()
                activity.openResult()
                activity.supportFragmentManager.executePendingTransactions()
                val result = activity.supportFragmentManager.findFragmentById(R.id.container) as ResultFragment
                val root = result.requireView()

                assertEquals("得分 0", root.findViewById<TextView>(R.id.scoreText).text.toString())
                assertEquals("总分 3", root.findViewById<TextView>(R.id.totalText).text.toString())
                assertEquals("得分率 0%", root.findViewById<TextView>(R.id.rateText).text.toString())
                assertTrue(root.findViewById<TextView>(R.id.scoreSub).text.contains("刷题"))
                assertTrue(root.findViewById<TextView>(R.id.answerCardTitle).text.contains("答题卡"))
            }
        }
    }

    /** 组卷页两种方式能切换：按总题数 ↔ 按题型分配 */
    @Test
    fun setupHasTwoPickingModes() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.openSetup(Mode.PRACTICE)
                activity.supportFragmentManager.executePendingTransactions()
                val setup = activity.supportFragmentManager.findFragmentById(R.id.container) as SetupFragment
                val root = setup.requireView()
                val groupTotal = root.findViewById<View>(R.id.groupTotal)
                val groupQuota = root.findViewById<View>(R.id.groupQuota)
                assertEquals(View.VISIBLE, groupTotal.visibility)
                assertEquals(View.GONE, groupQuota.visibility)
                root.findViewById<View>(R.id.segQuota).performClick()
                assertEquals(View.GONE, groupTotal.visibility)
                assertEquals(View.VISIBLE, groupQuota.visibility)
                root.findViewById<View>(R.id.segTotal).performClick()
                assertEquals(View.VISIBLE, groupTotal.visibility)
                assertEquals(View.GONE, groupQuota.visibility)
            }
        }
    }

    /** 每组题数默认留空，只显示灰色占位提示，不再预填 20 */
    @Test
    fun setupCountInputStartsBlankWithPlaceholder() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.openSetup(Mode.PRACTICE)
                activity.supportFragmentManager.executePendingTransactions()
                val setup = activity.supportFragmentManager.findFragmentById(R.id.container) as SetupFragment
                val input = setup.requireView().findViewById<EditText>(R.id.countInput)
                assertEquals("", input.text.toString())
                assertEquals("请输入题数…", input.hint.toString())
            }
        }
    }

    /** 刷题页有「刷」按钮，点一下会本地标记并自动跳下一题 */
    @Test
    fun brushButtonMarksQuestionAndSkips() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[QuizViewModel::class.java]
                val session = vm.startSession(
                    Mode.PRACTICE,
                    mapOf(QType.SINGLE to 2)
                )!!
                activity.openQuiz()
                activity.supportFragmentManager.executePendingTransactions()
                val quiz = activity.supportFragmentManager.findFragmentById(R.id.container) as QuizFragment
                val root = quiz.requireView()
                val brush = root.findViewById<View>(R.id.brushBtn)
                assertEquals(View.VISIBLE, brush.visibility)
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                brush.performClick()
                assertTrue(session.isBrushed(0))
                assertTrue(vm.brushed.contains(session.questions[0].id))
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(java.time.Duration.ofMillis(600))
                assertEquals(1, root.findViewById<ViewPager2>(R.id.pager).currentItem)
            }
        }
    }

    /** 已经斩过的题：再点一次「斩」＝撤回，不跳题，恢复计分与进新卷 */
    @Test
    fun secondBrushClickUndoesTheCut() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val vm = ViewModelProvider(activity)[QuizViewModel::class.java]
                val session = vm.startSession(Mode.PRACTICE, mapOf(QType.SINGLE to 2))!!
                activity.openQuiz()
                activity.supportFragmentManager.executePendingTransactions()
                val quiz = activity.supportFragmentManager.findFragmentById(R.id.container) as QuizFragment
                val root = quiz.requireView()
                val pager = root.findViewById<ViewPager2>(R.id.pager)
                val brush = root.findViewById<BrushButton>(R.id.brushBtn)

                // 第 2 题是最后一题：斩掉后不跳题，按钮停在「已斩」
                pager.setCurrentItem(1, false)
                brush.performClick()
                assertTrue(session.isBrushed(1))
                assertTrue(vm.brushed.contains(session.questions[1].id))
                assertTrue(brush.isStruck)
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                    .idleFor(java.time.Duration.ofMillis(400))
                assertEquals(1, pager.currentItem)

                // 再点一次：撤回
                brush.performClick()
                assertFalse(session.isBrushed(1))
                assertFalse(vm.brushed.contains(session.questions[1].id))
                assertFalse(brush.isStruck)
                assertEquals(1, pager.currentItem)
                assertEquals(2, session.activeCount())
            }
        }
    }

    /** 首页科目切换：点一下另一套内置题库，题量/标题/副标题都跟着换，选择落盘 */
    @Test
    fun subjectSwitchSwapsBuiltInBank() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val home = activity.supportFragmentManager.fragments.firstOrNull() as HomeFragment
                val root = home.requireView()
                val row = root.findViewById<android.view.ViewGroup>(R.id.subjectRow)
                // 第 2 个按钮是劳动教育
                row.getChildAt(1).performClick()
                activity.supportFragmentManager.executePendingTransactions()
                val info = root.findViewById<TextView>(R.id.bankInfo)
                assertTrue("切到劳动教育后题量不对：${info.text}", info.text.contains("894"))
                assertTrue(
                    root.findViewById<TextView>(R.id.bankTitle).text.contains("劳动教育")
                )
                assertTrue(
                    root.findViewById<TextView>(R.id.homeSubtitle).text.contains("劳动教育 · 894 题")
                )
                // 第 3 个按钮是军事理论
                row.getChildAt(2).performClick()
                assertTrue(info.text.contains("695"))
                // 当前 ViewModel 的选中科目也跟着切到军事理论
                val actVm = ViewModelProvider(activity)[QuizViewModel::class.java]
                assertEquals("military", actVm.activeSubjectKey)
            }
        }
        // 还给后面测试一个干净默认值
        Bank.setActiveSubject(ctx, "bay")
    }
}
