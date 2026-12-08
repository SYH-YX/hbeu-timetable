/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 课表数据模型、周次换算、多学期本地存档。
 */
package com.hbeu.timetable.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 一条课程条目：某个「星期 + 节次区间」上的一段课，带展开后的周次集合。
 * 同一个格子里不同周次的课会被拆成多条（例如 C 语言 7-10 周在教室 A、12-18 双周在实验室 B）。
 */
data class Course(
    val name: String,
    val teacher: String,
    val room: String,
    val day: Int,          // 1..7 = 周一..周日
    val start: Int,        // 起始节
    val end: Int,          // 结束节（含）
    val weeks: List<Int>,  // 展开后的周次，如 [7,9,11,13,15,17]
    val weekText: String   // 原始文字，如 "7-17周(单)"
) {
    fun activeIn(week: Int): Boolean = weeks.contains(week)

    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("teacher", teacher)
        put("room", room)
        put("day", day)
        put("start", start)
        put("end", end)
        put("weekText", weekText)
        put("weeks", JSONArray(weeks))
    }

    companion object {
        fun fromJson(o: JSONObject): Course {
            val arr = o.optJSONArray("weeks") ?: JSONArray()
            val ws = ArrayList<Int>(arr.length())
            for (i in 0 until arr.length()) ws.add(arr.optInt(i))
            return Course(
                name = o.optString("name"),
                teacher = o.optString("teacher"),
                room = o.optString("room"),
                day = o.optInt("day", 1),
                start = o.optInt("start", 1),
                end = o.optInt("end", 1),
                weeks = ws,
                weekText = o.optString("weekText")
            )
        }
    }
}

data class Timetable(
    val termStart: String, // 第 1 周周日的日期，格式 yyyy-MM-dd
    val totalWeeks: Int,
    val courses: List<Course>,
    val year: String = "", // 学年，如 "2025-2026"
    val term: Int = 0      // 1 = 第 1 学期，2 = 第 2 学期，0 = 没设置
) {
    val hasSemester: Boolean get() = year.isNotEmpty() && term in 1..2

    fun toJson(): JSONObject = JSONObject().apply {
        put("termStart", termStart)
        put("totalWeeks", totalWeeks)
        put("year", year)
        put("term", term)
        put("courses", JSONArray().also { a -> courses.forEach { a.put(it.toJson()) } })
    }

    fun coursesOn(day: Int, week: Int): List<Course> =
        courses.filter { it.day == day && it.activeIn(week) }.sortedBy { it.start }

    companion object {
        fun fromJson(o: JSONObject): Timetable {
            val arr = o.optJSONArray("courses") ?: JSONArray()
            val list = ArrayList<Course>(arr.length())
            for (i in 0 until arr.length()) list.add(Course.fromJson(arr.getJSONObject(i)))
            return Timetable(
                termStart = o.optString("termStart"),
                totalWeeks = o.optInt("totalWeeks", 18),
                courses = list,
                year = o.optString("year"),
                term = o.optInt("term", 0)
            )
        }
    }
}

/**
 * 一个学期一个文件：filesDir/timetables/<学年>_<学期>.json
 * current.txt 里存当前选中的 "学年_学期"，这样切换学期不用联网。
 */
object TimetableStore {
    private const val DIR = "timetables"
    private const val CURRENT = "current.txt"
    private const val LEGACY = "timetable.json"

    data class Entry(
        val year: String,
        val term: Int,
        val count: Int,     // 多少条课（连堂按条算）
        val savedAt: Long
    )

    private fun dir(ctx: Context): File =
        File(ctx.filesDir, DIR).also { if (!it.exists()) it.mkdirs() }

    fun key(year: String, term: Int): String = "${year}_$term"

    private fun fileOf(ctx: Context, year: String, term: Int): File =
        File(dir(ctx), key(year, term) + ".json")

    fun load(ctx: Context, year: String, term: Int): Timetable? {
        val f = fileOf(ctx, year, term)
        if (!f.exists()) return null
        return runCatching { Timetable.fromJson(JSONObject(f.readText())) }
            .getOrNull()
            ?.let { if (it.hasSemester) it else it.copy(year = year, term = term) }
    }

    /** 当前学期（current.txt 指向哪个就读哪个） */
    fun loadCurrent(ctx: Context): Timetable? {
        val f = File(ctx.filesDir, CURRENT)
        if (!f.exists()) return null
        val k = runCatching { f.readText().trim() }.getOrDefault("")
        val i = k.lastIndexOf('_')
        if (i <= 0) return null
        val y = k.substring(0, i)
        val q = k.substring(i + 1).toIntOrNull() ?: return null
        return load(ctx, y, q)
    }

    fun save(ctx: Context, t: Timetable): Timetable {
        fileOf(ctx, t.year, t.term).writeText(t.toJson().toString())
        File(ctx.filesDir, CURRENT).writeText(key(t.year, t.term))
        return t
    }

    fun setCurrent(ctx: Context, year: String, term: Int) {
        File(ctx.filesDir, CURRENT).writeText(key(year, term))
    }

