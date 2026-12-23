package com.shuanitou.quiz

import android.graphics.Paint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.shuanitou.quiz.databinding.FragmentBrushedBookBinding
import com.shuanitou.quiz.databinding.ItemWrongQuestionBinding

/** 斩题本：列所有被「斩」掉的题，这些题不再进入新卷，点开还能看答案 */
class BrushedBookFragment : Fragment() {

    private var _binding: FragmentBrushedBookBinding? = null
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
        _binding = FragmentBrushedBookBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.backBtn.setOnClickListener { (activity as? MainActivity)?.backHome() }
        b.goPracticeBtn.setOnClickListener { (activity as? MainActivity)?.openSetup(Mode.PRACTICE) }
        render()
    }

    private fun render() {
        val items = vm.brushedQuestions()
        val empty = items.isEmpty()
        b.cutList.visibility = if (empty) View.GONE else View.VISIBLE
        b.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) return

        b.cutList.layoutManager = LinearLayoutManager(requireContext())
        b.cutList.itemAnimator = null
        b.cutList.adapter = CutAdapter(
            items,
            { id -> vm.statOf(id) },
            { q -> (activity as? MainActivity)?.openQuestionDetail(QuestionDetailFragment.forBrushed(q.id)) },
            { q ->
                vm.unmarkBrushed(q.id)
                render()
            }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

private class CutAdapter(
    private val items: List<Question>,
    private val statOf: (Int) -> QuestionStatsStore.Stat?,
    private val onClick: (Question) -> Unit,
    private val onRestore: (Question) -> Unit
) : RecyclerView.Adapter<CutAdapter.Holder>() {

    class Holder(val b: ItemWrongQuestionBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val b = ItemWrongQuestionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(b)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val q = items[position]
        val stat = statOf(q.id)
        holder.b.typeBadge.text = q.type.label
        holder.b.rateText.text = "已斩"
        holder.b.rateText.setTextColor(ContextCompat.getColor(holder.b.root.context, R.color.wrong))
        holder.b.questionText.text = q.question
        holder.b.questionText.setTextColor(ContextCompat.getColor(holder.b.root.context, R.color.text_sub))
        holder.b.questionText.paintFlags =
            holder.b.questionText.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        holder.b.wrongRateBar.visibility = View.GONE
        holder.b.statText.text = if (stat != null && stat.wrongs > 0) {
            "不再进入新卷 · 曾答错 ${stat.wrongs} 次"
        } else {
            "不再进入新卷"
        }
        holder.b.restoreBtn.visibility = View.VISIBLE
        holder.b.restoreBtn.setOnClickListener { onRestore(q) }
        holder.b.root.setOnClickListener { onClick(q) }
    }
}