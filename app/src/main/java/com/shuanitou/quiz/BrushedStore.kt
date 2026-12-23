package com.shuanitou.quiz

import android.content.Context
import org.json.JSONArray
import java.io.File

/**
 * 「刷掉」标记的本地持久化：只存题目 id，落在 filesDir/brushed.json。
 * 被标记的题不会再进入任何新组卷（刷题、考试都一样）。
 */
object BrushedStore {
    private const val FILE = "brushed.json"

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun load(ctx: Context): Set<Int> {
        val f = file(ctx)
        if (!f.exists()) return emptySet()
        return try {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            val out = LinkedHashSet<Int>(arr.length())
            for (i in 0 until arr.length()) {
                val id = arr.optInt(i, Int.MIN_VALUE)
                if (id != Int.MIN_VALUE) out.add(id)
            }
            out
        } catch (t: Throwable) {
            emptySet()
        }
    }

    fun save(ctx: Context, ids: Set<Int>) {
        val arr = JSONArray()
        ids.sorted().forEach { arr.put(it) }
        file(ctx).writeText(arr.toString(), Charsets.UTF_8)
    }

    fun add(ctx: Context, id: Int): Set<Int> {
        val now = load(ctx).toMutableSet()
        now.add(id)
        save(ctx, now)
        return now
    }

    fun remove(ctx: Context, id: Int): Set<Int> {
        val now = load(ctx).toMutableSet()
        if (now.remove(id)) save(ctx, now)
        return now
    }

    fun clear(ctx: Context) {
        file(ctx).delete()
    }
}
