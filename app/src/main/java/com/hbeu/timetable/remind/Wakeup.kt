/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：每天早起把守护服务叫醒（闹钟 + 开机自启），没课的日子不叫。
 */
package com.hbeu.timetable.remind

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.hbeu.timetable.data.Settings
import java.util.Calendar

object Scheduler {
    private const val ACTION_DAILY = "com.hbeu.timetable.remind.DAILY"
    private const val REQ = 4101

    /** 每天几点叫醒服务；提前到第一节课之前很久，服务自己会等到上课时间 */
    private const val WAKE_HOUR = 5
    private const val WAKE_MINUTE = 50

    private fun pending(ctx: Context): PendingIntent {
        val i = Intent(ctx, WakeupReceiver::class.java).setAction(ACTION_DAILY)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getBroadcast(ctx, REQ, i, flags)
    }

    fun scheduleDaily(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, WAKE_HOUR)
            set(Calendar.MINUTE, WAKE_MINUTE)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
        }
        val at = cal.timeInMillis
        val pi = pending(ctx)
        try {
            // 有「闹钟和提醒」权限就用精确的，没有就退回不精确的（可能晚几分钟，但服务里会补算）
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pending(ctx))
    }
}

/** 每天定时、开机、装完新版本都会走到这里 */
class WakeupReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        // 不管什么原因醒来，都先把明天的闹钟排上，防止被系统清掉后彻底不响了
        Scheduler.scheduleDaily(ctx)

        val p = Settings.load(ctx)
        if (!p.silent && !p.remind) return
        if (Guard.isPaused(ctx)) return
        val day = Guard.today(ctx) ?: return
        if (day.sessions.isEmpty()) return

        try {
            Guard.start(ctx)
        } catch (e: Exception) {
            // 后台启动前台服务被限制时静默失败，用户下次打开 App 会补上
        }
    }
}

/** 上课提醒上那个「今天没有这节课」按钮 */
class SkipReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Guard.ACTION_SKIP) return
        val key = intent.getStringExtra("key") ?: return
        Guard.skipThisOnce(ctx, key, intent.getIntExtra("id", 0))
    }
}
