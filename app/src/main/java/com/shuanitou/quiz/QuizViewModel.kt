package com.shuanitou.quiz

import android.app.Application
import androidx.lifecycle.AndroidViewModel

enum class Mode(val label: String) {
    EXAM("模拟考试"),
    PRACTICE("刷题")
}

/** 一次作答的全部状态，答案按题号下标保存；被刷掉的题保留已获积分、也不再出现在新卷 */
class Session(val mode: Mode, val questions: List<Question>, val name: String = "") {
    val chosen = arrayOfNulls<String>(questions.size)
    val judged = BooleanArray(questions.size)
    val correct = BooleanArray(questions.size)

    /** 某题第一次判分时回调（下标, 是否正确），重复判分不重复回调 */
    var onFirstJudge: ((Int, Boolean) -> Unit)? = null

    /** 一次批量判分（交卷）结束后回调，便于统计层只落一次盘 */
    var onJudgeAllDone: (() -> Unit)? = null

    private var judgingAll = false
    val isJudgingAll: Boolean get() = judgingAll

    /** 本卷里被刷掉的题（下标） */
    private val brushed = HashSet<Int>()

    fun isBrushed(i: Int): Boolean = i in brushed
    fun brushedCount(): Int = brushed.size

    /** 刷掉一题：只标记为不再进入新卷；保留已作答/已判分状态，已获得的积分继续计入 */
    fun brush(i: Int) {
        if (i !in questions.indices) return
        brushed.add(i)
    }

    /** 撤回斩题：恢复计分，重新进新卷 */
    fun unbrush(i: Int) {
        brushed.remove(i)
    }

    /** 计入成绩：没被刷掉的题都计入；被刷掉的题只有刷之前已判分才计入 */
    fun isScored(i: Int): Boolean = !isBrushed(i) || judged[i]
    fun scoredCount(): Int = questions.indices.count { isScored(it) }
    fun activeCount(): Int = scoredCount()

    fun isAnswered(i: Int): Boolean = !chosen[i].isNullOrBlank()
    fun answeredCount(): Int = questions.indices.count { isAnswered(it) }
    fun judgedCorrectCount(): Int = correctCount()

    fun setChosen(i: Int, value: String?) {
        chosen[i] = value
    }

    /** 判一道题（刷题模式即时用）；只有第一次判分才计入错题统计 */
    fun judgeOne(i: Int): Boolean {
        val first = !judged[i]
        correct[i] = Grading.judge(questions[i], chosen[i])
        judged[i] = true
        if (first) onFirstJudge?.invoke(i, correct[i])
        return correct[i]
    }

    /** 清空本卷所有作答，但保留本卷里已斩掉的题 */
    fun resetAnswers() {
        chosen.fill(null)
        judged.fill(false)
        correct.fill(false)
    }

    /** 交卷：全部未刷掉的题统一判掉，未作答记错 */
    fun judgeAll() {
        judgingAll = true
        try {
            for (i in questions.indices) if (!isBrushed(i)) judgeOne(i)
        } finally {
            judgingAll = false
        }
        onJudgeAllDone?.invoke()
    }

    fun reset(i: Int) {
        chosen[i] = null
        judged[i] = false
        correct[i] = false
    }

    fun scorePercent(): Int {
        val scored = scoredCount()
        return if (scored <= 0) 0 else (correctCount() * 100.0 / scored).toInt()
    }

    fun correctCount(): Int = questions.indices.count { isScored(it) && correct[it] }
}

class QuizViewModel(app: Application) : AndroidViewModel(app) {
    var bank: List<Question> = emptyList()
        private set
    var loadError: String? = null
        private set
    var imported: Boolean = false
        private set

    /** 当前选中的内置题库（导入题库时仍是上次选中的科目，恢复时回到它） */
    var activeSubjectKey: String = Bank.activeSubject(app).key
        private set
    var session: Session? = null
        private set
    var lastSession: Session? = null
        private set

    /** 本地题库里被刷掉的题 id，新组卷一律跳过 */
    var brushed: Set<Int> = emptySet()
        private set

    /** 每题累计作答/答错次数，错题本用；按题库 id 记 */
    var questionStats: Map<Int, QuestionStatsStore.Stat> = emptyMap()
        private set

    /** 历史卷子：每次开始一组（刷题/考试）记一条，用于首页列表与累计统计 */
    var history: List<HistoryStore.Record> = emptyList()
        private set

    init {
        refresh()
        brushed = BrushedStore.load(getApplication())
        questionStats = QuestionStatsStore.load(getApplication())
        history = HistoryStore.load(getApplication())
    }

    fun refresh() {
        activeSubjectKey = Bank.activeSubject(getApplication()).key
        try {
            bank = Bank.load(getApplication())
            imported = Bank.isImported(getApplication())
            loadError = null
        } catch (t: Throwable) {
            bank = emptyList()
            loadError = t.message ?: "题库读取失败"
        }
    }

    fun activeSubjectName(): String = Bank.nameOf(activeSubjectKey)

