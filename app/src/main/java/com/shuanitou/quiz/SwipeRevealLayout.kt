package com.shuanitou.quiz

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * 答题记录滑块。
 *
 * 记录卡片和右侧三个操作按钮不是两层叠在一起，而是同一条滑轨上的前后两段：
 * 卡片在左，操作区在右，两者始终并排，滑到哪里都保持相连，不会互相穿透。
 *
 * 只拦截横向手势，竖向滑动仍然交给外层 ScrollView；松手时按速度或
 * 30% 行程判断开合，并做 150ms 的减速吸附。
 */
class SwipeRevealLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var content: View? = null
    private var actions: View? = null
    private val density = resources.displayMetrics.density
    private val touchSlop = (ViewConfiguration.get(context).scaledTouchSlop * 0.75f)
        .toInt().coerceAtLeast((4 * density).toInt())
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity

    private var downX = 0f
    private var downY = 0f
    private var startOffset = 0f
    private var offset = 0f
    private var dragging = false
    private var revealed = false
    private var disallowedParent = false

    private var velocityTracker: VelocityTracker? = null
    private var animator: ValueAnimator? = null

    /** 打开 / 收起时通知首页，用来保证同时只展开一行 */
    var onRevealChanged: ((Boolean) -> Unit)? = null

    val isRevealed: Boolean get() = revealed

    override fun onFinishInflate() {
        super.onFinishInflate()
        content = findViewById(R.id.historyCard)
        actions = findViewById(R.id.historyActions)
        applyOffset(0f)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(heightMeasureSpec)
        } else {
            (72 * density).toInt()
        }
        val actionWidth = actions?.layoutParams?.width?.takeIf { it > 0 }
            ?: (220 * density).toInt()
        content?.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
        actions?.measure(
            MeasureSpec.makeMeasureSpec(actionWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val width = right - left
        val height = bottom - top
        val actionWidth = actions?.measuredWidth ?: 0
        content?.layout(0, 0, width, height)
        // 操作区紧贴卡片右边缘；收起时整体停在屏幕外，靠父容器裁剪
        actions?.layout(width, 0, width + actionWidth, height)
        applyOffset(if (revealed) -revealWidth() else offset)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyOffset(if (revealed) -revealWidth() else offset)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.cancel()
                downX = ev.x
                downY = ev.y
                startOffset = offset
                dragging = false
                // 先替外层 ScrollView 挡一下，避免稍微带点竖向偏移就被它抢走；
                // 确认是竖向滚动后再把拦截权还回去。
                parent?.requestDisallowInterceptTouchEvent(true)
                disallowedParent = true
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(ev) }
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                if (!dragging) {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                        disallowedParent = false
                    }
                    // 允许带一点斜向的滑动，避免必须完全水平才生效
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 0.65f) {
                        if (dx < 0f || startOffset < 0f) {
                            dragging = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                            disallowedParent = true
                            return true
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                releaseTracker()
                releaseParent()
                dragging = false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                animator?.cancel()
                downX = ev.x
                downY = ev.y
                startOffset = offset
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(true)
                disallowedParent = true
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(ev) }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                if (!dragging) {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                        disallowedParent = false
                    }
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 0.65f) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        disallowedParent = true
                    }
                }
                if (dragging) {
                    applyOffset((startOffset + ev.x - downX).coerceIn(-revealWidth(), 0f))
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                velocityTracker?.addMovement(ev)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                if (dragging) settle(vx)
                releaseTracker()
                releaseParent()
                dragging = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) settle(0f)
                releaseTracker()
                releaseParent()
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun releaseTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun releaseParent() {
        if (disallowedParent) {
            parent?.requestDisallowInterceptTouchEvent(false)
            disallowedParent = false
        }
    }

    private fun revealWidth(): Float = (actions?.measuredWidth ?: 0).toFloat()

    private fun applyOffset(value: Float) {
        val clamped = value.coerceIn(-revealWidth(), 0f)
        offset = clamped
        content?.translationX = clamped
        actions?.translationX = clamped
    }

    private fun settle(velocityX: Float) {
        val max = revealWidth()
        if (max <= 0f) {
            close()
            return
        }
        val open = when {
            velocityX < -minFlingVelocity -> true
            velocityX > minFlingVelocity -> false
            else -> -offset >= max * 0.30f
        }
        val target = if (open) -max else 0f
        setRevealed(open)
        animator?.cancel()
        if (offset == target) return
        animator = ValueAnimator.ofFloat(offset, target).apply {
            duration = 150L
            interpolator = DecelerateInterpolator()
            addUpdateListener { applyOffset(it.animatedValue as Float) }
            start()
        }
    }

    private fun setRevealed(open: Boolean) {
        if (revealed == open) return
        revealed = open
        onRevealChanged?.invoke(open)
    }

    fun close() {
        close(animate = true)
    }

    /**
     * 收起当前记录。
     * 不传 animate = false 时走 150ms 动画，用于“展开另一条记录”时让前一条滑回去；
     * 列表重绘/删除时用 closeImmediately()，避免无意义的动画。
     */
    fun close(animate: Boolean) {
        animator?.cancel()
        animator = null
        setRevealed(false)
        if (!animate) {
            applyOffset(0f)
            return
        }
        if (offset == 0f) return
        animator = ValueAnimator.ofFloat(offset, 0f).apply {
            duration = 150L
            interpolator = DecelerateInterpolator()
            addUpdateListener { applyOffset(it.animatedValue as Float) }
            start()
        }
    }

    fun closeImmediately() {
        close(animate = false)
    }
}
