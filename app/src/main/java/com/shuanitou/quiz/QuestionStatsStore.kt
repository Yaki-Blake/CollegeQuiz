package com.shuanitou.quiz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 每题累计统计（错题本的数据源）：作答次数、答错次数、最近一次错选。
 * 落在 filesDir/question_stats.json，文件不存在时视为空。
 */
object QuestionStatsStore {
    private const val FILE = "question_stats.json"

    data class Stat(
        val id: Int,
        val attempts: Int,
        val wrongs: Int,
        val lastWrongChosen: String = "",
        val lastWrongAt: Long = 0L
    ) {
        /** 错误率（四舍五入到整数百分比） */
        val errorRate: Int
            get() = if (attempts <= 0) 0 else Math.round(wrongs * 100f / attempts)
    }

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun load(ctx: Context): Map<Int, Stat> {
        val f = file(ctx)
        if (!f.exists()) return emptyMap()
        return try {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            val out = LinkedHashMap<Int, Stat>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optInt("id", -1)
                if (id < 0) continue
                out[id] = Stat(
                    id = id,
                    attempts = o.optInt("attempts").coerceAtLeast(0),
                    wrongs = o.optInt("wrongs").coerceAtLeast(0),
                    lastWrongChosen = o.optString("lastWrongChosen"),
                    lastWrongAt = o.optLong("lastWrongAt")
                )
            }
            out
        } catch (t: Throwable) {
            emptyMap()
        }
    }

    fun save(ctx: Context, stats: Map<Int, Stat>) {
        val arr = JSONArray()
        stats.values.sortedBy { it.id }.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("attempts", s.attempts)
                    put("wrongs", s.wrongs)
                    put("lastWrongChosen", s.lastWrongChosen)
                    put("lastWrongAt", s.lastWrongAt)
                }
            )
        }
        file(ctx).writeText(arr.toString(), Charsets.UTF_8)
    }

    /** 记一次作答并立即落盘，返回更新后的全量统计 */
    fun record(ctx: Context, id: Int, correct: Boolean, chosenText: String): Map<Int, Stat> {
        val map = load(ctx).toMutableMap()
        val old = map[id]
        map[id] = Stat(
            id = id,
            attempts = (old?.attempts ?: 0) + 1,
            wrongs = (old?.wrongs ?: 0) + if (correct) 0 else 1,
            lastWrongChosen = if (correct) old?.lastWrongChosen.orEmpty() else chosenText,
            lastWrongAt = if (correct) old?.lastWrongAt ?: 0L else System.currentTimeMillis()
        )
        save(ctx, map)
        return map
    }

    fun clear(ctx: Context) {
        file(ctx).delete()
    }
}