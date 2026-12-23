package com.shuanitou.quiz

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.shuanitou.quiz.databinding.FragmentHomeBinding
import com.shuanitou.quiz.databinding.ItemHistoryBinding

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val b get() = _binding!!
    private val vm: QuizViewModel by activityViewModels()
    private var showBankPanel = false
    private var openHistoryRow: SwipeRevealLayout? = null

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFrom(uri)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        render()
        b.examBtn.setOnClickListener { (activity as MainActivity).openSetup(Mode.EXAM) }
        b.practiceBtn.setOnClickListener { (activity as MainActivity).openSetup(Mode.PRACTICE) }
        b.wrongBookBtn.setOnClickListener { (activity as? MainActivity)?.openWrongBook() }
        b.brushedBookBtn.setOnClickListener { (activity as? MainActivity)?.openBrushedBook() }
        b.importBtn.setOnClickListener { picker.launch(arrayOf("*/*")) }
        b.resetBtn.setOnClickListener { confirmReset() }
        b.tabCumulative.setOnClickListener { switchPanel(false) }
        b.tabBank.setOnClickListener { switchPanel(true) }
        switchPanel(showBankPanel)
    }

    /** 鸳鸯面板切换：累计在左默认，题库在右；两个面板都保留位置，切换不推按钮 */
    private fun switchPanel(bank: Boolean) {
        showBankPanel = bank
        b.panelCumulative.visibility = if (bank) View.INVISIBLE else View.VISIBLE
        b.panelBank.visibility = if (bank) View.VISIBLE else View.INVISIBLE
        b.tabCumulative.setBackgroundResource(
            if (bank) R.drawable.bg_tab_normal else R.drawable.bg_tab_selected
        )
        b.tabBank.setBackgroundResource(
            if (bank) R.drawable.bg_tab_selected else R.drawable.bg_tab_normal
        )
        val sel = ContextCompat.getColor(requireContext(), R.color.white)
        val norm = ContextCompat.getColor(requireContext(), R.color.brand)
        b.tabCumulative.setTextColor(if (bank) norm else sel)
        b.tabBank.setTextColor(if (bank) sel else norm)
    }

    private fun render() {
        renderSubjects()
        val err = vm.loadError
        if (err != null) {
            b.bankTitle.text = "题库读取失败"
            b.bankInfo.text = err
            b.homeSubtitle.text = "题库"
        } else if (vm.imported) {
            b.bankTitle.text = "导入题库 · 已导入"
            b.bankInfo.text = vm.bankSummary()
            b.homeSubtitle.text = "导入题库 · ${vm.bank.size} 题"
        } else {
            val subjectName = vm.activeSubjectName()
            b.bankTitle.text = "${subjectName}题库"
            b.bankInfo.text = vm.bankSummary()
            b.homeSubtitle.text = "$subjectName · ${vm.bank.size} 题"
        }
        b.resetBtn.isEnabled = vm.imported
        b.resetBtn.alpha = if (vm.imported) 1f else 0.45f
        b.cumulativeInfo.text = vm.cumulativeSummary()
        val wrong = vm.wrongCount()
        b.wrongBookBtn.text = "错题本 · $wrong 道"
        b.brushedBookBtn.text = "斩题本 · ${vm.brushedCount()} 道"
        renderHistory()
    }

    /** 题库面板顶部的科目切换：三套内置题库按钮，选中亮绿白字、其余浅绿品牌字；导入题库时隐藏 */
    private fun renderSubjects() {
        b.subjectRow.removeAllViews()
        if (vm.imported) {
            b.subjectRow.visibility = View.GONE
            return
        }
        b.subjectRow.visibility = View.VISIBLE
        val ctx = requireContext()
        val sel = ContextCompat.getColor(ctx, R.color.white)
        val norm = ContextCompat.getColor(ctx, R.color.brand)
        val density = resources.displayMetrics.density
        val height = (40 * density).toInt()
        val gap = (6 * density).toInt()
        Bank.SUBJECTS.forEachIndexed { index, subject ->
            val active = subject.key == vm.activeSubjectKey
            val tab = TextView(ctx)
            tab.text = subject.name
            tab.textSize = 13f
            tab.gravity = Gravity.CENTER
            tab.setTypeface(null, Typeface.BOLD)
            tab.layoutParams = LinearLayout.LayoutParams(0, height, 1f).also {
                if (index > 0) it.leftMargin = gap
            }
            tab.setBackgroundResource(if (active) R.drawable.bg_tab_selected else R.drawable.bg_tab_normal)
            tab.setTextColor(if (active) sel else norm)
            tab.setOnClickListener {
                if (subject.key != vm.activeSubjectKey) {
                    vm.selectSubject(subject.key)
                    render()
                }
            }
            b.subjectRow.addView(tab)
        }
    }

    /** 历史卷列表：置顶优先，其余按创建顺序向下堆叠；左滑露出操作按钮 */
    private fun renderHistory() {
        openHistoryRow?.closeImmediately()
        openHistoryRow = null
        b.historyContainer.removeAllViews()
        val list = vm.history.withIndex().sortedWith(
            compareBy<IndexedValue<HistoryStore.Record>> { !it.value.pinned }
                .thenBy { it.index }
        ).map { it.value }
        b.historySectionTitle.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        for (rec in list) {
            val row = ItemHistoryBinding.inflate(layoutInflater, b.historyContainer, false)
            row.historyName.text = rec.name
            row.historyMeta.text = buildString {
                append(if (rec.mode == Mode.EXAM) "考试" else "刷题")
                append(" · ").append(rec.total).append(" 题")
                if (rec.submitted) {
                    append(" · ").append(rec.correct).append("/").append(rec.total)
                } else if (rec.answered > 0) {
                    append(" · 进行中 ").append(rec.answered).append("/").append(rec.total)
                }
            }
            row.pinMark.visibility = if (rec.pinned) View.VISIBLE else View.GONE
            row.actionPin.text = if (rec.pinned) "取消置顶" else "置顶"

            row.actionPin.setOnClickListener {
                vm.togglePin(rec.name)
                val pinned = vm.history.firstOrNull { it.name == rec.name }?.pinned == true
                refreshHistory()
                toast(if (pinned) "已置顶 ${rec.name}" else "已取消置顶 ${rec.name}")
            }
            row.actionDelete.setOnClickListener { confirmDelete(rec) }
            row.actionReset.setOnClickListener {
                vm.resetRecord(rec.name)
                refreshHistory()
                toast("已重置 ${rec.name} 的做题状态")
            }

            row.root.onRevealChanged = { open ->
                if (open) {
                    if (openHistoryRow !== row.root) openHistoryRow?.close()
                    openHistoryRow = row.root
                } else if (openHistoryRow === row.root) {
                    openHistoryRow = null
                }
            }
            b.historyContainer.addView(row.root)
        }
    }

    private fun refreshHistory() {
        b.cumulativeInfo.text = vm.cumulativeSummary()
        renderHistory()
    }

    private fun confirmDelete(rec: HistoryStore.Record) {
        AlertDialog.Builder(requireContext())
            .setTitle("删除答题记录")
            .setMessage("删除「${rec.name}」这条答题记录？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                vm.deleteRecord(rec.name)
                refreshHistory()
                toast("已删除 ${rec.name}")
            }
            .show()
            .also { it.window?.setWindowAnimations(0) }
    }

    private fun importFrom(uri: android.net.Uri) {
        toast("正在导入题库…")
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { Bank.import(appContext, uri) }
                vm.applyImported(list)
                render()
                toast("导入成功，共 ${list.size} 题（刷题标记已清空）")
            } catch (t: Throwable) {
                toast("导入失败：${t.message ?: "文件格式不对"}")
            }
        }
    }

    private fun confirmReset() {
        val subjectName = vm.activeSubjectName()
        if (!vm.imported) {
            toast("当前已经是内置${subjectName}题库")
            return
        }
        AlertDialog.Builder(requireContext())
            .setTitle("恢复内置题库")
            .setMessage("将删除导入的题库文件，改用内置${subjectName}题库，刷题标记也会清空。")
            .setNegativeButton("取消", null)
            .setPositiveButton("恢复") { _, _ ->
                vm.resetBank()
                render()
                toast("已恢复内置${vm.activeSubjectName()}题库：${vm.bank.size} 题")
            }
            .show()
            .also { it.window?.setWindowAnimations(0) }
    }

    private fun toast(msg: String) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
