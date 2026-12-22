package com.gamebooster.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Choreographer
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.ServiceCompat
import kotlin.math.roundToInt

class FpsOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlay: TextView? = null
    private var frames = 0
    private var lastNs = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (lastNs == 0L) lastNs = frameTimeNanos
            frames++
            val elapsed = frameTimeNanos - lastNs
            if (elapsed >= 1_000_000_000L) {
                val fps = (frames * 1_000_000_000.0 / elapsed).roundToInt()
                overlay?.text = "FPS $fps"
                overlay?.setTextColor(
                    when {
                        fps >= 55 -> Color.GREEN
                        fps >= 30 -> Color.YELLOW
                        else -> Color.RED
                    }
                )
                frames = 0
                lastNs = frameTimeNanos
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (overlay == null && Booster.hasOverlay(this)) {
            addOverlay()
            lastNs = 0L
            frames = 0
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val channelId = "fps_overlay"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Contador de FPS", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Modo juego activo")
            .setContentText("Mostrando contador de FPS")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, notification, type)
    }

    private fun addOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val tv = TextView(this).apply {
            text = "FPS --"
            textSize = 14f
            setTextColor(Color.GREEN)
            setBackgroundColor(Color.argb(150, 0, 0, 0))
            setPadding(16, 8, 16, 8)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 80
        }
        wm.addView(tv, params)
        windowManager = wm
        overlay = tv
    }

    override fun onDestroy() {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        overlay?.let { windowManager?.removeView(it) }
        overlay = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
