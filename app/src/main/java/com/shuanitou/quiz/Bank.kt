package com.shuanitou.quiz

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import java.io.File

/**
 * 内置三套题库（湾区财经概论 / 劳动教育 / 军事理论）的读取与导入。
 * 三套题库都放在 assets 里，同一时间只用当前选中的那一套；导入的外部题库优先于内置题库。
 */
object Bank {
    data class Subject(val key: String, val name: String, val asset: String)

    /** 内置题库：顺序即首页科目按钮的顺序；id 按套错开，三套之间不会撞号 */
    val SUBJECTS = listOf(
        Subject("bay", "湾区财经概论", "bay.json"),
        Subject("labor", "劳动教育", "labor.json"),
        Subject("military", "军事理论", "military.json")
    )

    const val FILE_NAME = "questions.json"
    private const val PREFS = "bank"
    private const val KEY_IMPORTED = "imported"
    private const val KEY_SUBJECT = "subject"
    private const val ID_STEP = 100000

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isImported(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_IMPORTED, false)

    fun importedFile(ctx: Context) = File(ctx.filesDir, FILE_NAME)

    /** 当前选中的内置题库；没选过或记录失效时用第一套 */
    fun activeSubject(ctx: Context): Subject {
        val key = prefs(ctx).getString(KEY_SUBJECT, null)
        return SUBJECTS.firstOrNull { it.key == key } ?: SUBJECTS.first()
    }

    fun setActiveSubject(ctx: Context, key: String) {
        if (SUBJECTS.any { it.key == key }) {
            prefs(ctx).edit().putString(KEY_SUBJECT, key).commit()
        }
    }

    fun nameOf(key: String): String = SUBJECTS.firstOrNull { it.key == key }?.name ?: ""

    fun load(ctx: Context): List<Question> {
        if (isImported(ctx)) {
            val file = importedFile(ctx)
            if (file.exists()) return parse(file.readText(Charsets.UTF_8))
        }
        return loadSubject(ctx, activeSubject(ctx))
    }

    /** 读指定的一套内置题库；每套的 id 加一个固定偏移，保证三套题 id 全局唯一 */
    fun loadSubject(ctx: Context, subject: Subject): List<Question> {
        val index = SUBJECTS.indexOf(subject).coerceAtLeast(0)
        return parse(assetText(ctx, subject.asset), (index + 1) * ID_STEP)
    }

    private fun assetText(ctx: Context, name: String): String =
        ctx.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    /** 严格解析：type 枚举不认识、题干为空、答案空 的条目会被丢掉，并计数 */
    fun parse(raw: String, idBase: Int = 0): List<Question> {
        val text = raw.removePrefix("\uFEFF")
        val arr = JSONArray(text)
        val out = ArrayList<Question>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rawType = QType.of(o.optString("type").trim()) ?: continue
            val rawQuestion = o.optString("question").trim()
            val rawAnswer = o.optString("answer").trim()
            if (rawQuestion.isEmpty() || rawAnswer.isEmpty()) continue
            val id = idBase + o.optInt("id", i + 1)
            val analysis = o.optString("analysis").trim()
            val rawOptions = o.optJSONArray("options").toStringList()

            // 劳动教育里 314 道单选只剩正确选项的文字（其余选项为空）：还原成填空，
            // 答案就是这段文字；否则界面上只剩一个选项，判分字母也对不上。
            if (rawType == QType.SINGLE && rawOptions.size == 1) {
                out.add(
                    Question(
                        id = id,
                        type = QType.FILL,
                        question = rawQuestion,
                        options = emptyList(),
                        answer = rawOptions[0],
                        analysis = analysis,
                        slots = listOf(rawOptions[0])
                    )
                )
                continue
            }

            // 源数据里有标成 single、但选项只有“对/错”的题，实际是判断题，加载时归一
            val (type, options, answer) = normalizeChoice(rawType, rawOptions, rawAnswer)
            // 判断题题干尾巴常带一个空的“()”占位，显示时去掉
            val qText = if (type == QType.JUDGE) stripTrailingBracket(rawQuestion) else rawQuestion
            out.add(
                Question(
                    id = id,
                    type = type,
                    question = qText,
                    options = options,
                    answer = answer,
                    analysis = analysis,
                    slots = o.optJSONArray("slots").toStringList()
                )
            )
        }
        if (out.isEmpty()) throw IllegalArgumentException("题库为空或格式不对")
        return out
    }

    /** 选择题材的选项只有“对/错”时，当成判断题处理（选项统一为 [对, 错]，答案 A/B 转文字） */
    private fun normalizeChoice(
        type: QType, options: List<String>, answer: String
    ): Triple<QType, List<String>, String> {
        if (type != QType.SINGLE && type != QType.MULTIPLE) return Triple(type, options, answer)
        val trimmed = options.map { it.trim() }
        if (trimmed.isEmpty() || trimmed.any { it != "对" && it != "错" }) {
            return Triple(type, options, answer)
        }
        val target = when (Grading.lettersOf(answer).ifEmpty { "A" }) {
            "A" -> trimmed.firstOrNull() ?: "对"
            "B" -> trimmed.getOrNull(1) ?: "错"
            else -> return Triple(type, options, answer)
        }
        return Triple(QType.JUDGE, listOf("对", "错"), if (answer == "对" || answer == "错") answer else target)
    }

    private val trailingBracket = Regex("[（(]\\s*[）)]\\s*$")

    /** 只去末尾的空括号（判断题材的“()”占位） */
    private fun stripTrailingBracket(text: String): String =
        text.replace(trailingBracket, "").trim().ifEmpty { text }

    /** 导入外部 JSON：先完整校验，再落盘，最后切换来源 */
    fun import(ctx: Context, uri: Uri): List<Question> {
        val raw = ctx.contentResolver.openInputStream(uri)?.use { stream ->
            stream.readBytes().toString(Charsets.UTF_8)
        } ?: throw IllegalArgumentException("无法读取所选文件")
        val list = parse(raw)
        importedFile(ctx).writeText(raw.removePrefix("\uFEFF"), Charsets.UTF_8)
        prefs(ctx).edit().putBoolean(KEY_IMPORTED, true).apply()
        return list
    }

    fun reset(ctx: Context) {
        importedFile(ctx).delete()
        prefs(ctx).edit().putBoolean(KEY_IMPORTED, false).apply()
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val list = ArrayList<String>(length())
        for (i in 0 until length()) {
            val s = optString(i).trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }
}