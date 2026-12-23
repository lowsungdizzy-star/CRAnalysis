package com.lo.cranalyzer

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val reqOverlay = 1001
    private val reqCapture = 1002

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        val btn = TextView(this).apply {
            text = "Запуск V8"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(90, 40, 90, 40)

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 120f
                colors = intArrayOf(
                    0x33FFFFFF.toInt(),
                    0x11FFFFFF.toInt()
                )
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                setStroke(2, 0x55FFFFFF.toInt())
            }
            elevation = 20f
            setShadowLayer(30f, 0f, 12f, 0x88000000.toInt())
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)

            setOnClickListener { startFlow() }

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
    }

    private fun startFlow() {
        if (!Settings.canDrawOverlays(this)) {
            startActivityForResult(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")),
                reqOverlay
            )
        } else requestCapture()
    }

    private fun requestCapture() {
        val mgr = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(mgr.createScreenCaptureIntent(), reqCapture)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            reqOverlay -> requestCapture()
            reqCapture -> if (resultCode == RESULT_OK && data != null) {
                startForegroundService(Intent(this, OverlayService::class.java))
                val launch = packageManager.getLaunchIntentForPackage(
                    "com.supercell.clashroyale"
                )
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(launch)
                }
            }
        }
    }
}
