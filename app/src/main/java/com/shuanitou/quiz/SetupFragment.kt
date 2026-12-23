package com.shuanitou.quiz

import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.shuanitou.quiz.databinding.FragmentSetupBinding

class SetupFragment : Fragment() {

    companion object {
        private const val ARG_MODE = "mode"
        fun newInstance(mode: Mode) = SetupFragment().apply {
            arguments = Bundle().apply { putString(ARG_MODE, mode.name) }
        }
    }

    private var _binding: FragmentSetupBinding? = null
    private val b get() = _binding!!
    private val vm: QuizViewModel by activityViewModels()
    private lateinit var mode: Mode
    private val boxes = LinkedHashMap<QType, CheckBox>()
    private val quotas = LinkedHashMap<QType, EditText>()
    private var quotaMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = Mode.valueOf(requireArguments().getString(ARG_MODE) ?: Mode.EXAM.name)
        requireActivity().onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                (activity as? MainActivity)?.backHome()
            }
        })
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSetupBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.modeText.text = mode.label
        b.titleText.text = if (mode == Mode.EXAM) "组卷 · 模拟考试" else "组卷 · 刷题"
        b.backBtn.setOnClickListener { (activity as MainActivity).backHome() }

        buildTypes()
        buildQuotaRows()

        b.countInput.setText("")
        // 默认留空，只显示灰色「请输入题数…」；主动放开焦点避免选中手柄挡住下方按钮
        b.countInput.clearFocus()
        updateAvailable()

        listOf(b.chip10 to 10, b.chip20 to 20, b.chip50 to 50).forEach { (chip, n) ->
            chip.setOnClickListener { b.countInput.setText(n.toString()) }
        }
        b.chipAll.setOnClickListener { b.countInput.setText(vm.availableFor(typesChecked()).toString()) }

        b.segTotal.setOnClickListener { switchMode(false) }
        b.segQuota.setOnClickListener { switchMode(true) }
        switchMode(false)

        b.startBtn.setOnClickListener { start() }
    }

    /** 方式一的题型勾选 */
    private fun buildTypes() {
        b.typeContainer.removeAllViews()
        boxes.clear()
        for (type in QType.entries) {
            val cb = CheckBox(requireContext())
            cb.text = "${type.label}   ${vm.countOf(type)} 题"
            cb.textSize = 16f
            cb.setTextColor(ContextCompat.getColor(requireContext(), R.color.text))
            cb.isChecked = vm.countOf(type) > 0
            // 行更高一点、留白更足；背景置空，去掉右侧/整行的按压高亮
            cb.setPadding(0, dp(9), 0, dp(9))
            cb.minHeight = dp(56)
            cb.background = null
            cb.stateListAnimator = null
            // 静态勾选框：用 drawableLeft + drawablePadding，换图即生效，
            // 既没有 Material 的 300ms 勾选动画，也不会和文字挤在一起
            cb.buttonDrawable = null
            cb.compoundDrawablePadding = dp(12)
            fun syncBox(c: CheckBox) = c.setCompoundDrawablesWithIntrinsicBounds(
                ContextCompat.getDrawable(requireContext(), if (c.isChecked) R.drawable.cb_on else R.drawable.cb_off),
                null, null, null
            )
            syncBox(cb)
            cb.setOnCheckedChangeListener { v, _ ->
                syncBox(v as CheckBox)
                updateAvailable()
            }
            boxes[type] = cb
            b.typeContainer.addView(cb)
        }
    }

    /** 方式二的每题型题数输入行 */
    private fun buildQuotaRows() {
        b.quotaContainer.removeAllViews()
        quotas.clear()
        for (type in QType.entries) {
            val available = vm.countOf(type)
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }

            val label = TextView(requireContext()).apply {
                text = "${type.label}　可用 $available 题"
                textSize = 15f
                setTextColor(ContextCompat.getColor(requireContext(), R.color.text))
            }

            val input = EditText(requireContext()).apply {
                hint = "0"
                textSize = 16f
                gravity = Gravity.CENTER
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(3))
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                isSingleLine = true
                setTextColor(ContextCompat.getColor(requireContext(), R.color.text))
                setBackgroundResource(R.drawable.bg_input)
                setPadding(dp(6), dp(10), dp(6), dp(10))
                isEnabled = available > 0
                alpha = if (available > 0) 1f else 0.4f
            }
            bindNumberField(input)
            input.doAfterTextChanged { updateQuotaTotal() }

            row.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(
                input,
                LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(8)
                }
            )
            b.quotaContainer.addView(row)
            quotas[type] = input
        }
        updateQuotaTotal()
    }

    private fun switchMode(quota: Boolean) {
        quotaMode = quota
        b.groupTotal.visibility = if (quota) View.GONE else View.VISIBLE
        b.groupQuota.visibility = if (quota) View.VISIBLE else View.GONE
        b.segTotal.setBackgroundResource(
            if (quota) R.drawable.bg_tab_normal else R.drawable.bg_tab_selected
        )
        b.segQuota.setBackgroundResource(
            if (quota) R.drawable.bg_tab_selected else R.drawable.bg_tab_normal
        )
        val sel = ContextCompat.getColor(requireContext(), R.color.white)
        val norm = ContextCompat.getColor(requireContext(), R.color.brand)
        b.segTotal.setTextColor(if (quota) norm else sel)
        b.segQuota.setTextColor(if (quota) sel else norm)
        if (quota) updateQuotaTotal() else updateAvailable()
    }

    private fun updateAvailable() {
        b.availableText.text = "可用 ${vm.availableFor(typesChecked())} 题"
    }

    private fun updateQuotaTotal() {
        val sum = quotas.values.sumOf { it.text.toString().trim().toIntOrNull() ?: 0 }
        b.quotaTotalText.text = "合计 $sum 题"
    }

    /** 点进题数框时隐藏灰色占位 0；如果里面真有 0 也清掉，直接露出闪烁光标 */
    private fun bindNumberField(input: EditText) {
        fun clearPlaceholderZero() {
            input.hint = null
            if (input.text.toString().trim() == "0") input.setText("")
            input.setSelection(input.text.length)
        }
        input.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                clearPlaceholderZero()
            } else if (input.text.isNullOrBlank()) {
                input.hint = "0"
            }
        }
        input.setOnClickListener {
            input.requestFocus()
            clearPlaceholderZero()
        }
    }

    private fun typesChecked(): Set<QType> = boxes.filterValues { it.isChecked }.keys

    private fun start() {
        if (quotaMode) startByQuota() else startByTotal()
    }

    private fun startByTotal() {
        val types = typesChecked()
        if (types.isEmpty()) {
            toast("至少选一种题型呀")
            return
        }
        val available = vm.availableFor(types)
        if (available <= 0) {
            toast("这些题型已经被刷完了")
            return
        }
        val count = b.countInput.text.toString().trim().toIntOrNull()
        if (count == null || count <= 0) {
            toast("题数要填个正整数哦")
            return
        }
        if (count > available) {
            toast("最多 $available 题，已按上限出卷")
        }
        val session = vm.startSession(mode, types, count)
        if (session == null) {
            toast("组卷失败，请换一下题型")
            return
        }
        (activity as MainActivity).openQuiz()
    }

    private fun startByQuota() {
        val quota = LinkedHashMap<QType, Int>()
        var adjusted = false
        var total = 0
        for (type in QType.entries) {
            val available = vm.countOf(type)
            var n = quotas[type]?.text.toString().trim().toIntOrNull() ?: 0
            if (n < 0) n = 0
            if (n > available) {
                n = available
                adjusted = true
            }
            quota[type] = n
            total += n
        }
        if (total <= 0) {
            toast("先给至少一种题型填上题数呀")
            return
        }
        if (adjusted) toast("有题型超过可用题量，已按上限出卷")
        val session = vm.startSession(mode, quota)
        if (session == null) {
            toast("组卷失败，请换一下题型")
            return
        }
        (activity as MainActivity).openQuiz()
    }

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v + 0.5f).toInt()

    private fun toast(msg: String) = Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
