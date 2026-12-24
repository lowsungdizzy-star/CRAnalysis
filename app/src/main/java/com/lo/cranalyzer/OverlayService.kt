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

    @Volatile
    private var detector: CardDetector? = null

    private val tracker = Tracker()
    private val engine = Engine()
    private val handler = Handler(Looper.getMainLooper())

    private val field = RectF(0.06f, 0.16f, 0.94f, 0.70f)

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

        overlayView.status = "запуск…"

        Thread {
            try {
                val d = CardDetector(applicationContext)
                detector = d
                handler.post {
                    overlayView.status = if (d.modelReady) {
                        "Модель готова"
                    } else {
                        "Модель не загрузилась: ${d.lastError}"
                    }
                }
            } catch (t: Throwable) {
                handler.post {
                    overlayView.status = "Ошибка: ${t.javaClass.simpleName}:${t.message?.take(40)}"
                }
            }
        }.start()

        val ch = NotificationChannel("cr", "CR Analyzer", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        val notif = NotificationCompat.Builder(this, "cr")
            .setContentTitle("CR Analyzer")
            .setContentText("Анализ поля")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(1, notif)
            }
        } catch (t: Throwable) {
            overlayView.status = "foreground err: ${t.javaClass.simpleName}"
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

                    // половинное разрешение — меньше памяти и быстрее
                    val capW = (dm.widthPixels / 2).coerceAtLeast(360)
                    val capH = (dm.heightPixels / 2).coerceAtLeast(640)
                    val capDpi = (dm.densityDpi / 2).coerceAtLeast(120)

                    capture = ScreenCapture(
                        projection!!, capW, capH, capDpi
                    ).also { it.start() }
                    handler.post(tick)
                } catch (t: Throwable) {
                    overlayView.status = "capture err: ${t.javaClass.simpleName}"
                }
            }
        }
        return START_STICKY
    }

    private fun analyzeFrame() {
        try {
            val d = detector ?: run {
                overlayView.status = "Детектор не готов"
                return
            }
            if (!d.modelReady) {
                overlayView.status = "Модель не загрузилась: ${d.lastError}"
                return
            }
            val bmp = capture?.latest() ?: return
            val raw = d.detect(bmp)
            val enemy = raw.filter { it.rect.centerY() < 0.60f }
            val tracked = tracker.update(enemy)
            val advices = engine.analyze(tracked, field)
            overlayView.threats = tracked
            overlayView.advice = advices.firstOrNull()
            overlayView.status = "Найдено: ${tracked.size}"
        } catch (t: Throwable) {
            overlayView.status = "detect err: ${t.javaClass.simpleName}:${t.message?.take(40)}"
        }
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
