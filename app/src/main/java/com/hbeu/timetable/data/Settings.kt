/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：本地偏好设置（上课静音 / 上课提醒 / 天气开关），存在 SharedPreferences。
 */
package com.hbeu.timetable.data

import android.content.Context

/**
 * 所有开关都存在一个 SharedPreferences 里，键名保持稳定，方便以后加迁移。
 *
 * 默认值取的是「装上就有用」的那一档：
 * - 天气默认开（不需要任何权限，失败也只是显示 --）
 * - 静音和提醒默认关，因为要先拿到系统权限，向导走完才由用户打开
 */
data class Prefs(
    /** 上课自动切振动 */
    val silent: Boolean = false,
    /** 上课前提醒 */
    val remind: Boolean = false,
    /** 提前多少分钟提醒 */
    val leadMinutes: Int = 10,
    /** true = 只在每个半天第一节课前提醒；false = 每节课都提醒（连堂算一次） */
    val firstOnly: Boolean = false,
    /** 今天暂停（存 yyyy-MM-dd，等于今天就说明今天被跳过） */
    val pausedDay: String = "",
    /** 周条里显示气温 */
    val showTemp: Boolean = true,
    /** 周条里显示天气 */
    val showWeather: Boolean = true,
    /** 权限向导是否已经走完过一遍 */
    val guided: Boolean = false
)

object Settings {
    private const val SP = "hbeu_pref"
    private const val K_SILENT = "silent"
    private const val K_REMIND = "remind"
    private const val K_LEAD = "leadMinutes"
    private const val K_FIRST = "firstOnly"
    private const val K_PAUSE = "pausedDay"
    private const val K_TEMP = "showTemp"
    private const val K_WEATHER = "showWeather"
    private const val K_GUIDED = "guided"

    fun load(ctx: Context): Prefs {
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        return Prefs(
            silent = sp.getBoolean(K_SILENT, false),
            remind = sp.getBoolean(K_REMIND, false),
            leadMinutes = sp.getInt(K_LEAD, 10),
            firstOnly = sp.getBoolean(K_FIRST, false),
            pausedDay = sp.getString(K_PAUSE, "") ?: "",
            showTemp = sp.getBoolean(K_TEMP, true),
            showWeather = sp.getBoolean(K_WEATHER, true),
            guided = sp.getBoolean(K_GUIDED, false)
        )
    }

    private fun edit(ctx: Context, block: (android.content.SharedPreferences.Editor) -> Unit) {
        val e = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
        block(e)
        e.apply()
    }

    fun setSilent(ctx: Context, v: Boolean) = edit(ctx) { it.putBoolean(K_SILENT, v) }
    fun setRemind(ctx: Context, v: Boolean) = edit(ctx) { it.putBoolean(K_REMIND, v) }
    fun setLead(ctx: Context, v: Int) = edit(ctx) { it.putInt(K_LEAD, v) }
    fun setFirstOnly(ctx: Context, v: Boolean) = edit(ctx) { it.putBoolean(K_FIRST, v) }
    fun setPausedDay(ctx: Context, v: String) = edit(ctx) { it.putString(K_PAUSE, v) }
    fun setShowTemp(ctx: Context, v: Boolean) = edit(ctx) { it.putBoolean(K_TEMP, v) }
    fun setShowWeather(ctx: Context, v: Boolean) = edit(ctx) { it.putBoolean(K_WEATHER, v) }
    fun setGuided(ctx: Context, v: Boolean) = edit(ctx) { it.putBoolean(K_GUIDED, v) }

    /** 上一个提前量，用来做 5 / 10 / 15 / 20 / 30 的循环选择 */
    val LEADS = listOf(5, 10, 15, 20, 30)
}
