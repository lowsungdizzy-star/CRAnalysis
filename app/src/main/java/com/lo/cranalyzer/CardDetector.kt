package com.lo.cranalyzer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF

enum class ThreatClass { TANK, SWARM, RANGED, BUILDING, WINCON }

data class DetectedThreat(
    val rect: RectF,          // нормализованные координаты 0..1
    val cls: ThreatClass,
    val color: Int
)

class CardDetector {

    // Зоны в долях экрана — подстрой под свой девайс при необходимости
    var fieldTop = 0.16f
    var fieldBottom = 0.70f
    var fieldLeft = 0.06f
    var fieldRight = 0.94f

    fun detect(bitmap: Bitmap): List<DetectedThreat> {
        val sw = 160
        val sh = (bitmap.height.toFloat() * sw / bitmap.width).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bitmap, sw, sh, false)

        val topY = (fieldTop * sh).toInt()
        val bottomY = (fieldBottom * sh).toInt()
        val leftX = (fieldLeft * sw).toInt()
        val rightX = (fieldRight * sw).toInt()

        val mask = Array(sh) { BooleanArray(sw) }
        for (y in topY until bottomY) {
            for (x in leftX until rightX) {
                val c = small.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val max = maxOf(r, g, b)
                val min = minOf(r, g, b)
                val sat = if (max == 0) 0f else (max - min).toFloat() / max
                val isGrass = g > r * 1.15f && g > b * 1.1f
                if (sat > 0.35f && max > 70 && !isGrass) {
                    mask[y][x] = true
                }
            }
        }

        val visited = Array(sh) { BooleanArray(sw) }
        val comps = mutableListOf<Pair<RectF, Int>>()
        val queue = java.util.ArrayDeque<Pair<Int, Int>>()

        for (y in topY until bottomY) {
            for (x in leftX until rightX) {
                if (mask[y][x] && !visited[y][x]) {
                    queue.clear()
                    queue.add(x to y)
                    visited[y][x] = true
                    var minX = x; var maxX = x; var minY = y; var maxY = y
                    var count = 0
                    while (queue.isNotEmpty()) {
                        val (cx, cy) = queue.removeFirst()
                        count++
                        if (cx < minX) minX = cx
                        if (cx > maxX) maxX = cx
                        if (cy < minY) minY = cy
                        if (cy > maxY) maxY = cy
                        val dirs = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
                        for ((dx, dy) in dirs) {
                            val nx = cx + dx
                            val ny = cy + dy
                            if (nx in leftX until rightX && ny in topY until bottomY &&
                                mask[ny][nx] && !visited[ny][nx]
                            ) {
                                visited[ny][nx] = true
                                queue.add(nx to ny)
                            }
                        }
                    }
                    if (count > 25) {
                        val rect = RectF(
                            minX.toFloat() / sw,
                            minY.toFloat() / sh,
                            maxX.toFloat() / sw,
                            maxY.toFloat() / sh
                        )
                        comps.add(rect to count)
                    }
                }
            }
        }
        small.recycle()

        val result = mutableListOf<DetectedThreat>()
        for ((rect, count) in comps) {
            val ratio = rect.width() / rect.height().coerceAtLeast(0.001f)
            val cls = when {
                count > 140 -> ThreatClass.TANK
                count > 90 && ratio in 0.7f..1.4f -> ThreatClass.BUILDING
                count > 45 -> ThreatClass.RANGED
                else -> ThreatClass.SWARM
            }
            val color = when (cls) {
                ThreatClass.TANK, ThreatClass.WINCON -> 0xFFFF3B30.toInt()
                ThreatClass.BUILDING -> 0xFFAF52DE.toInt()
                ThreatClass.RANGED -> 0xFFFF9500.toInt()
                ThreatClass.SWARM -> 0xFFFFCC00.toInt()
            }
            result.add(DetectedThreat(rect, cls, color))
        }
        return result.sortedByDescending { it.rect.width() * it.rect.height() }.take(5)
    }
}
