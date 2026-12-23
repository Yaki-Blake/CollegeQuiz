package com.shuanitou.quiz

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.shuanitou.quiz.databinding.FragmentResultBinding

class ResultFragment : Fragment() {

    private var _binding: FragmentResultBinding? = null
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
        _binding = FragmentResultBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val session = vm.lastSession ?: run {
            (activity as? MainActivity)?.backHome()
            return
        }
        val total = session.activeCount()
        val correct = session.correctCount()
        b.scoreText.text = "得分 $correct"
        b.totalText.text = "总分 $total"
        b.rateText.text = "得分率 ${session.scorePercent()}%"
        val namePrefix = if (session.name.isNotBlank()) "第 ${session.name} 次 · " else ""
        val brushedSuffix = if (session.brushedCount() > 0) "（已斩 ${session.brushedCount()} 题）" else ""
        b.scoreSub.text = "${namePrefix}${session.mode.label} · 计分 $total 题$brushedSuffix"

        b.answerCardTitle.text = "答题卡"
        b.answerCardSub.text = if (session.brushedCount() > 0) {
            "共 ${session.questions.size} 题 · 已斩 ${session.brushedCount()} 题"
        } else {
            "共 ${session.questions.size} 题"
        }
        b.answerCard.bind(session, -1)
        b.answerCard.onPick = { index ->
            (activity as? MainActivity)?.openQuestionDetail(QuestionDetailFragment.forSession(index))
        }

        b.againBtn.text = if (session.mode == Mode.EXAM) "再来一套" else "继续刷题"
        b.againBtn.setOnClickListener { (activity as? MainActivity)?.openSetup(session.mode) }
        b.homeBtn.setOnClickListener { (activity as? MainActivity)?.backHome() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}