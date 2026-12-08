/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：常驻前台服务，每 20 秒推一次 [Guard.tick]，负责切铃声和发上课提醒。
 */
package com.hbeu.timetable.remind

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper

class GuardService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private val ticker = object : Runnable {
        override fun run() {
            val live = try {
                Guard.tick(this@GuardService)
            } catch (e: Exception) {
                Guard.Live(running = false)
            }
            if (live.running) {
                notifyLive(live)
                handler.postDelayed(this, 20_000L)
            } else {
                stopSelf()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Guard.ensureChannels(this)
        try {
            startForeground(Guard.ID_GUARD, Guard.guardNotification(this, Guard.Live()))
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            handler.post(ticker)
        }
        return START_STICKY
    }

    private fun notifyLive(live: Guard.Live) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        try {
            nm.notify(Guard.ID_GUARD, Guard.guardNotification(this, live))
        } catch (e: SecurityException) {
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        Guard.restoreIfMuted(this)
        super.onDestroy()
    }
}
