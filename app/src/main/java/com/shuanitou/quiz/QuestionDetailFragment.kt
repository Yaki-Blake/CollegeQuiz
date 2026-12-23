package com.shuanitou.quiz

import android.graphics.Paint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.shuanitou.quiz.databinding.FragmentQuestionDetailBinding

/**
 * 题目详情：从成绩页答题卡或错题本点进来，展示题干、选项、答案与解析，
 * 并带上这题累计的错误率 / 错误次数 / 作答次数。
 */
class QuestionDetailFragment : Fragment() {

    companion object {
        private const val ARG_SESSION_INDEX = "session_index"
        private const val ARG_QUESTION_ID = "question_id"
        private const val ARG_BRUSHED = "brushed"

        /** 成绩页：看某次作答里的第 index 题 */
        fun forSession(index: Int) = QuestionDetailFragment().apply {
            arguments = Bundle().apply { putInt(ARG_SESSION_INDEX, index) }
        }

        /** 错题本：看题库里的某道题 */
        fun forBank(questionId: Int) = QuestionDetailFragment().apply {
            arguments = Bundle().apply { putInt(ARG_QUESTION_ID, questionId) }
        }

        /** 斩题本：看被斩掉的题 */
        fun forBrushed(questionId: Int) = QuestionDetailFragment().apply {
            arguments = Bundle().apply {
                putInt(ARG_QUESTION_ID, questionId)
                putBoolean(ARG_BRUSHED, true)
            }
        }
    }

