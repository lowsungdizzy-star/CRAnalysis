package com.lo.cranalyzer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val reqOverlay = 1001
    private val reqCapture = 1002
    private val reqNotif = 1003

    private lateinit var btn: TextView
    private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        btn = TextView(this).apply {
            text = "Запуск V8"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(90, 40, 90, 40)

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 120f
                colors = intArrayOf(0x33FFFFFF.toInt(), 0x11FFFFFF.toInt())
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                setStroke(2, 0x55FFFFFF.toInt())
            }
            elevation = 20f
            setShadowLayer(30f, 0f, 12f, 0x88000000.toInt())
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)

            setOnClickListener { onButton() }

            setOnTouchListener { v, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(220)
                            .setInterpolator(OvershootInterpolator())
                            .start()
                    }
                }
                false
            }
        }

        root.addView(btn, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), reqNotif)
        }
    }

    private fun onButton() {
        if (running) {
            stopService(Intent(this, OverlayService::class.java))
            running = false
            btn.text = "Запуск V8"
            return
        }

        EngineRev.play(1000)

        if (!Settings.canDrawOverlays(this)) {
            startActivityForResult(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                ),
                reqOverlay
            )
        } else {
            requestCapture()
        }
    }

    private fun requestCapture() {
        val mgr = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(mgr.createScreenCaptureIntent(), reqCapture)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            reqOverlay -> {
                if (Settings.canDrawOverlays(this)) requestCapture()
            }
            reqCapture -> {
                if (resultCode == RESULT_OK && data != null) {
                    val svc = Intent(this, OverlayService::class.java).apply {
                        putExtra("code", resultCode)
                        putExtra("data", data)
                    }
                    startForegroundService(svc)
                    running = true
                    btn.text = "Выключить"
                    btn.postDelayed({ launchGame() }, 350)
                }
            }
        }
    }

    private fun launchGame() {
        val pkg = "com.supercell.clashroyale"
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
        } else {
            Toast.makeText(this, "Clash Royale не найдена", Toast.LENGTH_LONG).show()
            try {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
    }
}