    /** 切换内置题库（导入状态下不可切）；三套题 id 各自错开，刷题标记/错题统计互不干扰 */
    fun selectSubject(key: String) {
        if (imported || key == activeSubjectKey) return
        Bank.setActiveSubject(getApplication(), key)
        activeSubjectKey = key
        refresh()
    }

    /** 导入新题库：旧标记是按 id 记的，换库后一律清空 */
    fun applyImported(list: List<Question>) {
        BrushedStore.clear(getApplication())
        brushed = emptySet()
        QuestionStatsStore.clear(getApplication())
        questionStats = emptyMap()
        bank = list
        imported = true
        loadError = null
    }

    fun resetBank() {
        Bank.reset(getApplication())
        BrushedStore.clear(getApplication())
        brushed = emptySet()
        QuestionStatsStore.clear(getApplication())
        questionStats = emptyMap()
        refresh()
    }

    /** 刷掉一题：写进本地，以后的新卷不再抽到 */
    fun markBrushed(id: Int) {
        BrushedStore.add(getApplication(), id)
        brushed = brushed + id
    }

    /** 取消斩掉：从本地标记移除，以后的新卷会重新抽到 */
    fun unmarkBrushed(id: Int) {
        BrushedStore.remove(getApplication(), id)
        brushed = brushed - id
    }

    fun totalCountOf(type: QType): Int = bank.count { it.type == type }

    /** 可用题量（已排除刷掉的题），组卷页显示用 */
    fun countOf(type: QType): Int = bank.count { it.type == type && it.id !in brushed }

    fun availableFor(types: Set<QType>): Int =
        bank.count { it.type in types && it.id !in brushed }

    fun brushedCount(): Int = bank.count { it.id in brushed }

    /** 自动命名：第1个数=总答题轮次（每次+1），第2个数=该模式累计次数 */
    private fun nextName(mode: Mode): String {
        // 删除历史后不能再用 history.size+1，否则可能与已有卷名撞车；
        // 取已有最大轮次 +1，保证新卷名永远唯一。
        val maxRound = history.mapNotNull {
            it.name.substringBefore('-').toIntOrNull()
        }.maxOrNull() ?: 0
        val totalRound = maxRound + 1
        val modeSeq = history.count { it.mode == mode } + 1
        return "$totalRound-$modeSeq"
    }

    /** 方式一：定总题数，从所选题型里随机抓 */
    fun startSession(mode: Mode, types: Set<QType>, count: Int): Session? {
        val pool = bank.filter { it.type in types && it.id !in brushed }
        if (pool.isEmpty()) return null
        val take = count.coerceIn(1, pool.size)
        return begin(mode, pool.shuffled().take(take))
    }

    /** 方式二：按题型分别定量，每种题型各自随机抽 */
    fun startSession(mode: Mode, quota: Map<QType, Int>): Session? {
        val picked = ArrayList<Question>()
        for (type in QType.entries) {
            val want = quota[type] ?: 0
            if (want <= 0) continue
            val pool = bank.filter { it.type == type && it.id !in brushed }
            picked.addAll(pool.shuffled().take(want.coerceAtMost(pool.size)))
        }
        if (picked.isEmpty()) return null
        return begin(mode, picked)
    }

    private fun begin(mode: Mode, picked: List<Question>): Session {
        val name = nextName(mode)
        // 题目按题型分区排好（单选→多选→判断→填空→简答），组内保持随机：
        // 答题卡的题号因此按板块连续，翻页顺序也和答题卡一致。
        val ordered = picked.shuffled().sortedBy { it.type.ordinal }
        // 每次组卷独立打乱选项；答案和解析字母一起重映射
        val s = Session(mode, ordered.map { OptionShuffle.shuffle(it) }, name)
        attachStats(s)
        session = s
        // 落一条历史：开始即为 0 答 0 对
        val rec = HistoryStore.Record(name, mode, s.activeCount(), 0, 0, false, System.currentTimeMillis())
        upsertHistory(rec)
        return s
    }

    /** 判题时累计每题统计；批量判分（交卷）只落一次盘 */
    private fun attachStats(s: Session) {
        s.onFirstJudge = { index, ok ->
            recordAttempt(s, index, ok)
            if (!s.isJudgingAll) persistStats()
        }
        s.onJudgeAllDone = { persistStats() }
    }

    private fun recordAttempt(s: Session, index: Int, ok: Boolean) {
        val chosen = s.chosen.getOrNull(index)
        if (chosen.isNullOrBlank()) return   // 交卷时没作答的题不算一次作答
        val q = s.questions.getOrNull(index) ?: return
        val old = questionStats[q.id]
        val stat = QuestionStatsStore.Stat(
            id = q.id,
            attempts = (old?.attempts ?: 0) + 1,
            wrongs = (old?.wrongs ?: 0) + if (ok) 0 else 1,
            lastWrongChosen = if (ok) old?.lastWrongChosen.orEmpty()
            else Grading.chosenDetailText(q, chosen),
            lastWrongAt = if (ok) old?.lastWrongAt ?: 0L else System.currentTimeMillis()
        )
        questionStats = questionStats + (q.id to stat)
    }

