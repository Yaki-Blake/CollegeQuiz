package com.shuanitou.quiz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 历史卷子持久化：每次开始一组（刷题/考试）都记一条，含答题情况以便首页显示。
 * 数据落 filesDir/history.json，文件不存在时视为空。
 */
object HistoryStore {
    private const val FILE = "history.json"

    /** 一次卷子的存档 */
    data class Record(
        val name: String,
        val mode: Mode,
        val total: Int,
        val answered: Int,
        val correct: Int,
        val submitted: Boolean,
        val createdAt: Long,
        val pinned: Boolean = false
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("name", name)
            put("mode", mode.name)
            put("total", total)
            put("answered", answered)
            put("correct", correct)
            put("submitted", submitted)
            put("createdAt", createdAt)
            put("pinned", pinned)
        }

        companion object {
            fun from(o: JSONObject): Record? = try {
                Record(
                    name = o.optString("name"),
                    mode = runCatching { Mode.valueOf(o.optString("mode")) }.getOrDefault(Mode.PRACTICE),
                    total = o.optInt("total"),
                    answered = o.optInt("answered"),
                    correct = o.optInt("correct"),
                    submitted = o.optBoolean("submitted"),
                    createdAt = o.optLong("createdAt"),
                    pinned = o.optBoolean("pinned", false)
                ).takeIf { it.name.isNotBlank() }
            } catch (t: Throwable) {
                null
            }
        }
    }

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun load(ctx: Context): MutableList<Record> {
        val f = file(ctx)
        if (!f.exists()) return ArrayList()
        return try {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            val out = ArrayList<Record>(arr.length())
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { Record.from(it) }?.let { out.add(it) }
            }
            out
        } catch (t: Throwable) {
            ArrayList()
        }
    }

    fun save(ctx: Context, list: List<Record>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        file(ctx).writeText(arr.toString(), Charsets.UTF_8)
    }

    /** 更新指定卷子（按 name 定位），找不到就追加 */
    fun upsert(ctx: Context, rec: Record) {
        val list = load(ctx)
        val idx = list.indexOfFirst { it.name == rec.name }
        if (idx >= 0) {
            // 答题过程中会不断刷新进度，置顶状态不能因为一次进度同步被清掉
            list[idx] = rec.copy(pinned = list[idx].pinned)
        } else {
            list.add(rec)
        }
        save(ctx, list)
    }

    fun clear(ctx: Context) = file(ctx).delete()
}
