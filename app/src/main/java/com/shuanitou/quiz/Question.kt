package com.shuanitou.quiz

/** 题库契约：与 questions.json 一一对应 */
enum class QType(val key: String, val label: String, val short: String) {
    SINGLE("single", "单选题", "单选"),
    MULTIPLE("multiple", "多选题", "多选"),
    JUDGE("judge", "判断题", "判断"),
    FILL("fill", "填空题", "填空"),
    ESSAY("essay", "简答题", "简答");

    companion object {
        fun of(key: String?): QType? = entries.firstOrNull { it.key == key }
    }
}

data class Question(
    val id: Int,
    val type: QType,
    val question: String,
    val options: List<String>,
    val answer: String,
    val analysis: String,
    val slots: List<String>
) {
    /** 部分选择/多选题在题库里缺选项（军事理论 39 道），降级为一个填字母的输入框 */
    val missingOptions: Boolean
        get() = (type == QType.SINGLE || type == QType.MULTIPLE) && options.isEmpty()

    /** 判断/填空/简答天然是文本题 */
    val manualInput: Boolean
        get() = type == QType.FILL || type == QType.ESSAY || missingOptions
}