    /** 已存的所有学期，学年新的在前 */
    fun list(ctx: Context): List<Entry> {
        val out = ArrayList<Entry>()
        dir(ctx).listFiles()?.forEach { f ->
            if (!f.name.endsWith(".json")) return@forEach
            runCatching {
                val t = Timetable.fromJson(JSONObject(f.readText()))
                if (t.hasSemester) {
                    out.add(Entry(t.year, t.term, t.courses.size, f.lastModified()))
                }
            }
        }
        return out.sortedWith(
            compareByDescending<Entry> { it.year }.thenByDescending { it.term }
        )
    }

    fun delete(ctx: Context, year: String, term: Int) {
        val f = fileOf(ctx, year, term)
        if (f.exists()) f.delete()
        if (list(ctx).isEmpty()) File(ctx.filesDir, CURRENT).delete()
    }

    /**
     * 老版本只有一个 timetable.json，启动时搬进新结构。
     * 老数据没有学年学期，就用第 1 周的日期反推（8 月以后算第 1 学期）。
     */
    fun migrateLegacy(ctx: Context) {
        val old = File(ctx.filesDir, LEGACY)
        if (!old.exists()) return
        runCatching {
            val t = Timetable.fromJson(JSONObject(old.readText()))
            val good = if (t.hasSemester) t else {
                val (y, q) = Semester.guessFromTermStart(t.termStart)
                t.copy(year = y, term = q)
            }
            if (!fileOf(ctx, good.year, good.term).exists()) save(ctx, good)
            old.renameTo(File(ctx.filesDir, "$LEGACY.bak"))
        }
    }

    fun clearAll(ctx: Context) {
        dir(ctx).listFiles()?.forEach { it.delete() }
        File(ctx.filesDir, CURRENT).delete()
    }
}

/** 学年学期的显示与推算 */
object Semester {
    fun label(year: String, term: Int): String =
        if (year.isEmpty() || term !in 1..2) "未设置学期" else "$year 第 ${term} 学期"

    fun shortLabel(year: String, term: Int): String =
        if (year.isEmpty() || term !in 1..2) "未设置学期" else "$year · 第${term}学期"

    /** 年份可选范围：今年往前 4 年、往后 2 年，新的在前 */
    fun years(now: Calendar = Calendar.getInstance()): List<String> {
        val y = now.get(Calendar.YEAR)
        return (y + 2 downTo y - 4).map { "$it-${it + 1}" }
    }

    /** 按今天的日期猜学期（8 月以后算第 1 学期） */
    fun guessNow(now: Calendar = Calendar.getInstance()): Pair<String, Int> {
        val y = now.get(Calendar.YEAR)
        val m = now.get(Calendar.MONTH) + 1
        return if (m >= 8) "$y-${y + 1}" to 1 else "${y - 1}-$y" to 2
    }

    /** 从「第 1 周周日」的日期反推 */
    fun guessFromTermStart(dateStr: String): Pair<String, Int> {
        val c = WeekUtil.parse(dateStr) ?: return guessNow()
        val y = c.get(Calendar.YEAR)
        val m = c.get(Calendar.MONTH) + 1
        return if (m >= 8) "$y-${y + 1}" to 1 else "${y - 1}-$y" to 2
    }
}

object WeekUtil {
    private val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun parse(s: String): Calendar? = runCatching {
        Calendar.getInstance().apply {
            time = fmt.parse(s)!!
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
    }.getOrNull()

    fun format(c: Calendar): String = fmt.format(c.time)

    /** 本周日（周一开头的话会被拉回周日） */
    fun startOfWeek(cal: Calendar): Calendar {
        val c = cal.clone() as Calendar
        val dow = c.get(Calendar.DAY_OF_WEEK) // 1 = 周日
        c.add(Calendar.DAY_OF_MONTH, -(dow - 1))
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c
    }

    fun currentWeek(termStart: String, totalWeeks: Int): Int {
        val start = parse(termStart) ?: return 1
        val now = startOfWeek(Calendar.getInstance())
        val days = ((now.timeInMillis - start.timeInMillis) / 86400000L).toInt()
        val w = days / 7 + 1
        return w.coerceIn(1, maxOf(totalWeeks, 1))
    }

    /** 第 week 周对应的 [周日, 周六] 日期，返回 "12-06" 形式 */
    fun weekRange(termStart: String, week: Int): Pair<String, String> {
        val start = parse(termStart) ?: Calendar.getInstance()
        val s = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, (week - 1) * 7) }
        val e = (s.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 6) }
        val md = SimpleDateFormat("MM-dd", Locale.US)
        return md.format(s.time) to md.format(e.time)
    }

    /**
     * 反推学期起始：秋季学期按「9 月 1 日所在周的周日」。
     * 若当前是 1-7 月，认为是下一个秋季之前，取去年。
     */
    fun guessTermStart(today: Calendar): String {
        var year = today.get(Calendar.YEAR)
        if (today.get(Calendar.MONTH) < Calendar.AUGUST) year -= 1
        val sep1 = Calendar.getInstance().apply {
            clear()
            set(year, Calendar.SEPTEMBER, 1)
        }
        val dow = sep1.get(Calendar.DAY_OF_WEEK)
        sep1.add(Calendar.DAY_OF_MONTH, -(dow - 1))
        return format(sep1)
    }

    /** 由「今天是第 n 周」反推出学期起始 */
    fun termStartFromWeek(week: Int): String {
        val s = startOfWeek(Calendar.getInstance())
        s.add(Calendar.DAY_OF_MONTH, -(week - 1) * 7)
        return format(s)
    }
}
