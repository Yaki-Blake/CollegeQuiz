package com.shuanitou.quiz

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.AttributeSet
import android.view.Gravity
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import kotlin.math.sin

/**
 * 答题页左下角的「斩」按钮。
 *
 * 斩掉当前题后，红线只划在这颗按钮上（不再盖住整页题目），按钮显示「已斩 / 再点撤回」；
 * 再点一次就是撤回，按钮恢复成「斩」。动画由 [setBrushed] 驱动。
 */
class BrushButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.buttonStyle
) : AppCompatButton(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density

    var isStruck: Boolean = false
        private set

    /** 0 = 没划线，1 = 红线划满整个按钮 */
    private var slashProgress = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private var slashAnim: ValueAnimator? = null
    private var chopAnim: ValueAnimator? = null

    private val slashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wrong)
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
        alpha = 235
    }

    /** 主红线下面贴一条更细的浅红线，像刀锋扫过的毛边 */
    private val slashEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.wrong)
        strokeWidth = 1.2f * density
        strokeCap = Paint.Cap.ROUND
        alpha = 110
    }

    init {
        gravity = Gravity.CENTER
        includeFontPadding = false
        setLineSpacing(0f, 0.95f)
    }

    /**
     * 切到「已斩」或「斩」的状态。
     * animate=true 时红线会扫过按钮（斩）或收回去（撤回），并带一下按压感。
     */
    fun setBrushed(brushed: Boolean, animate: Boolean) {
        val changed = isStruck != brushed
        isStruck = brushed
        applyLabel()

        slashAnim?.cancel()
        slashAnim = null
        val target = if (brushed) 1f else 0f

        if (!animate) {
            chopAnim?.cancel()
            chopAnim = null
            scaleX = 1f
            scaleY = 1f
            slashProgress = target
            return
        }
        if (brushed) chop()
        if (changed || slashProgress != target) {
            slashAnim = ValueAnimator.ofFloat(slashProgress, target).apply {
                duration = if (brushed) 180L else 120L
                interpolator = DecelerateInterpolator()
                addUpdateListener { slashProgress = it.animatedValue as Float }
                start()
            }
        }
    }

    private fun applyLabel() {
        if (!isStruck) {
            text = "斩"
            setTextColor(ContextCompat.getColor(context, R.color.brand))
            return
        }
        val label = "已斩\n再点撤回"
        val hintStart = label.indexOf('\n') + 1
        val s = SpannableString(label)
        s.setSpan(RelativeSizeSpan(0.7f), hintStart, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(context, R.color.text_sub)),
            hintStart, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        text = s
        setTextColor(ContextCompat.getColor(context, R.color.wrong))
    }

    /** 斩的一下：按钮轻轻往下一沉再弹回 */
    private fun chop() {
        chopAnim?.cancel()
        chopAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 190L
            interpolator = DecelerateInterpolator()
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                val s = 1f - 0.07f * sin(Math.PI * t).toFloat()
                scaleX = s
                scaleY = s
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    scaleX = 1f
                    scaleY = 1f
                }
            })
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (slashProgress <= 0f || width == 0 || height == 0) return
        val x0 = width * 0.10f
        val y0 = height * 0.24f
        val x1 = width * 0.90f
        val y1 = height * 0.78f
        val ex = x0 + (x1 - x0) * slashProgress
        val ey = y0 + (y1 - y0) * slashProgress
        canvas.drawLine(x0, y0, ex, ey, slashPaint)
        canvas.drawLine(
            x0 + 1.5f * density, y0 + 2.4f * density,
            ex + 1.5f * density, ey + 2.4f * density,
            slashEdgePaint
        )
    }

    override fun onDetachedFromWindow() {
        slashAnim?.cancel()
        slashAnim = null
        chopAnim?.cancel()
        chopAnim = null
        super.onDetachedFromWindow()
    }
}