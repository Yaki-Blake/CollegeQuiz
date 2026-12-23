package com.shuanitou.quiz

import kotlin.random.Random

/**
 * 选项随机打乱：
 * - 只处理单选/多选，判断题、填空、简答原样返回；
 * - 每次组卷独立打乱，同一套卷内顺序固定；
 * - options 重排后，answer 的字母同步重映射；
 * - 解析里引用的 A-F 选项字母也同步重映射，避免“答案变了、解析还说旧字母”；
 * - 清理题库里少数选项自带的“E. ”前缀，避免界面出现“E. E. xxx”。
 */
object OptionShuffle {

    private val embeddedLabel = Regex("^[A-Za-z][.、]\\s*")

    fun cleanOption(text: String): String = embeddedLabel.replace(text, "")

    fun shuffle(q: Question, random: Random = Random.Default): Question {
        if (q.type != QType.SINGLE && q.type != QType.MULTIPLE) return q
        if (q.options.size < 2) return q

        val correctLetters = Grading.answerLetters(q)
        if (correctLetters.isEmpty() || correctLetters.length > q.options.size) return q
        val correctIndices = correctLetters.map { it - 'A' }
        if (correctIndices.any { it !in q.options.indices }) return q

        val oldOrder = q.options.indices.toList()
        var newOrder = oldOrder.shuffled(random)
        // 随机结果偶尔会和原顺序一样；强制换一次，保证用户能看到打乱效果
        if (newOrder == oldOrder) newOrder = oldOrder.drop(1) + oldOrder.first()

        val oldToNew = CharArray(q.options.size)
        newOrder.forEachIndexed { newIndex, oldIndex ->
            oldToNew[oldIndex] = 'A' + newIndex
        }

        val newOptions = newOrder.map { index -> cleanOption(q.options[index]) }
        val newAnswer = correctIndices.map { oldToNew[it] }.sorted().joinToString("")

        return q.copy(
            options = newOptions,
            answer = newAnswer,
            analysis = remapAnalysis(q.analysis, oldToNew)
        )
    }

    /** 把解析中指向旧选项字母的引用，改成打乱后的新字母 */
    fun remapAnalysis(text: String, oldToNew: CharArray): String {
        if (text.isBlank() || oldToNew.isEmpty()) return text
        val last = 'A' + oldToNew.size - 1
        val token = Regex("(?<![A-Za-z0-9])([A-$last]{1,${oldToNew.size}})(?![A-Za-z0-9])")
        return token.replace(text) { match ->
            val oldLetters = match.groupValues[1]
            val mapped = oldLetters.mapNotNull { old ->
                val index = old - 'A'
                if (index in oldToNew.indices) oldToNew[index] else null
            }
            if (mapped.size != oldLetters.length) {
                match.value
            } else if (oldLetters.length == 1) {
                mapped[0].toString()
            } else {
                mapped.sorted().joinToString("")
            }
        }
    }
}
