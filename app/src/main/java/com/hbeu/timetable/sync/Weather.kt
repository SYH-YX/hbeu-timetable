/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：拉取学校所在地（孝感）的实时天气和今天的逐小时预报，缓存到本地，并翻成中文。
 */
package com.hbeu.timetable.sync

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 某个整点的预报：天气码 + 降水概率 */
data class HourWeather(val hour: Int, val code: Int, val pop: Int)

/** 一次天气读数；[at] 是拉到它的时间戳（毫秒） */
data class WeatherNow(
    val temp: Int,
    val code: Int,
    val at: Long,
    val hours: List<HourWeather> = emptyList()
)

object Weather {
    private const val SP = "hbeu_weather"
    private const val K_TEMP = "temp"
    private const val K_CODE = "code"
    private const val K_AT = "at"
    private const val K_HOURS = "hours"

    /** 湖北工程学院（孝感）的位置，用户选了「固定按孝感算」 */
    private const val LAT = "30.92"
    private const val LON = "113.92"

    private const val URL_TMPL =
        "https://api.open-meteo.com/v1/forecast?latitude=%s&longitude=%s" +
            "&current=temperature_2m,weather_code" +
            "&hourly=weather_code,precipitation_probability&forecast_days=1" +
            "&timezone=Asia%%2FShanghai"

    /** 缓存多久之内算新鲜，超过就不主动再拉（打开 App 时的判断） */
    const val FRESH_MS = 30 * 60 * 1000L

    /** 超过这个时间的数据不再显示，宁可显示 -- 也不给错的 */
    const val STALE_MS = 6 * 60 * 60 * 1000L

    fun load(ctx: Context): WeatherNow? {
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val at = sp.getLong(K_AT, 0L)
        if (at <= 0L) return null
        val hours = (sp.getString(K_HOURS, "") ?: "").split(',')
            .mapNotNull { seg ->
                val p = seg.split(':')
                val h = p.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                HourWeather(h, p.getOrNull(1)?.toIntOrNull() ?: -1, p.getOrNull(2)?.toIntOrNull() ?: 0)
            }
        return WeatherNow(sp.getInt(K_TEMP, 0), sp.getInt(K_CODE, -1), at, hours)
    }

    /** 给界面用的：太旧了就当没有 */
    fun display(ctx: Context): WeatherNow? {
        val w = load(ctx) ?: return null
        if (System.currentTimeMillis() - w.at > STALE_MS) return null
        return w
    }

    fun fresh(ctx: Context): Boolean {
        val w = load(ctx) ?: return false
        return System.currentTimeMillis() - w.at <= FRESH_MS
    }

    private fun save(ctx: Context, temp: Int, code: Int, hours: List<HourWeather>) {
        val packed = hours.joinToString(",") { "${it.hour}:${it.code}:${it.pop}" }
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
            .putInt(K_TEMP, temp)
            .putInt(K_CODE, code)
            .putLong(K_AT, System.currentTimeMillis())
            .putString(K_HOURS, packed)
            .apply()
    }

    /** 同步拉一次；调用方自己放到 IO 线程里。返回是否成功 */
    fun refresh(ctx: Context): Boolean {
        return try {
        val conn = (URL(URL_TMPL.format(LAT, LON)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 5000
            requestMethod = "GET"
            setRequestProperty("User-Agent", Jwglxt.DESKTOP_UA)
        }
        try {
            if (conn.responseCode != 200) return false
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val cur = root.getJSONObject("current")
            val t = Math.round(cur.getDouble("temperature_2m")).toInt()
            val code = cur.optInt("weather_code", -1)

            val hourly = root.optJSONObject("hourly")
            val codes = hourly?.optJSONArray("weather_code")
            val pops = hourly?.optJSONArray("precipitation_probability")
            val times = hourly?.optJSONArray("time")
            val list = ArrayList<HourWeather>()
            if (codes != null && times != null) {
                for (i in 0 until codes.length()) {
                    val iso = times.optString(i, "")          // 2026-12-08T15:00
                    val h = iso.substringAfter('T', "").take(2).toIntOrNull() ?: continue
                    list.add(
                        HourWeather(
                            hour = h,
                            code = codes.optInt(i, -1),
                            pop = pops?.optInt(i, 0) ?: 0
                        )
                    )
                }
            }
            save(ctx, t, code, list)
            true
        } finally {
            conn.disconnect()
        }
        } catch (e: Exception) {
            false
        }
    }

    /** WMO 天气码 → 中文，够用就行 */
    fun text(code: Int): String = when (code) {
        0 -> "晴"
        1 -> "少云"
        2 -> "多云"
        3 -> "阴"
        45, 48 -> "雾"
        51, 53, 55 -> "毛毛雨"
        56, 57 -> "冻雨"
        61 -> "小雨"
        63 -> "中雨"
        65 -> "大雨"
        66, 67 -> "冻雨"
        71 -> "小雪"
        73 -> "中雪"
        75 -> "大雪"
        77 -> "雪粒"
        80 -> "阵雨"
        81 -> "强阵雨"
        82 -> "暴雨"
        85, 86 -> "阵雪"
        95 -> "雷阵雨"
        96, 99 -> "雷雨冰雹"
        else -> ""
    }

    /**
     * 「下课后会不会淋着」那行小字：
     * 从 [afterHour] 之后开始找第一段雨雪，降水概率过 40% 才提示，控制在 8 个字以内。
     */
    fun hint(w: WeatherNow?, afterHour: Int): String {
        if (w == null || w.hours.isEmpty()) return ""
        val h = w.hours.firstOrNull { it.hour >= afterHour && it.pop >= 40 && bad(it.code) }
            ?: return ""
        val what = when (kind(h.code)) {
            Kind.SNOW -> "雪"
            Kind.THUNDER -> "雷雨"
            else -> "雨"
        }
        return "${h.hour} 点后有$what"
    }

    private fun bad(code: Int): Boolean {
        val k = kind(code)
        return k == Kind.RAIN || k == Kind.SNOW || k == Kind.THUNDER
    }

    /** 图标种类，DrawScope 里按这个画 */
    enum class Kind { SUN, CLOUD_SUN, CLOUD, RAIN, SNOW, THUNDER, FOG, NONE }

    fun kind(code: Int): Kind = when (code) {
        0 -> Kind.SUN
        1, 2 -> Kind.CLOUD_SUN
        3 -> Kind.CLOUD
        45, 48 -> Kind.FOG
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> Kind.RAIN
        71, 73, 75, 77, 85, 86 -> Kind.SNOW
        95, 96, 99 -> Kind.THUNDER
        else -> Kind.NONE
    }
}