    private fun persistStats() {
        QuestionStatsStore.save(getApplication(), questionStats)
    }

    /** 答题/交卷时刷新当前卷子的历史记录 */
    fun syncCurrentRecord(submitted: Boolean = false) {
        val s = session ?: return
        val rec = HistoryStore.Record(
            name = s.name,
            mode = s.mode,
            total = s.activeCount(),
            answered = s.answeredCount(),
            correct = s.correctCount(),
            submitted = submitted || (s.mode == Mode.EXAM && lastSession === s),
            createdAt = System.currentTimeMillis()
        )
        upsertHistory(rec)
    }

    private fun upsertHistory(rec: HistoryStore.Record) {
        HistoryStore.upsert(getApplication(), rec)
        history = HistoryStore.load(getApplication())
    }

    /** 置顶 / 取消置顶；置顶记录在首页固定排在最前 */
    fun togglePin(name: String) {
        val list = HistoryStore.load(getApplication())
        val idx = list.indexOfFirst { it.name == name }
        if (idx < 0) return
        list[idx] = list[idx].copy(pinned = !list[idx].pinned)
        HistoryStore.save(getApplication(), list)
        history = HistoryStore.load(getApplication())
    }

    /** 删除一条答题记录；如果它正是当前卷，也把当前卷一起清掉 */
    fun deleteRecord(name: String) {
        val list = HistoryStore.load(getApplication())
        if (list.none { it.name == name }) return
        HistoryStore.save(getApplication(), list.filterNot { it.name == name })
        history = HistoryStore.load(getApplication())
        if (session?.name == name) session = null
        if (lastSession?.name == name) lastSession = null
    }

    /** 只清空这条记录的做题进度与得分，保留卷名、题数和置顶状态 */
    fun resetRecord(name: String) {
        val list = HistoryStore.load(getApplication())
        val idx = list.indexOfFirst { it.name == name }
        if (idx < 0) return
        list[idx] = list[idx].copy(answered = 0, correct = 0, submitted = false)
        HistoryStore.save(getApplication(), list)
        history = HistoryStore.load(getApplication())
        if (session?.name == name) session?.resetAnswers()
        if (lastSession?.name == name && lastSession !== session) lastSession?.resetAnswers()
    }

    fun submit() {
        val s = session ?: return
        s.judgeAll()
        lastSession = s
        syncCurrentRecord(submitted = true)
    }

    fun clearSession() {
        session = null
    }

    /** 错题本：只留答错过的题，错得多的在前，同次数按错误率排 */
    fun wrongQuestions(): List<Pair<Question, QuestionStatsStore.Stat>> =
        bank.mapNotNull { q ->
            val stat = questionStats[q.id] ?: return@mapNotNull null
            if (stat.wrongs <= 0 || stat.attempts <= 0) null else q to stat
        }.sortedWith(
            compareByDescending<Pair<Question, QuestionStatsStore.Stat>> { it.second.wrongs }
                .thenByDescending { it.second.errorRate }
                .thenBy { it.first.id }
        )

    fun wrongCount(): Int = wrongQuestions().size

    /** 斩题本：题库里被斩掉的题，按题型顺序和题号排 */
    fun brushedQuestions(): List<Question> =
        bank.filter { it.id in brushed }
            .sortedWith(compareBy<Question> { it.type.ordinal }.thenBy { it.id })

    fun statOf(id: Int): QuestionStatsStore.Stat? = questionStats[id]

    /** 累计统计 */
    fun totalRounds(): Int = history.size
    fun practiceRounds(): Int = history.count { it.mode == Mode.PRACTICE }
    fun examRounds(): Int = history.count { it.mode == Mode.EXAM }
    fun cumulativeAnswered(): Int = history.sumOf { it.answered }
    fun cumulativeCorrect(): Int = history.sumOf { it.correct }
    fun cumulativeAccuracy(): Int =
        if (cumulativeAnswered() == 0) 0 else (cumulativeCorrect() * 100.0 / cumulativeAnswered()).toInt()

    fun cumulativeSummary(): String {
        return buildString {
            append("累计答题：").append(totalRounds()).append(" 轮\n")
            append("刷题 ").append(practiceRounds()).append(" 次 · 考试 ").append(examRounds()).append(" 次\n")
            append("累计做题：").append(cumulativeAnswered()).append(" 题\n")
            append("累计答对：").append(cumulativeCorrect()).append(" 题\n")
            append("累计正确率：").append(cumulativeAccuracy()).append("%")
        }
    }

    fun bankSummary(): String {
        val sb = StringBuilder()
        sb.append("共 ").append(bank.size).append(" 题")
        if (imported) sb.append(" · 来源：导入题库")
        if (bank.isNotEmpty()) {
            sb.append('\n')
            sb.append(
                QType.entries.joinToString(" · ") { "${it.short} ${totalCountOf(it)}" }
            )
        }
        val brushed = brushedCount()
        if (brushed > 0) {
            sb.append('\n').append("已斩 ").append(brushed).append(" 题（新卷不再出现）")
        }
        return sb.toString()
    }
}
