package com.lo.cranalyzer

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

object AssetsExtractor {

    private const val MARKER = ".extracted_v3"
    private const val ZIP_URL =
        "https://github.com/lowsungdizzy-star/CRAnalysis/releases/download/v1/segment.zip"

    fun extractIfNeeded(context: Context): File {
        val outDir = File(context.filesDir, "templates")
        val marker = File(outDir, MARKER)
        if (marker.exists()) return outDir

        if (outDir.exists()) outDir.deleteRecursively()
        outDir.mkdirs()

        val zipFile = File(context.filesDir, "segment.zip")
        val ok = if (zipFile.exists() && zipFile.length() > 1_000_000L) {
            true
        } else {
            download(ZIP_URL, zipFile)
        }
        if (!ok) return outDir

        try {
            FileInputStream(zipFile).use { fis ->
                ZipInputStream(fis).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory && name.endsWith(".png", true)) {
                            val parts = name.split("/").filter { it.isNotEmpty() }
                            val idx = parts.indexOfFirst { it.equals("segment", true) }
                            val cls: String?
                            val fileName: String
                            if (idx >= 0 && parts.size >= idx + 3) {
                                cls = parts[idx + 1]
                                fileName = parts.last()
                            } else if (parts.size >= 2) {
                                cls = parts[parts.size - 2]
                                fileName = parts.last()
                            } else {
                                cls = null
                                fileName = name
                            }
                            if (cls != null) {
                                val dir = File(outDir, cls)
                                dir.mkdirs()
                                val target = File(dir, fileName)
                                if (!target.exists()) {
                                    target.outputStream().use { out -> zis.copyTo(out) }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
            marker.writeText("ok")
        } catch (_: Exception) {
            try { marker.writeText("err") } catch (_: Exception) {}
        }
        return outDir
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
                    return dest.length() > 1_000_000L
                } else {
                    conn.disconnect()
                    return false
                }
            }
            false
        } catch (_: Exception) {
            try { conn?.disconnect() } catch (_: Exception) {}
            false
        }
    }
}
