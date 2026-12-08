/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 *
 * 学生个人信息（姓名 / 院系 / 专业）的本地存储。
 */
package com.hbeu.timetable.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 顶栏展示用的个人信息。
 *
 * 姓名：从课表页表头的「XXX的课表」里读，是教务自己写的，准。
 * 院系/专业：课表页里没有这两个字段，只能用户在顶栏弹窗里手填一次，存在本机。
 */
data class Profile(
    val name: String = "",
    val dept: String = "",
    val major: String = ""
) {
    /** "张三 · 计算机与信息科学学院 · 软件工程"，缺项自动跳过 */
    val subtitle: String
        get() = listOf(name, dept, major)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" · ")

    val isEmpty: Boolean
        get() = name.isBlank() && dept.isBlank() && major.isBlank()
}

object ProfileStore {
    private const val PREF = "hbeu_profile"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    /** 学号：登录时从课表页表头读到，只用来在个人信息里显示和判断换人 */
    fun studentId(ctx: Context): String = prefs(ctx).getString("xh", "") ?: ""

    fun load(ctx: Context): Profile {
        val sp = prefs(ctx)
        // 1.1：老版本从工作台顶栏猜的姓名可能是错的，清一次，让新逻辑重新读
        if (!sp.getBoolean("v2", false)) {
            sp.edit().remove("name").putBoolean("v2", true).apply()
        }
        // 1.12：老正则会连「第1学期」的「期」一起粘进姓名（期史宇浩），把手填的排除后修一次
        val raw = sp.getString("name", "") ?: ""
        if (raw.length == 4 && (raw.startsWith("期") || raw.startsWith("季")) &&
            !sp.getBoolean("manualName", false)
        ) {
            sp.edit().putString("name", raw.substring(1)).apply()
        }
        return Profile(
            name = (sp.getString("name", "") ?: ""),
            dept = sp.getString("dept", "") ?: "",
            major = sp.getString("major", "") ?: ""
        )
    }

    /** 用户在弹窗里手填的：姓名一旦和抓到的不同，就锁定，以后不再自动改 */
    fun saveManual(ctx: Context, p: Profile) {
        val sp = prefs(ctx)
        val old = load(ctx)
        val e = sp.edit()
            .putString("name", p.name.trim())
            .putString("dept", p.dept.trim())
            .putString("major", p.major.trim())
        if (p.name.trim() != old.name.trim()) e.putBoolean("manualName", true)
        e.apply()
    }

    /**
     * 从课表页表头抓到的姓名/学号：
     * - 学号变了（换人登录）→ 姓名覆盖，院系/专业一起作废；
     * - 用户自己改过姓名 → 不覆盖；
     * - 其余情况 → 覆盖（顺手修掉旧版本抓错的姓名）。
     */
    /** 像个人名：2-4 个汉字，且不是「课表/学期」这类词 */
    private fun looksLikeName(s: String): Boolean {
        val t = s.trim()
        if (t.length !in 2..4) return false
        return listOf("课表", "学期", "学年", "教务", "学生", "首页", "我的").none { t.contains(it) }
    }

    fun saveScrapedName(ctx: Context, name: String, xh: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        val sp = prefs(ctx)
        val oldXh = sp.getString("xh", "") ?: ""
        val switched = xh.isNotBlank() && oldXh.isNotBlank() && xh != oldXh
        if (switched) {
            sp.edit()
                .putString("name", n)
                .putString("xh", xh)
                .remove("dept")
                .remove("major")
                .putBoolean("manualName", false)
                .apply()
            return
        }
        // 用户手填的才是准的；但要是存着的是旧版本抓坏的（比如「期史宇浩」），还是要修
        val cur = sp.getString("name", "") ?: ""
        if (sp.getBoolean("manualName", false) && looksLikeName(cur)) return
        val e = sp.edit().putString("name", n)
        if (xh.isNotBlank()) e.putString("xh", xh)
        e.apply()
    }
}
