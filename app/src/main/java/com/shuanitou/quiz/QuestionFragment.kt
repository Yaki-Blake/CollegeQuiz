package com.shuanitou.quiz

import android.graphics.Paint
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.shuanitou.quiz.databinding.ItemQuestionBinding
import java.lang.ref.WeakReference

class QuestionFragment : Fragment() {

    companion object {
        private const val ARG_POS = "pos"

        /** 当前存活的题目卡片，刷掉时用来让本页立刻切到只读态 */
        private val live = HashMap<Int, WeakReference<QuestionFragment>>()

        fun newInstance(pos: Int) = QuestionFragment().apply {
            arguments = Bundle().apply { putInt(ARG_POS, pos) }
        }

        fun rebindAt(pos: Int) {
            live[pos]?.get()?.rebind()
        }

        /** 某一页当前存活的根视图：斩题过题动画用，页面已回收时返回 null */
        fun viewAt(pos: Int): View? = live[pos]?.get()?.view
    }

    private var _binding: ItemQuestionBinding? = null
    private var answerWatcher: android.text.TextWatcher? = null
    private val b get() = _binding!!
    private val vm: QuizViewModel by activityViewModels()
    private val position: Int get() = requireArguments().getInt(ARG_POS)
    private val slotInputs = ArrayList<EditText>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = ItemQuestionBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        live[position] = WeakReference(this)
        bind()
    }

    private fun session(): Session? = vm.session

    private fun question(): Question? = session()?.questions?.getOrNull(position)

    /** 外部（斩掉当前题时）强制重绑，切到只读的划掉状态 */
    fun rebind() {
        if (_binding != null) bind()
    }

    /** 根据题库里的作答状态，重建这一页的全部控件 */
    private fun bind() {
        val session = session() ?: return
        val q = question() ?: return
        val judged = session.judged[position]
        val brushed = session.isBrushed(position)
        val practice = session.mode == Mode.PRACTICE

        slotInputs.clear()
        answerWatcher?.let { b.answerInput.removeTextChangedListener(it) }
        answerWatcher = null
        b.optionsContainer.removeAllViews()
        b.slotsContainer.removeAllViews()
        b.answerInput.visibility = View.GONE
        b.feedbackPanel.visibility = View.GONE

        b.typeBadge.text = if (q.missingOptions) "${q.type.label} · 该题缺选项" else q.type.label
        b.questionText.text = q.question
        b.questionText.paintFlags = if (brushed) {
            b.questionText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        } else {
            b.questionText.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }

        buildOptions(q, session, judged, brushed)
        buildInputs(q, session, judged, brushed)

        val needConfirm = practice && !judged && !brushed && (q.type == QType.MULTIPLE || q.manualInput)
        b.confirmBtn.visibility = if (needConfirm) View.VISIBLE else View.GONE
        b.confirmBtn.setOnClickListener {
            val s = session() ?: return@setOnClickListener
            commitInputs(s)
            s.judgeOne(position)
            bind()
            (activity as? MainActivity)?.onAnswerChanged()
        }

        if (judged && !brushed) showFeedback(session)
    }

    // ---------- 选项 ----------

    private fun buildOptions(q: Question, session: Session, judged: Boolean, brushed: Boolean) {
        if (q.type == QType.FILL || q.type == QType.ESSAY || q.missingOptions) return

        val chosen = session.chosen[position].orEmpty()
        val rightSet = Grading.answerLetters(q)
        q.options.forEachIndexed { index, text ->
            val letter = ('A' + index).toString()
            val picked = if (q.type == QType.JUDGE) chosen == text else chosen.contains(letter[0])
            val right = if (q.type == QType.JUDGE) Grading.norm(text) == Grading.norm(q.answer)
            else rightSet.contains(letter[0])

            val row = TextView(requireContext())
            // 判断题没有“字母选项”的概念，直接显示「对」「错」
            row.text = if (q.type == QType.JUDGE) text else "$letter. $text"
            row.textSize = 16f
            row.setTextColor(ContextCompat.getColor(requireContext(), R.color.text))
            row.setPadding(dp(14), dp(13), dp(14), dp(13))
            row.background = ContextCompat.getDrawable(
                requireContext(),
                when {
                    judged && right -> R.drawable.bg_option_ok
                    judged && picked -> R.drawable.bg_option_bad
                    !judged && picked -> R.drawable.bg_option_picked
                    else -> R.drawable.bg_option
                }
            )
            row.isClickable = !judged && !brushed
            row.isFocusable = false
            row.alpha = if (brushed) 0.45f else 1f
            if (!judged && !brushed) {
                row.setOnClickListener { onOptionTap(q, index, text) }
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = dp(8)
            b.optionsContainer.addView(row, lp)
        }
    }

    private fun onOptionTap(q: Question, index: Int, text: String) {
        val session = session() ?: return
        if (session.judged[position]) return
        when (q.type) {
            QType.SINGLE -> session.setChosen(position, ('A' + index).toString())
            QType.JUDGE -> session.setChosen(position, text)
            QType.MULTIPLE -> {
                val cur = Grading.lettersOf(session.chosen[position].orEmpty()).toCharArray().toMutableSet()
                val letter = 'A' + index
                if (!cur.add(letter)) cur.remove(letter)
                session.setChosen(position, cur.sorted().joinToString(""))
            }
            else -> return
        }
        val practice = session.mode == Mode.PRACTICE
        if (practice && q.type != QType.MULTIPLE) {
            session.judgeOne(position)
        }
        bind()
        (activity as? MainActivity)?.onAnswerChanged()
    }

    // ---------- 输入框 ----------

    private fun buildInputs(q: Question, session: Session, judged: Boolean, brushed: Boolean) {
        if (!q.manualInput) return
        val locked = judged || brushed
        val chosen = session.chosen[position].orEmpty()

        if (q.type == QType.FILL) {
            b.slotsContainer.visibility = View.VISIBLE
            val slots = Grading.fillSlots(q)
            val values = chosen.split('|')
            slots.forEachIndexed { i, _ ->
                val et = makeInput(
                    if (slots.size > 1) "第 ${i + 1} 空" else "填写答案",
                    multiLine = false
                )
                et.setText(values.getOrNull(i).orEmpty())
                et.isEnabled = !locked
                et.doAfterTextChanged {
                    val s = session() ?: return@doAfterTextChanged
                    s.setChosen(position, slotInputs.joinToString("|") { it.text.toString() })
                }
                slotInputs.add(et)
                b.slotsContainer.addView(et, verticalLp(bottom = 8))
            }
            return
        }

        b.slotsContainer.visibility = View.GONE
        b.answerInput.visibility = View.VISIBLE
        if (q.missingOptions) {
            b.answerInput.hint = "该题缺选项，请直接填字母答案，例如 ABD"
            b.answerInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            b.answerInput.minHeight = dp(56)
            b.answerInput.setText(chosen)
        } else {
            b.answerInput.hint = "写出要点即可，判分仅供参考"
            b.answerInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            b.answerInput.minHeight = dp(140)
            b.answerInput.setText(chosen)
        }
        b.answerInput.isEnabled = !locked
        answerWatcher = b.answerInput.doAfterTextChanged {
            val s = session() ?: return@doAfterTextChanged
            s.setChosen(position, it?.toString().orEmpty())
        }
    }

    private fun makeInput(hint: String, multiLine: Boolean): EditText {
        val et = EditText(requireContext())
        et.hint = hint
        et.textSize = 16f
        et.setTextColor(ContextCompat.getColor(requireContext(), R.color.text))
        et.setBackgroundResource(R.drawable.bg_input)
        et.setPadding(dp(14), dp(12), dp(14), dp(12))
        et.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        et.inputType = InputType.TYPE_CLASS_TEXT or
            if (multiLine) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        et.isSingleLine = !multiLine
        return et
    }

    private fun commitInputs(session: Session) {
        val q = question() ?: return
        when {
            q.type == QType.FILL -> session.setChosen(position, slotInputs.joinToString("|") { it.text.toString() })
            q.missingOptions -> session.setChosen(position, b.answerInput.text.toString())
            q.type == QType.ESSAY -> session.setChosen(position, b.answerInput.text.toString())
        }
    }

    // ---------- 反馈区 ----------

    private fun showFeedback(session: Session) {
        val q = question() ?: return
        val ok = session.correct[position]
        b.feedbackPanel.visibility = View.VISIBLE
        b.feedbackPanel.setBackgroundResource(
            if (ok) R.drawable.bg_feedback_ok else R.drawable.bg_feedback_bad
        )
        b.fbTitle.setTextColor(ContextCompat.getColor(requireContext(), if (ok) R.color.ok else R.color.wrong))
        b.fbTitle.text = when {
            ok && q.type == QType.ESSAY -> "要点基本命中（仅供参考）"
            ok -> "回答正确"
            q.type == QType.ESSAY -> "要点命中不足（仅供参考）"
            else -> "回答错误"
        }
        val essaySuffix = if (q.type == QType.ESSAY)
            "（${Grading.essayHitText(q, session.chosen[position])}）" else ""
        b.fbYour.text = "你的答案：" + Grading.yourAnswerText(q, session.chosen[position]) + essaySuffix
        b.fbRight.text = "正确答案：" + Grading.rightAnswerText(q)
        b.fbAnalysis.text = "解析：" + Grading.analysisText(q)

        // 去掉「再答一次」：判完即定，不提供重答入口
        b.retryBtn.visibility = View.GONE
    }

    private fun verticalLp(bottom: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(bottom) }

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v + 0.5f).toInt()

    override fun onDestroyView() {
        super.onDestroyView()
        if (live[position]?.get() === this) live.remove(position)
        slotInputs.clear()
        _binding = null
    }
}