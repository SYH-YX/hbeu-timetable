/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：把课表折叠成「一场课」（连堂 + 课间合并），算出开始/结束的钟点，供静音与提醒使用。
 */
package com.hbeu.timetable.data

import java.util.Calendar

/** 一场课：可能由好几门课、好几个小节拼起来 */
data class Session(
    val startPeriod: Int,
    val endPeriod: Int,
    val startMinute: Int,
    val endMinute: Int,
    val courses: List<Course>
) {
    val startText: String get() = Sessions.hhmm(startMinute)
    val endText: String get() = Sessions.hhmm(endMinute)
    val first: Course get() = courses.first()
    val room: String get() = first.room
    val title: String get() = first.name
    val periodText: String
        get() = if (startPeriod == endPeriod) "第 $startPeriod 节" else "第 $startPeriod-$endPeriod 节"
}

object Sessions {
    const val LESSON_MINUTES = 45

    /** 11 个小节的开始时间（分钟数，从 0 点算），与教务处页面一致 */
    private val STARTS = intArrayOf(
        8 * 60, 8 * 60 + 55,
        10 * 60 + 10, 11 * 60 + 5,
        14 * 60, 14 * 60 + 55,
        16 * 60 + 10, 17 * 60 + 5,
        19 * 60, 19 * 60 + 55, 20 * 60 + 50
    )

    val PERIODS: Int get() = STARTS.size

    /**
     * 两段课之间隔多久算「同一场」。
     * 课间 10 分钟不恢复铃声，30 分钟大课间恢复 —— 取 15 分钟做分界。
     */
    private const val MERGE_GAP = 15

    fun startMinute(period: Int): Int = STARTS[(period - 1).coerceIn(0, STARTS.size - 1)]

    fun endMinute(period: Int): Int = startMinute(period) + LESSON_MINUTES

    fun hhmm(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

    /** 周一=1 … 周日=7，和 Course.day 一致 */
    fun todayDay(cal: Calendar = Calendar.getInstance()): Int {
        val d = cal.get(Calendar.DAY_OF_WEEK)
        return if (d == Calendar.SUNDAY) 7 else d - 1
    }

    fun nowMinute(cal: Calendar = Calendar.getInstance()): Int =
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

    fun todayKey(cal: Calendar = Calendar.getInstance()): String =
        "%04d-%02d-%02d".format(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )

    /** 今天有没有课（含周次判断），用来决定要不要跑守护服务 */
    fun dayCourses(t: Timetable, day: Int, week: Int): List<Course> =
        t.courses.filter { it.day == day && it.weeks.contains(week) }

    /**
     * 把一天的课合并成若干「场」：
     * 1-2 节和 3-4 节之间隔 30 分钟 → 两场；1-2 节和 1-2 节连着的下一段隔 10 分钟 → 一场。
     */
    fun ofDay(t: Timetable, day: Int, week: Int): List<Session> {
        val list = dayCourses(t, day, week)
            .sortedWith(compareBy({ it.start }, { it.end }))
        if (list.isEmpty()) return emptyList()

        val out = ArrayList<Session>()
        var curStartP = list[0].start
        var curEndP = list[0].end
        var curStartM = startMinute(list[0].start)
        var curEndM = endMinute(list[0].end)
        var bucket = arrayListOf(list[0])

        for (c in list.drop(1)) {
            val s = startMinute(c.start)
            val e = endMinute(c.end)
            if (s <= curEndM + MERGE_GAP) {
                // 还在同一场里：延长结束时间、把小节也并进来
                if (e > curEndM) {
                    curEndM = e
                    curEndP = c.end
                }
                bucket.add(c)
            } else {
                out.add(Session(curStartP, curEndP, curStartM, curEndM, bucket.toList()))
                bucket = arrayListOf(c)
                curStartP = c.start
                curEndP = c.end
                curStartM = s
                curEndM = e
            }
        }
        out.add(Session(curStartP, curEndP, curStartM, curEndM, bucket.toList()))
        return out
    }
}
