package com.shuanitou.quiz

/**
 * 判分规则（双模式共用，纯函数，方便单元测试）：
 * - 单选/判断：标准化后完全相等
 * - 多选：忽略顺序、集合相等
 * - 填空：逐空比对 slots，全对才算对
 * - 简答：按要点做包含匹配，命中率 ≥ 60% 视为通过（天然不准，UI 标注仅供参考）
 * - 缺选项选择题：比对字母集合
 */
object Grading {

    /** 去空格/标点，全角转半角，小写化 */
    fun norm(src: String): String {
        val sb = StringBuilder(src.length)
        for (ch in src) {
            val c = when {
                ch.code in 0xFF01..0xFF5E -> (ch.code - 0xFEE0).toChar()
                ch == '\u3000' -> ' '
                ch == '，' -> ','
                ch == '。' -> '.'
                ch == '、' -> ','
                ch == '；' -> ';'
                ch == '：' -> ':'
                ch == '？' -> '?'
                ch == '！' -> '!'
                ch == '（' -> '('
                ch == '）' -> ')'
                ch == '《' -> '<'
                ch == '》' -> '>'
                ch == '“' || ch == '”' -> '"'
                ch == '‘' || ch == '’' -> '\''
                else -> ch
            }
            if (c.isLetterOrDigit()) sb.append(c.lowercaseChar())
        }
        return sb.toString()
    }

    /** 答案里的字母集合（排序去重），用于单选/多选/缺选项题 */
    fun lettersOf(src: String): String =
        src.filter { it in 'A'..'Z' || it in 'a'..'z' }.uppercase().toSortedSet().joinToString("")

    /** 题库里选择题答案可能是字母，也可能直接是选项文本，这里统一成字母集合 */
    fun answerLetters(q: Question): String {
        val direct = lettersOf(q.answer)
        if (q.options.isNotEmpty()) {
            if (direct.isNotEmpty() && direct.length <= q.options.size) return direct
            val idx = q.options.indexOfFirst { norm(it) == norm(q.answer) }
            if (idx >= 0) return ('A' + idx).toString()
        }
        return direct
    }

    fun judge(q: Question, chosen: String?): Boolean {
        if (chosen.isNullOrBlank()) return false
        return when (q.type) {
            QType.SINGLE, QType.MULTIPLE -> {
                val ans = answerLetters(q)
                ans.isNotEmpty() && ans == lettersOf(chosen)
            }
            QType.JUDGE -> norm(chosen) == norm(q.answer)
            QType.FILL -> judgeFill(q, chosen)
            QType.ESSAY -> essayRatio(q, chosen) >= 0.6f
        }
    }

    fun fillSlots(q: Question): List<String> =
        if (q.slots.isNotEmpty()) q.slots else listOf(q.answer)

    private fun judgeFill(q: Question, chosen: String): Boolean {
        val expected = fillSlots(q)
        val got = chosen.split('|')
        if (got.size != expected.size) return false
        return expected.indices.all { norm(expected[it]) == norm(got[it]) }
    }

    /** 简答要点：优先按 ; 拆；整段定义类的答案再用 、，。 拆成短句 */
    fun essayPoints(answer: String): List<String> {
        val primary = answer.split(';', '；').map { it.trim() }.filter { norm(it).isNotEmpty() }
        if (primary.size > 1) return primary
        val secondary = answer.split('、', '，', ',', '。').map { it.trim() }
            .filter { norm(it).length >= 4 }
        return if (secondary.size > 1) secondary else primary
    }

    /** 简答要点命中率 */
    fun essayRatio(q: Question, chosen: String): Float {
        val points = essayPoints(q.answer)
        if (points.isEmpty()) return 0f
        val text = norm(chosen)
        if (text.isEmpty()) return 0f
        val hit = points.count { text.contains(norm(it)) }
        return hit.toFloat() / points.size
    }

    fun essayHitText(q: Question, chosen: String?): String {
        val points = essayPoints(q.answer)
        if (points.isEmpty()) return ""
        val text = norm(chosen.orEmpty())
        val hit = points.count { text.contains(norm(it)) }
        return "要点命中 $hit / ${points.size}（仅供参考）"
    }

    fun letterOf(q: Question, optionIndex: Int): String = ('A' + optionIndex).toString()

    private fun optionText(q: Question, letter: Char): String {
        val idx = letter - 'A'
        return if (idx in q.options.indices) "$letter. ${q.options[idx]}" else letter.toString()
    }

    /** 正确答案：选择/多选只给字母、连写不换行；其余题型按原文 */
    fun rightAnswerText(q: Question): String = when (q.type) {
        QType.SINGLE, QType.MULTIPLE -> {
            val letters = answerLetters(q)
            if (letters.isEmpty()) q.answer else letters
        }
        QType.JUDGE -> q.answer
        QType.FILL -> fillSlots(q).joinToString(" ／ ")
        QType.ESSAY -> essayPoints(q.answer).joinToString("；")
    }

    /** 你的答案：选择题只要选项字母，直接接在标签后面，不带选项内容 */
    fun yourAnswerText(q: Question, chosen: String?): String {
        if (chosen.isNullOrBlank()) return "未作答"
        return when (q.type) {
            QType.SINGLE, QType.MULTIPLE -> {
                val letters = lettersOf(chosen)
                if (letters.isEmpty()) chosen else letters
            }
            QType.JUDGE -> chosen
            QType.FILL -> chosen.split('|').joinToString(" ／ ")
            QType.ESSAY -> chosen
        }
    }

    /**
     * 错题本里保存的“上次错选”：选择题带上字母和选项原文，
     * 因为选项每次组卷都会打乱，只有文字才长期有效。
     */
    fun chosenDetailText(q: Question, chosen: String?): String {
        if (chosen.isNullOrBlank()) return "未作答"
        return when (q.type) {
            QType.SINGLE, QType.MULTIPLE -> {
                val letters = lettersOf(chosen)
                if (letters.isEmpty()) chosen
                else if (q.options.isEmpty()) letters
                else letters.mapNotNull { letter ->
                    val idx = letter - 'A'
                    when {
                        idx in q.options.indices -> "$letter. ${q.options[idx]}"
                        else -> letter.toString()
                    }
                }.joinToString("；")
            }
            QType.JUDGE -> chosen
            QType.FILL -> chosen.split('|').joinToString(" ／ ")
            QType.ESSAY -> if (chosen.length > 120) chosen.take(120) + "…" else chosen
        }
    }

    fun analysisText(q: Question): String =
        q.analysis.ifBlank { "题库暂无解析" }
}