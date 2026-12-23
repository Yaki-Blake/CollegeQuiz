package com.shuanitou.quiz

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.shuanitou.quiz.databinding.FragmentWrongBookBinding
import com.shuanitou.quiz.databinding.ItemWrongQuestionBinding

/** 错题本：只列答错过的题，每行显示错误率和错误次数 */
class WrongBookFragment : Fragment() {

    private var _binding: FragmentWrongBookBinding? = null
    private val b get() = _binding!!
    private val vm: QuizViewModel by activityViewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                (activity as? MainActivity)?.backHome()
            }
        })
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWrongBookBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.backBtn.setOnClickListener { (activity as? MainActivity)?.backHome() }
        b.goPracticeBtn.setOnClickListener { (activity as? MainActivity)?.openSetup(Mode.PRACTICE) }
        render()
    }

    private fun render() {
        val items = vm.wrongQuestions()
        val empty = items.isEmpty()
        b.summaryCard.visibility = if (empty) View.GONE else View.VISIBLE
        b.wrongList.visibility = if (empty) View.GONE else View.VISIBLE
        b.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) return

        val attempts = items.sumOf { it.second.attempts }
        val wrongs = items.sumOf { it.second.wrongs }
        val rate = if (attempts <= 0) 0 else Math.round(wrongs * 100f / attempts)
        b.wrongSummaryTitle.text = "错题 ${items.size} 道"
        b.wrongSummarySub.text = "累计作答 $attempts 次 · 答错 $wrongs 次 · 错误率 $rate%"

        b.wrongList.layoutManager = LinearLayoutManager(requireContext())
        b.wrongList.itemAnimator = null
        b.wrongList.adapter = WrongAdapter(items) { q ->
            (activity as? MainActivity)?.openQuestionDetail(QuestionDetailFragment.forBank(q.id))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

private class WrongAdapter(
    private val items: List<Pair<Question, QuestionStatsStore.Stat>>,
    private val onClick: (Question) -> Unit
) : RecyclerView.Adapter<WrongAdapter.Holder>() {

    class Holder(val b: ItemWrongQuestionBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val b = ItemWrongQuestionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(b)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val (q, stat) = items[position]
        holder.b.typeBadge.text = q.type.label
        holder.b.rateText.text = "错误率 ${stat.errorRate}%"
        holder.b.questionText.text = q.question
        holder.b.wrongRateBar.progress = stat.errorRate
        holder.b.statText.text = "错 ${stat.wrongs} 次 · 共答 ${stat.attempts} 次"
        holder.b.root.setOnClickListener { onClick(q) }
    }
}