    private var _binding: FragmentQuestionDetailBinding? = null
    private val b get() = _binding!!
    private val vm: QuizViewModel by activityViewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goBack()
            }
        })
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentQuestionDetailBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.backBtn.setOnClickListener { goBack() }
        val sessionIndex = arguments?.getInt(ARG_SESSION_INDEX, -1) ?: -1
        val questionId = arguments?.getInt(ARG_QUESTION_ID, -1) ?: -1
        val brushed = arguments?.getBoolean(ARG_BRUSHED, false) ?: false
        when {
            sessionIndex >= 0 -> bindSession(sessionIndex)
            brushed -> bindBrushed(questionId)
            else -> bindBank(questionId)
        }
    }

    // ---------- 成绩页：本次作答 ----------

    private fun bindSession(index: Int) {
        val session = vm.lastSession ?: vm.session
        if (session == null || index !in session.questions.indices) {
            goBack()
            return
        }
        val q = session.questions[index]
        val chosen = session.chosen[index]
        val brushed = session.isBrushed(index)
        val answered = !chosen.isNullOrBlank()
        val ok = session.correct[index] && !brushed

        b.titleText.text = "第 ${index + 1} 题"
        b.typeBadge.text = q.type.label
        b.questionText.text = q.question
        setStrike(brushed)

        val verdict = when {
            brushed -> "已斩"
            !answered -> "未作答"
            ok -> "正确"
            else -> "错误"
        }
        b.verdictText.text = verdict
        b.verdictText.setTextColor(
            ContextCompat.getColor(
                requireContext(),
                when {
                    brushed || !answered -> R.color.text_sub
                    ok -> R.color.ok
                    else -> R.color.wrong
                }
            )
        )

        renderOptions(q, if (brushed) null else chosen)

        b.feedbackPanel.setBackgroundResource(
            if (ok) R.drawable.bg_feedback_ok else R.drawable.bg_feedback_bad
        )
        b.fbTitle.setTextColor(ContextCompat.getColor(requireContext(), if (ok) R.color.ok else R.color.wrong))
        b.fbTitle.text = when {
            brushed -> "已斩，本题不计分"
            !answered -> "本题未作答"
            ok -> "回答正确"
            else -> "回答错误"
        }
        val essaySuffix = if (q.type == QType.ESSAY && answered && !brushed)
            "（${Grading.essayHitText(q, chosen)}）" else ""
        b.fbYour.text = "你的答案：" +
            (if (brushed) "已斩，不计入成绩" else Grading.yourAnswerText(q, chosen)) + essaySuffix
        b.fbRight.text = "正确答案：" + Grading.rightAnswerText(q)
        b.fbAnalysis.text = "解析：" + Grading.analysisText(q)

        bindStats(q.id)
    }

    // ---------- 错题本：题库原题 ----------

    private fun bindBank(questionId: Int) {
        val q = vm.bank.firstOrNull { it.id == questionId }
        if (q == null) {
            goBack()
            return
        }
        val stat = vm.statOf(q.id)

        b.titleText.text = "错题详情"
        b.typeBadge.text = q.type.label
        b.questionText.text = q.question
        setStrike(false)

        b.verdictText.text = if (stat != null && stat.wrongs > 0) "答错 ${stat.wrongs} 次" else "错题"
        b.verdictText.setTextColor(ContextCompat.getColor(requireContext(), R.color.wrong))

        renderOptions(q, chosen = null)

        b.feedbackPanel.setBackgroundResource(R.drawable.bg_feedback_bad)
        b.fbTitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.wrong))
        b.fbTitle.text = "错题回顾"
        b.fbYour.text = "上次错选：" + (stat?.lastWrongChosen?.ifBlank { "—" } ?: "—")
        b.fbRight.text = "正确答案：" + Grading.rightAnswerText(q)
        b.fbAnalysis.text = "解析：" + Grading.analysisText(q)

        bindStats(q.id)
    }

    // ---------- 斩题本：被斩掉的题 ----------

    private fun bindBrushed(questionId: Int) {
        val q = vm.bank.firstOrNull { it.id == questionId }
        if (q == null) {
            goBack()
            return
        }
        val stat = vm.statOf(q.id)

        b.titleText.text = "斩题详情"
        b.typeBadge.text = q.type.label
        b.questionText.text = q.question
        setStrike(true)

        b.verdictText.text = "已斩"
        b.verdictText.setTextColor(ContextCompat.getColor(requireContext(), R.color.wrong))

        renderOptions(q, chosen = null)

        b.feedbackPanel.setBackgroundResource(R.drawable.bg_feedback_bad)
        b.fbTitle.setTextColor(ContextCompat.getColor(requireContext(), R.color.wrong))
        b.fbTitle.text = "已斩，本题不再进入新卷"
        b.fbYour.text = if (stat != null && stat.wrongs > 0) "斩前答错：${stat.wrongs} 次" else "状态：已斩"
        b.fbRight.text = "正确答案：" + Grading.rightAnswerText(q)
        b.fbAnalysis.text = "解析：" + Grading.analysisText(q)

        bindStats(q.id)
    }

    // ---------- 公共 ----------

    private fun setStrike(strike: Boolean) {
        b.questionText.paintFlags = if (strike) {
            b.questionText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        } else {
            b.questionText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }
    }

    /** 只读选项：正确项绿框；本次选错的项红框（错题本没有可靠字母映射，只标正确项） */
    private fun renderOptions(q: Question, chosen: String?) {
        b.optionsContainer.removeAllViews()
        if (q.type == QType.FILL || q.type == QType.ESSAY || q.missingOptions) {
            b.optionsContainer.visibility = View.GONE
            return
        }
        b.optionsContainer.visibility = View.VISIBLE

        val rightSet = Grading.answerLetters(q)
        val chosenLetters = Grading.lettersOf(chosen.orEmpty())
        q.options.forEachIndexed { index, text ->
            val letter = 'A' + index
            val isRight = if (q.type == QType.JUDGE) {
                Grading.norm(text) == Grading.norm(q.answer)
            } else {
                rightSet.contains(letter)
            }
            val picked = if (q.type == QType.JUDGE) {
                !chosen.isNullOrBlank() && Grading.norm(chosen) == Grading.norm(text)
            } else {
                chosenLetters.contains(letter)
            }

            val row = TextView(requireContext()).apply {
                this.text = if (q.type == QType.JUDGE) text else "$letter. $text"
                textSize = 15f
                setTextColor(ContextCompat.getColor(requireContext(), R.color.text))
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = ContextCompat.getDrawable(
                    requireContext(),
                    when {
                        isRight -> R.drawable.bg_option_ok
                        picked -> R.drawable.bg_option_bad
                        else -> R.drawable.bg_option
                    }
                )
                isClickable = false
                isFocusable = false
            }
            b.optionsContainer.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            )
        }
    }

    private fun bindStats(id: Int) {
        val stat = vm.statOf(id)
        if (stat == null || stat.attempts <= 0) {
            b.statsCard.visibility = View.GONE
            return
        }
        b.statsCard.visibility = View.VISIBLE
        b.statRate.text = "${stat.errorRate}%"
        b.statWrong.text = "${stat.wrongs}"
        b.statAttempts.text = "${stat.attempts}"
        b.statWrong.setTextColor(ContextCompat.getColor(requireContext(), if (stat.wrongs > 0) R.color.wrong else R.color.text))
        b.lastWrongText.visibility = if (stat.lastWrongChosen.isBlank()) View.GONE else View.VISIBLE
        b.lastWrongText.text = "最近一次错选：" + stat.lastWrongChosen
    }

    private fun goBack() {
        val fm = requireActivity().supportFragmentManager
        if (fm.backStackEntryCount > 0) {
            fm.popBackStack()
        } else {
            (activity as? MainActivity)?.backHome()
        }
    }

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v + 0.5f).toInt()

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}