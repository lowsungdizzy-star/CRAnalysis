package com.lo.cranalyzer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.RectF
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: OverlayView
    private var capture: ScreenCapture? = null
    private var projection: MediaProjection? = null
    private val handler = Handler(Looper.getMainLooper())
    private val detector = CardDetector()
    private val engine = Engine(DEFAULT_DECK)

    private val tick = object : Runnable {
        override fun run() {
            analyzeFrame()
            handler.postDelayed(this, 450)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayView = OverlayView(this)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(overlayView, params)

        val ch = NotificationChannel("cr", "CR Analyzer", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        val notif = NotificationCompat.Builder(this, "cr")
            .setContentTitle("CR Analyzer")
            .setContentText("Анализ поля")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notif)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (capture == null && intent != null) {
            val code = intent.getIntExtra("code", 0)
            val data = intent.getParcelableExtra<Intent>("data")
            if (data != null) {
                try {
                    val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    projection = mgr.getMediaProjection(code, data)
                    val dm = DisplayMetrics()
                    @Suppress("DEPRECATION")
                    windowManager.defaultDisplay.getRealMetrics(dm)
                    capture = ScreenCapture(
                        projection!!, dm.widthPixels, dm.heightPixels, dm.densityDpi
                    ).also { it.start() }
                    handler.post(tick)
                } catch (_: Exception) {
                }
            }
        }
        return START_STICKY
    }

    private fun analyzeFrame() {
        val bmp = capture?.latest() ?: return
        val threats = detector.detect(bmp)
        val field = RectF(
            detector.fieldLeft, detector.fieldTop,
            detector.fieldRight, detector.fieldBottom
        )
        val advices = engine.analyze(threats, field)
        overlayView.threats = threats
        overlayView.advice = advices.firstOrNull()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        capture?.release()
        capture = null
        if (::overlayView.isInitialized) {
            try {
                windowManager.removeView(overlayView)
            } catch (_: Exception) {
            }
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
