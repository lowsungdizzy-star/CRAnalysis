package com.lo.cranalyzer

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

object AssetsExtractor {

    private const val BASE_URL =
        "https://github.com/lowsungdizzy-star/CRAnalysis/releases/download/V3"

    @Volatile
    var lastStatus: String = "ожидание"
        private set

    fun ensureFiles(context: Context): Pair<File, File> {
        val dir = File(context.filesDir, "model")
        dir.mkdirs()

        val modelFile = File(dir, "cr_detector.tflite")
        val labelsFile = File(dir, "labels.txt")

        if (!modelFile.exists() || modelFile.length() < 100_000L) {
            lastStatus = "скачивание модели…"
            if (!download("$BASE_URL/cr_detector.tflite", modelFile)) {
                lastStatus = if (lastStatus == "скачивание модели…") "ошибка сети модели" else lastStatus
            }
        }

        if (!labelsFile.exists() || labelsFile.length() < 10L) {
            lastStatus = "скачивание labels…"
            if (!download("$BASE_URL/labels.txt", labelsFile)) {
                lastStatus = if (lastStatus == "скачивание labels…") "ошибка сети labels" else lastStatus
            }
        }

        if (modelFile.exists() && labelsFile.exists()) {
            lastStatus = "файлы готовы"
        }
        return modelFile to labelsFile
    }

    private fun download(urlStr: String, dest: File): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            var current = URL(urlStr)
            var redirects = 0
            while (redirects < 5) {
                conn = (current.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "CRAnalyzer")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: return false
                    current = URL(loc)
                    conn.disconnect()
                    redirects++
                } else if (code == 200) {
                    conn.inputStream.use { input ->
                        FileOutputStream(dest).use { out -> input.copyTo(out) }
                    }
                    conn.disconnect()
                    return dest.length() > 100L
                } else {
                    lastStatus = "HTTP $code"
                    conn.disconnect()
                    return false
                }
            }
            false
        } catch (e: Exception) {
            lastStatus = "сеть: ${e.javaClass.simpleName}"
            try { conn?.disconnect() } catch (_: Exception) {}
            false
        }
    }
}
