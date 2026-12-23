package com.shuanitou.quiz

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * 分组式答题卡：按题型分区（浅绿圆角分区头，可点开/收起），题号是圆形，
 * 未作答灰、已答浅绿、正确绿、错误红，当前题加一圈深色描边。
 * 结构只建一次，作答后调用 update() 刷新颜色，不重建视图。
 */
class AnswerCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    private enum class CellState { TODO, PENDING, OK, WRONG, BRUSHED }

    /** 点题号：回调题目在本次作答里的下标 */
    var onPick: ((Int) -> Unit)? = null

    private var session: Session? = null
    private var current = -1
    private val circles = HashMap<Int, TextView>()
    private val bodies = HashMap<QType, LinearLayout>()
    private val chevrons = HashMap<QType, TextView>()
    private val collapsed = HashSet<QType>()

    init {
        orientation = VERTICAL
    }

    /** 按本次作答重建整个答题卡 */
    fun bind(session: Session, current: Int) {
        this.session = session
        this.current = current
        circles.clear()
        bodies.clear()
        chevrons.clear()
        removeAllViews()

        var sectionNo = 0
        for (type in QType.entries) {
            val indices = session.questions.indices.filter { session.questions[it].type == type }
            if (indices.isEmpty()) continue
            sectionNo++
            addView(
                buildHeader(type, indices.size, chineseNumber(sectionNo)),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                    topMargin = if (sectionNo == 1) 0 else dp(8)
                }
            )
            val body = LinearLayout(context).apply { orientation = VERTICAL }
            for (row in indices.chunked(COLUMNS)) {
                body.addView(
                    buildRow(row),
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ROW_HEIGHT))
                )
            }
            addView(
                body,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            )
            bodies[type] = body
        }
        applyCollapse()
        update(current)
    }

    /** 只刷新颜色和当前题描边，不动视图结构 */
    fun update(current: Int) {
        this.current = current
        val s = session ?: return
        circles.forEach { (index, view) ->
            val state = stateOf(s, index)
            view.background = circleBackground(state, index == current)
            view.setTextColor(
                when (state) {
                    CellState.PENDING -> color(R.color.brand)
                    CellState.BRUSHED -> color(R.color.text_sub)
                    else -> Color.WHITE
                }
            )
            view.paintFlags = if (state == CellState.BRUSHED) {
                view.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                view.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }
            view.contentDescription = "第 ${index + 1} 题，" + when (state) {
                CellState.TODO -> "未作答"
                CellState.PENDING -> "已答"
                CellState.OK -> "正确"
                CellState.WRONG -> "错误"
                CellState.BRUSHED -> "已斩"
            }
        }
    }

    /** 某个题号在答题卡里的纵向位置，供外层 ScrollView 定位当前题 */
    fun topOf(index: Int): Int {
        var node: View = circles[index] ?: return 0
        var top = 0
        while (node !== this) {
            top += node.top
            node = node.parent as? View ?: return top
        }
        return top
    }

    private fun buildHeader(type: QType, count: Int, no: String): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_section_header)
            setPadding(dp(16), 0, dp(12), 0)
            isClickable = true
        }
        val title = TextView(context).apply {
            text = "$no、${type.label}"
            setTextColor(color(R.color.brand))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
        }
        val countText = TextView(context).apply {
            text = "$count 题"
            setTextColor(color(R.color.text_sub))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), 0, 0, 0)
        }
        val chevron = TextView(context).apply {
            text = "›"
            setTextColor(color(R.color.brand))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, 0, 0)
        }
        row.addView(title, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(countText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        row.addView(chevron, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        row.setOnClickListener { toggle(type) }
        chevrons[type] = chevron
        return row
    }

    private fun buildRow(indices: List<Int>): View {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        for (index in indices) {
            val cell = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
            }
            val circle = TextView(context).apply {
                text = (index + 1).toString()
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTypeface(typeface, Typeface.BOLD)
                isClickable = true
                isFocusable = true
                setOnClickListener { onPick?.invoke(index) }
            }
            cell.addView(circle, LinearLayout.LayoutParams(dp(CIRCLE), dp(CIRCLE)))
            row.addView(
                cell,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            )
            circles[index] = circle
        }
        // 最后一排不足 5 个时补空位，保持每列对齐
        repeat(COLUMNS - indices.size) {
            row.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        return row
    }

    private fun toggle(type: QType) {
        if (!collapsed.add(type)) collapsed.remove(type)
        applyCollapse()
    }

    private fun applyCollapse() {
        bodies.forEach { (type, body) ->
            body.visibility = if (type in collapsed) View.GONE else View.VISIBLE
            chevrons[type]?.rotation = if (type in collapsed) 0f else 90f
        }
    }

    private fun stateOf(s: Session, index: Int): CellState = when {
        s.isBrushed(index) -> CellState.BRUSHED
        // 交卷时未作答的题也算错，但答题卡上仍然显示“未作答”，跟图例一致
        !s.isAnswered(index) -> CellState.TODO
        s.judged[index] -> if (s.correct[index]) CellState.OK else CellState.WRONG
        else -> CellState.PENDING
    }

    private fun circleBackground(state: CellState, isCurrent: Boolean): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                when (state) {
                    CellState.OK -> color(R.color.ok)
                    CellState.WRONG -> color(R.color.wrong)
                    CellState.PENDING -> color(R.color.brand_soft)
                    CellState.BRUSHED -> color(R.color.cell_brushed)
                    CellState.TODO -> color(R.color.cell_todo)
                }
            )
            if (state == CellState.PENDING) setStroke(dp(1), color(R.color.brand))
            if (isCurrent) setStroke(dp(2), color(R.color.text))
        }

    private fun color(id: Int): Int = ContextCompat.getColor(context, id)

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v + 0.5f).toInt()

    private fun chineseNumber(n: Int): String =
        listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十").getOrElse(n - 1) { n.toString() }

    private companion object {
        const val COLUMNS = 5
        const val CIRCLE = 46
        const val ROW_HEIGHT = 54
    }
}