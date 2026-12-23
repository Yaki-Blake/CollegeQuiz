package com.shuanitou.quiz

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/** 限制最高高度的 ScrollView：答题卡弹窗里内容再长也不会顶掉底部按钮 */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    /** 屏幕高度的占比 */
    var maxHeightRatio: Float = 0.62f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cap = (resources.displayMetrics.heightPixels * maxHeightRatio).toInt()
        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST)
        )
    }
}