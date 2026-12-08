/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：上课自动静音 + 上课前提醒的核心逻辑（不碰界面，服务每分钟调一次 [tick]）。
 */
package com.hbeu.timetable.remind

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.core.app.NotificationCompat
import com.hbeu.timetable.MainActivity
import com.hbeu.timetable.data.Prefs
import com.hbeu.timetable.data.Session
import com.hbeu.timetable.data.Sessions
import com.hbeu.timetable.data.Settings
import com.hbeu.timetable.data.Timetable
import com.hbeu.timetable.data.TimetableStore
import com.hbeu.timetable.data.WeekUtil

object Guard {
    const val CH_GUARD = "guard"
    const val CH_REMIND = "remind"
    const val ID_GUARD = 1001
    const val ID_NOTE = 1003

    private const val SP = "hbeu_guard"
    private const val K_DAY = "day"
    private const val K_MUTED = "muted"
    private const val K_ORIG = "orig"
    private const val K_REMINDED = "reminded"
    private const val K_SKIP = "skip"
    const val ACTION_SKIP = "com.hbeu.timetable.remind.SKIP"

    /** 通知栏那条常驻通知：有课的时候显示现在在干什么 */
    data class Live(
        val running: Boolean = false,
        val session: Session? = null,
        val silentUntil: Int? = null,
        val next: Session? = null,
        val paused: Boolean = false
    )

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_GUARD, "课表守护", NotificationManager.IMPORTANCE_MIN).apply {
                description = "上课自动静音时通知栏里的那条"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REMIND, "上课提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "上课前提醒你要去哪儿"
                setShowBadge(true)
                enableVibration(true)
            }
        )
    }

    // ---------- 服务开关 ----------

    fun start(ctx: Context) {
        val i = Intent(ctx, GuardService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(i)
        } else {
            ctx.startService(i)
        }
    }

    fun stop(ctx: Context) {
        ctx.stopService(Intent(ctx, GuardService::class.java))
    }

    // ---------- 今天这一天的上下文 ----------

    data class Day(val timetable: Timetable, val week: Int, val day: Int, val sessions: List<Session>)

    fun today(ctx: Context): Day? {
        val t = TimetableStore.loadCurrent(ctx) ?: return null
        val week = WeekUtil.currentWeek(t.termStart, t.totalWeeks).coerceIn(1, t.totalWeeks.coerceAtLeast(1))
        val day = Sessions.todayDay()
        return Day(t, week, day, Sessions.ofDay(t, day, week))
    }

    fun isPaused(ctx: Context): Boolean = Settings.load(ctx).pausedDay == Sessions.todayKey()

    // ---------- 铃声 ----------

    fun canChangeRinger(ctx: Context): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    private fun audio(ctx: Context): AudioManager? =
        ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    // ---------- 每分钟的推进 ----------

    /**
     * 推进一次：切铃声、发提醒。
     * 返回 true 表示还需要继续跑，false 表示今天没事了可以退出。
     */
    fun tick(ctx: Context): Live {
        ensureChannels(ctx)
        val p = Settings.load(ctx)
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val todayKey = Sessions.todayKey()
        if (sp.getString(K_DAY, "") != todayKey) {
            // 换天了：清掉昨天的状态
            sp.edit().putString(K_DAY, todayKey).putBoolean(K_MUTED, false)
                .putStringSet(K_REMINDED, emptySet()).putStringSet(K_SKIP, emptySet()).apply()
        }

        val day = today(ctx)
        val now = Sessions.nowMinute()
        val paused = isPaused(ctx)

        if (day == null || paused || (!p.silent && !p.remind)) {
            restoreIfMuted(ctx)
            return Live(running = false, paused = paused)
        }

        val sessions = day.sessions
        val active = sessions.firstOrNull { now >= it.startMinute && now < it.endMinute }
        val next = sessions.firstOrNull { it.startMinute > now }
        val muted = sp.getBoolean(K_MUTED, false)
        val am = audio(ctx)

        // —— 静音 ——
        if (p.silent && am != null && canChangeRinger(ctx)) {
            if (active != null && !muted) {
                sp.edit().putBoolean(K_MUTED, true)
                    .putInt(K_ORIG, am.ringerMode).apply()
                try {
                    am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                } catch (e: SecurityException) {
                    sp.edit().putBoolean(K_MUTED, false).apply()
                }
            } else if (active != null && muted && am.ringerMode != AudioManager.RINGER_MODE_VIBRATE) {
                // 用户自己改回去了：不抢，只提醒一句下一节还会自动切
                sp.edit().putBoolean(K_MUTED, false).apply()
                notifyManual(ctx)
            } else if (active == null && muted) {
                restoreIfMuted(ctx)
            }
        } else if (active == null) {
            restoreIfMuted(ctx)
        }

        // —— 提醒 ——
        if (p.remind && sessions.isNotEmpty()) {
            val target = if (p.firstOnly) firstOfHalfDay(sessions) else sessions
            val done = sp.getStringSet(K_REMINDED, emptySet())?.toMutableSet() ?: mutableSetOf()
            val skipped = sp.getStringSet(K_SKIP, emptySet())?.toMutableSet() ?: mutableSetOf()
            for (s in target) {
                val at = s.startMinute - p.leadMinutes
                val key = "${s.startPeriod}-${s.startMinute}"
                if (now >= at && now < s.startMinute && !done.contains(key) && !skipped.contains(key)) {
                    notifyRemind(ctx, s, p, key)
                    done.add(key)
                    sp.edit().putStringSet(K_REMINDED, done).apply()
                }
            }
        }

        val endOfDay = sessions.maxOfOrNull { it.endMinute } ?: 0
        val keep = now < endOfDay + 20
        return Live(
            running = keep,
            session = active,
            silentUntil = if (muted && active != null) active.endMinute else null,
            next = next,
            paused = paused
        )
    }

    /** 每个半天（上午/下午/晚上）的第一场 */
    private fun firstOfHalfDay(sessions: List<Session>): List<Session> {
        val out = ArrayList<Session>()
        for (s in sessions) {
            val half = when {
                s.startMinute < 12 * 60 -> 0
                s.startMinute < 18 * 60 -> 1
                else -> 2
            }
            if (out.none { h(it) == half }) out.add(s)
        }
        return out
    }

    private fun h(s: Session): Int = when {
        s.startMinute < 12 * 60 -> 0
        s.startMinute < 18 * 60 -> 1
        else -> 2
    }

    fun restoreIfMuted(ctx: Context) {
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        if (!sp.getBoolean(K_MUTED, false)) return
        sp.edit().putBoolean(K_MUTED, false).apply()
        val am = audio(ctx) ?: return
        val orig = sp.getInt(K_ORIG, AudioManager.RINGER_MODE_NORMAL)
        if (am.ringerMode == AudioManager.RINGER_MODE_VIBRATE) {
            try {
                am.ringerMode = orig
            } catch (e: SecurityException) {
                // 权限被撤了，只能算了
            }
        }
    }

    // ---------- 通知 ----------

    private fun contentIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getActivity(ctx, 0, i, flags)
    }

    fun guardNotification(ctx: Context, live: Live): Notification {
        val title = when {
            live.paused -> "今天已暂停"
            live.silentUntil != null -> "静音中 · ${Sessions.hhmm(live.silentUntil)} 恢复"
            live.session != null -> "上课中 · ${live.session.title}"
            live.next != null -> "下一场 ${live.next.startText} · ${live.next.title}"
            else -> "课表守护中"
        }
        val text = when {
            live.paused -> "明天会自动恢复"
            live.silentUntil != null -> live.session?.let { "${it.title} · ${it.room}" } ?: "铃声已切到振动"
            live.next != null -> "${live.next.periodText} · ${live.next.room}"
            else -> "今天没有更多安排了"
        }
        return NotificationCompat.Builder(ctx, CH_GUARD)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(contentIntent(ctx))
            .build()
    }

    fun notifyRemind(ctx: Context, s: Session, p: Prefs, key: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val title = "${p.leadMinutes} 分钟后上课"
        val body = buildString {
            append(s.title)
            if (s.room.isNotBlank()) append(" · ").append(s.room)
            append(" · ").append(s.periodText).append(" ").append(s.startText)
        }
        val n = NotificationCompat.Builder(ctx, CH_REMIND)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(contentIntent(ctx))
            .addAction(0, "今天没有这节课", skipIntent(ctx, key, 2000 + s.startPeriod))
            .build()
        try {
            nm.notify(2000 + s.startPeriod, n)
        } catch (e: SecurityException) {
            // 没给通知权限就算了
        }
    }

    /** 「今天没有这节课」：把今天这一次标记成跳过，并把通知收掉 */
    fun skipThisOnce(ctx: Context, key: String, notifyId: Int) {
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        val set = sp.getStringSet(K_SKIP, emptySet())?.toMutableSet() ?: mutableSetOf()
        set.add(key)
        sp.edit().putStringSet(K_SKIP, set).apply()
        val nm = ctx.getSystemService(NotificationManager::class.java)
        try {
            nm?.cancel(notifyId)
        } catch (e: Exception) {
        }
    }

    private fun skipIntent(ctx: Context, key: String, notifyId: Int): PendingIntent {
        val i = Intent(ctx, SkipReceiver::class.java)
            .setAction(ACTION_SKIP)
            .putExtra("key", key)
            .putExtra("id", notifyId)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getBroadcast(ctx, notifyId, i, flags)
    }

    private fun notifyManual(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val n = NotificationCompat.Builder(ctx, CH_REMIND)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode)
            .setContentTitle("你自己改回响铃了")
            .setContentText("下一节课开始时会再自动切到振动")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent(ctx))
            .build()
        try {
            nm.notify(ID_NOTE, n)
        } catch (e: SecurityException) {
        }
    }

    // ---------- 权限 ----------

    fun hasNotifyPermission(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun dndGranted(ctx: Context): Boolean {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    fun batteryExempt(ctx: Context): Boolean {
        val pm = ctx.getSystemService(android.os.PowerManager::class.java) ?: return false
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }

    /** 打开系统的「免打扰访问权限」页 */
    fun openDndSettings(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(AndroidSettings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
        }
    }
}
