package com.shuanitou.quiz

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.shuanitou.quiz.databinding.DialogAnswerCardBinding
import com.shuanitou.quiz.databinding.FragmentQuizBinding

class QuizFragment : Fragment() {

    private var _binding: FragmentQuizBinding? = null
    private val b get() = _binding!!
    private val vm: QuizViewModel by activityViewModels()
    private var adapter: QuestionPagerAdapter? = null
    private var cardDialog: AlertDialog? = null

    /** 斩题过题动画：当前卡片缩小飞走 */
    private var sweepAnim: ValueAnimator? = null
    /** 新卡片弹入 */
    private var enterAnim: ValueAnimator? = null
    /** 正在飞走的是哪一页；不在过题时为 -1 */
    private var sweepingFrom = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                confirmExit()
            }
        })
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentQuizBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val session = vm.session
        if (session == null) {
            (activity as? MainActivity)?.backHome()
            return
        }
        val total = session.questions.size
        b.modeText.text = session.name.ifBlank { session.mode.label }
        b.progressBar.max = total
        // 交卷按钮现在常驻（刷题模式也能随时交卷）
        b.submitBtn.visibility = View.VISIBLE

        adapter = QuestionPagerAdapter(this, total)
        b.pager.adapter = adapter
        b.pager.offscreenPageLimit = 1
        (b.pager.getChildAt(0) as? RecyclerView)?.itemAnimator = null
        b.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                render(position)
            }
        })

        b.pager.isUserInputEnabled = true

        b.submitBtn.setOnClickListener { confirmSubmit() }
        b.cardBtn.setOnClickListener { showAnswerCard() }
        b.brushBtn.visibility = if (session.mode == Mode.PRACTICE) View.VISIBLE else View.GONE
        b.brushBtn.setOnClickListener { onBrushClick() }

        render(0)
    }

    private fun render(position: Int) {
        val session = vm.session ?: return
        val total = session.questions.size
        b.progressText.text = "第 ${position + 1} / $total 题"
        b.progressBar.progress = position + 1
        // 切回被斩过的题：把上一段过题动画留下的位移归零，红线只画在「斩」按钮上
        if (position != sweepingFrom) QuestionFragment.viewAt(position)?.let { resetPageTransform(it) }
        b.brushBtn.setBrushed(session.isBrushed(position), animate = false)
        refreshStatus()
    }

    fun refreshStatus() {
        val session = vm.session ?: return
        b.statusText.text = if (session.mode == Mode.PRACTICE) {
            val brushed = session.brushedCount()
            buildString {
                append("已答 ").append(session.answeredCount())
                    .append(" · 已答对 ").append(session.judgedCorrectCount())
                if (brushed > 0) append(" · 已斩 ").append(brushed)
            }
        } else {
            "已答 ${session.answeredCount()} / ${session.activeCount()}"
        }
        vm.syncCurrentRecord()
        cardDialog?.let { dlg ->
            dlg.findViewById<AnswerCardView>(R.id.answerCard)?.update(b.pager.currentItem)
        }
    }

    private fun showAnswerCard() {
        val session = vm.session ?: return
        val dlgView = DialogAnswerCardBinding.inflate(layoutInflater)
        dlgView.answerCard.bind(session, b.pager.currentItem)
        dlgView.answerCard.onPick = { pos ->
            b.pager.setCurrentItem(pos, false)
            cardDialog?.dismiss()
        }
        cardDialog = AlertDialog.Builder(requireContext())
            .setView(dlgView.root)
            .create()
            .also { dlg ->
                dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
                dlgView.cardCloseBtn.setOnClickListener { _ -> dlg.dismiss() }
                dlg.show()
                // 固定弹窗宽度：全部分区收起时内容变窄，wrap_content 会把卡片撑到贴边
                dlg.window?.setLayout(
                    resources.displayMetrics.widthPixels - dp(18),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                // 打开时把当前题所在分区滚到可见位置
                dlgView.cardScroll.post {
                    val top = (dlgView.answerCard.topOf(b.pager.currentItem) - dp(6)).coerceAtLeast(0)
                    dlgView.cardScroll.scrollTo(0, top)
                }
            }
    }

    // ---------- 斩 / 撤回 ----------

    /** 点「斩」：没斩过就斩掉并过题；已经是「已斩」就撤回 */
    private fun onBrushClick() {
        val session = vm.session ?: return
        val pos = b.pager.currentItem
        if (session.isBrushed(pos)) undoBrush(session, pos) else brushCurrent(session, pos)
    }

    /** 斩掉当前题：本地标记 → 按钮划上红线 → 卡片飞走 → 自动换下一题 */
    private fun brushCurrent(session: Session, pos: Int) {
        val q = session.questions.getOrNull(pos) ?: return
        session.brush(pos)
        vm.markBrushed(q.id)
        // 让当前卡片自己也切到“只读 + 题面划线”状态
        QuestionFragment.rebindAt(pos)
        b.brushBtn.setBrushed(true, animate = true)
        refreshStatus()

        val next = nextUnbrushed(session, pos)
        if (next == null) {
            Toast.makeText(requireContext(), "已经是最后一题，记得交卷", Toast.LENGTH_SHORT).show()
            return
        }
        sweepToNext(session, pos, next)
    }

    /** 再点一次「斩」＝撤回：停掉过题动画、恢复作答、恢复进新卷 */
    private fun undoBrush(session: Session, pos: Int) {
        val q = session.questions.getOrNull(pos) ?: return
        val page = QuestionFragment.viewAt(pos)
        // 可能是在卡片飞走途中点的撤回：让卡片顺着原路滑回原位
        val flying = sweepAnim?.isRunning == true
        cancelSweepAnims()

        session.unbrush(pos)
        vm.unmarkBrushed(q.id)
        QuestionFragment.rebindAt(pos)
        b.brushBtn.setBrushed(false, animate = true)
        refreshStatus()

        if (page != null) {
            if (flying) slideBack(page) else resetPageTransform(page)
        }
        Toast.makeText(requireContext(), "已撤回，这题恢复作答与计分", Toast.LENGTH_SHORT).show()
    }

    private fun nextUnbrushed(session: Session, from: Int): Int? {
        for (i in from + 1 until session.questions.size) {
            if (!session.isBrushed(i)) return i
        }
        return null
    }

    /**
     * 斩后的过题动画（参考百词斩）：当前题目卡片一边缩小一边飞向右上角，
     * 飞到角上立刻换成下一题，新题再轻轻弹入。
     */
    private fun sweepToNext(session: Session, from: Int, next: Int) {
        val page = QuestionFragment.viewAt(from)
        val w = b.pager.width.toFloat()
        val h = b.pager.height.toFloat()
        cancelSweepAnims()
        sweepingFrom = from

        if (page == null || w <= 0f || h <= 0f) {
            jumpToNext(session, next)
            return
        }
        resetPageTransform(page)

        // 视野中心 (0.5w, 0.5h) 出发，缩到右上角 (0.92w, 0.06h) 附近
        val dx = w * 0.42f
        val dy = -h * 0.44f
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 250L
            interpolator = AccelerateInterpolator(1.6f)
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                page.translationX = dx * t
                page.translationY = dy * t
                val scale = 1f - 0.86f * t
                page.scaleX = scale
                page.scaleY = scale
                page.rotation = 9f * t
                page.alpha = 1f - ((t - 0.5f) / 0.5f).coerceIn(0f, 1f)
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (cancelled) return
                    resetPageTransform(page)
                    if (!isAdded || sweepAnim !== animation) return
                    val now = vm.session ?: return
                    if (now !== session || b.pager.currentItem != from) return
                    jumpToNext(session, next)
                }
            })
        }
        sweepAnim = anim
        anim.start()
    }

    /** 立刻换成下一题（不做 ViewPager 自己的平滑滚动），再让新卡片弹入 */
    private fun jumpToNext(session: Session, next: Int) {
        clearSweepFlags()
        if (!isAdded || vm.session !== session) return
        b.pager.setCurrentItem(next, false)
        b.pager.post { sweepIn(next) }
    }

    /** 下一题弹入：从略小、略偏下的位置淡入放大 */
    private fun sweepIn(pos: Int, retry: Int = 2) {
        if (!isAdded) return
        val page = QuestionFragment.viewAt(pos)
        if (page == null) {
            if (retry > 0) b.pager.post { sweepIn(pos, retry - 1) }
            return
        }
        val h = b.pager.height.toFloat().coerceAtLeast(1f)
        enterAnim?.cancel()
        val startY = h * 0.025f
        page.translationY = startY
        page.scaleX = 0.94f
        page.scaleY = 0.94f
        page.alpha = 0f

        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220L
            interpolator = DecelerateInterpolator(1.7f)
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                page.alpha = t
                val scale = 0.94f + 0.06f * t
                page.scaleX = scale
                page.scaleY = scale
                page.translationY = startY * (1f - t)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = resetPageTransform(page)
                override fun onAnimationCancel(animation: Animator) = resetPageTransform(page)
            })
        }
        enterAnim = anim
        anim.start()
    }

    /** 撤回时卡片还在半路：顺着原路滑回原位 */
    private fun slideBack(page: View) {
        val sx = page.translationX
        val sy = page.translationY
        val ss = page.scaleX
        val sr = page.rotation
        val sa = page.alpha
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 170L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                page.translationX = sx * (1f - t)
                page.translationY = sy * (1f - t)
                page.scaleX = ss + (1f - ss) * t
                page.scaleY = ss + (1f - ss) * t
                page.rotation = sr * (1f - t)
                page.alpha = sa + (1f - sa) * t
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = resetPageTransform(page)
                override fun onAnimationCancel(animation: Animator) = resetPageTransform(page)
            })
        }
        enterAnim?.cancel()
        enterAnim = anim
        anim.start()
    }

    private fun resetPageTransform(page: View) {
        page.translationX = 0f
        page.translationY = 0f
        page.scaleX = 1f
        page.scaleY = 1f
        page.rotation = 0f
        page.alpha = 1f
    }

    private fun cancelSweepAnims() {
        sweepAnim?.cancel()
        sweepAnim = null
        enterAnim?.cancel()
        enterAnim = null
        clearSweepFlags()
    }

    private fun clearSweepFlags() {
        sweepingFrom = -1
        sweepAnim = null
    }

    private fun confirmSubmit() {
        val session = vm.session ?: return
        val unanswered = (session.activeCount() - session.answeredCount()).coerceAtLeast(0)
        val message = if (unanswered > 0) "还有 $unanswered 题没作答，未作答按错处理，确定交卷吗？" else "交卷后统一出分，确定交卷吗？"
        AlertDialog.Builder(requireContext())
            .setTitle("交卷")
            .setMessage(message)
            .setNegativeButton("再检查一下", null)
            .setPositiveButton("交卷") { _, _ ->
                vm.submit()
                (activity as? MainActivity)?.openResult()
            }
            .show()
            .also { it.window?.setWindowAnimations(0) }
    }

    private fun confirmExit() {
        val session = vm.session
        if (session == null) {
            (activity as? MainActivity)?.backHome()
            return
        }
        AlertDialog.Builder(requireContext())
            .setTitle("退出")
            .setMessage(if (session.mode == Mode.EXAM) "本次试卷还没交卷，退出后作废哦。" else "本次刷题进度会丢掉哦。")
            .setNegativeButton("继续做题", null)
            .setPositiveButton("退出") { _, _ ->
                vm.clearSession()
                (activity as? MainActivity)?.backHome()
            }
            .show()
            .also { it.window?.setWindowAnimations(0) }
    }

    override fun onDestroyView() {
        cancelSweepAnims()
        cardDialog?.dismiss()
        cardDialog = null
        adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v + 0.5f).toInt()
}

class QuestionPagerAdapter(fragment: Fragment, private val count: Int) :
    androidx.viewpager2.adapter.FragmentStateAdapter(fragment) {

    override fun getItemCount(): Int = count

    override fun createFragment(position: Int): Fragment = QuestionFragment.newInstance(position)
}