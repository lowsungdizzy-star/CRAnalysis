package com.lo.cranalyzer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class DetectedThreat(
    val label: String,
    val rect: RectF,
    val color: Int,
    val score: Float
)

fun threatColor(label: String): Int = when {
    label.contains("giant", true) || label.contains("golem", true) ||
        label.contains("pekka", true) || label.contains("balloon", true) ||
        label.contains("lava-hound", true) || label.contains("electro-giant", true) ->
        0xFFFF3B30.toInt()
    label.contains("hog", true) || label.contains("miner", true) ||
        label.contains("ram", true) || label.contains("bandit", true) ||
        label.contains("knight", true) -> 0xFFFF453A.toInt()
    label.contains("wizard", true) || label.contains("musketeer", true) ||
        label.contains("archer", true) || label.contains("princess", true) ||
        label.contains("hunter", true) || label.contains("firecracker", true) ->
        0xFFFF9500.toInt()
    label.contains("skeleton", true) || label.contains("goblin", true) ||
        label.contains("bat", true) || label.contains("minion", true) ||
        label.contains("spirit", true) -> 0xFFFFCC00.toInt()
    label.contains("cannon", true) || label.contains("tesla", true) ||
        label.contains("tombstone", true) || label.contains("tower", true) ||
        label.contains("x-bow", true) || label.contains("mortar", true) -> 0xFFAF52DE.toInt()
    else -> 0xFF00C7BE.toInt()
}

class CardDetector(context: Context) {

    private data class Sprite(
        val name: String,
        val gray: Mat,
        val blocks: FloatArray // 4x4x3 средних RGB по непрозрачным пикселям
    )

    private val templates = mutableListOf<Sprite>()

    val templateCount: Int get() = templates.size

    // Зоны арены в долях экрана
    var fieldTop = 0.16f
    var fieldBottom = 0.70f
    var fieldLeft = 0.06f
    var fieldRight = 0.94f

    // Только верхняя половина поля (юниты соперника)
    var enemyHalfOnly = true
    var enemyHalfMaxY = 0.485f

    private val workWidth = 360
    var templateHeightFrac = 0.10f
    var matchThreshold = 0.66f
    var colorTolerance = 95f

    private val blacklist = setOf(
        "bar", "bar-level", "tower-bar", "king-tower-bar",
        "dagger-duchess-tower-bar", "skeleton-king-bar", "clock",
        "emote", "text", "elixir", "selected", "evolution-symbol",
        "ice-spirit-evolution-symbol", "dirt", "blood", "butterfly",
        "cup", "flower", "grave", "crown-icon", "ribbon", "ruin",
        "skull", "scoreboard", "snow", "circle", "dagger-duchess-tower-icon",
        "king-tower-level", "king-tower-ruin"
    )

    private val priority = setOf(
        "giant", "golem", "pekka", "mini-pekka", "balloon", "lava-hound",
        "electro-giant", "royal-giant", "giant-skeleton", "goblin-giant",
        "elite-barbarian", "mega-knight",
        "hog-rider", "miner", "ram-rider", "battle-ram", "bandit",
        "golden-knight", "royal-hog", "mighty-miner", "royal-ghost",
        "wizard", "musketeer", "archer", "princess", "dart-goblin",
        "hunter", "magic-archer", "electro-wizard", "ice-wizard",
        "firecracker", "little-prince",
        "skeleton", "spear-goblin", "goblin", "bat", "minion",
        "minion-horde", "goblin-gang", "skeleton-army", "wall-breaker",
        "fire-spirit", "ice-spirit", "ice-golem", "knight", "valkyrie",
        "barbarian", "witch", "night-witch", "dark-prince",
        "cannon", "tesla", "tombstone", "goblin-cage", "inferno-tower",
        "x-bow", "mortar", "bomb-tower", "furnace", "goblin-hut",
        "barbarian-hut", "elixir-collector",
        "graveyard", "prince", "royal-recruit", "bowler", "executioner"
    )

    init {
        OpenCVLoader.initLocal()
        val dir = AssetsExtractor.extractIfNeeded(context)
        loadTemplates(dir)
    }

    private fun loadTemplates(root: File) {
        if (!root.exists()) return
        val classDirs = root.listFiles()?.filter { it.isDirectory } ?: return
        for (dir in classDirs) {
            val cls = dir.name.lowercase()
            if (cls in blacklist || cls !in priority) continue
            val pngs = dir.listFiles { f -> f.isFile && f.name.endsWith(".png", true) }
                ?: continue
            if (pngs.isEmpty()) continue
            val file = pngs.minByOrNull { it.length() } ?: continue
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: continue
            val (gray, blocks) = bitmapToGrayAndBlocks(bmp)
            bmp.recycle()
            templates.add(Sprite(cls, gray, blocks))
        }
    }

    private fun bitmapToGrayAndBlocks(bitmap: Bitmap): Pair<Mat, FloatArray> {
        val rgba = Mat()
        Utils.bitmapToMat(bitmap, rgba)

        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)

        val alpha = Mat()
        Core.extractChannel(rgba, alpha, 3)
        val transparent = Mat()
        Core.inRange(alpha, Scalar(0.0), Scalar(10.0), transparent)
        gray.setTo(Scalar(128.0), transparent)

        // 4x4 сетка средних RGB по непрозрачным пикселям
        val w = rgba.cols()
        val h = rgba.rows()
        val blocks = FloatArray(48)
        val buf = ByteArray(w * h * 4)
        rgba.get(0, 0, buf)
        val grid = 4
        for (gy in 0 until grid) {
            for (gx in 0 until grid) {
                val x0 = gx * w / grid
                val x1 = (gx + 1) * w / grid
                val y0 = gy * h / grid
                val y1 = (gy + 1) * h / grid
                var sr = 0.0; var sg = 0.0; var sb = 0.0; var n = 0
                for (y in y0 until y1) {
                    for (x in x0 until x1) {
                        val idx = (y * w + x) * 4
                        val a = buf[idx + 3].toInt() and 0xFF
                        if (a < 128) continue
                        sr += buf[idx].toInt() and 0xFF
                        sg += buf[idx + 1].toInt() and 0xFF
                        sb += buf[idx + 2].toInt() and 0xFF
                        n++
                    }
                }
                val bi = (gy * grid + gx) * 3
                if (n > 0) {
                    blocks[bi] = (sr / n).toFloat()
                    blocks[bi + 1] = (sg / n).toFloat()
                    blocks[bi + 2] = (sb / n).toFloat()
                }
            }
        }

        rgba.release()
        alpha.release()
        transparent.release()
        return gray to blocks
    }

    private fun regionBlocks(rgba: Mat, x: Int, y: Int, w: Int, h: Int): FloatArray {
        val blocks = FloatArray(48)
        val grid = 4
        val cols = rgba.cols()
        val rows = rgba.rows()
        val buf = ByteArray(cols * rows * 4)
        rgba.get(0, 0, buf)
        for (gy in 0 until grid) {
            for (gx in 0 until grid) {
                val x0 = x + gx * w / grid
                val x1 = x + (gx + 1) * w / grid
                val y0 = y + gy * h / grid
                val y1 = y + (gy + 1) * h / grid
                var sr = 0.0; var sg = 0.0; var sb = 0.0; var n = 0
                for (yy in y0 until y1) {
                    if (yy < 0 || yy >= rows) continue
                    for (xx in x0 until x1) {
                        if (xx < 0 || xx >= cols) continue
                        val idx = (yy * cols + xx) * 4
                        sr += buf[idx].toInt() and 0xFF
                        sg += buf[idx + 1].toInt() and 0xFF
                        sb += buf[idx + 2].toInt() and 0xFF
                        n++
                    }
                }
                val bi = (gy * grid + gx) * 3
                if (n > 0) {
                    blocks[bi] = (sr / n).toFloat()
                    blocks[bi + 1] = (sg / n).toFloat()
                    blocks[bi + 2] = (sb / n).toFloat()
                }
            }
        }
        return blocks
    }

    private fun colorDistance(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        var cnt = 0
        var i = 0
        while (i < a.size) {
            // игнорируем пустые блоки шаблона (прозрачные)
            if (a[i] != 0f || a[i + 1] != 0f || a[i + 2] != 0f) {
                sum += abs(a[i] - b[i]) + abs(a[i + 1] - b[i + 1]) + abs(a[i + 2] - b[i + 2])
                cnt++
            }
            i += 3
        }
        if (cnt == 0) return 0f
        return sum / (cnt * 3f)
    }

    fun detect(bitmap: Bitmap): List<DetectedThreat> {
        if (templates.isEmpty()) return emptyList()

        val scale = workWidth.toFloat() / bitmap.width
        val workH = max(1, (bitmap.height * scale).toInt())
        val small = Bitmap.createScaledBitmap(bitmap, workWidth, workH, true)
        val rgba = Mat()
        Utils.bitmapToMat(small, rgba)
        small.recycle()
        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)

        val fw = gray.cols()
        val fh = gray.rows()
        val rx = (fieldLeft * fw).toInt()
        val ry = (fieldTop * fh).toInt()
        val rw = ((fieldRight - fieldLeft) * fw).toInt().coerceAtLeast(1)
        val rh = ((fieldBottom - fieldTop) * fh).toInt().coerceAtLeast(1)
        val roi = gray.submat(ry, ry + rh, rx, rx + rw)

        val targetH = (rh * templateHeightFrac).toInt().coerceAtLeast(12)
        val dets = mutableListOf<DetectedThreat>()

        for (sprite in templates) {
            val tpl = sprite.gray
            val scaleT = targetH.toFloat() / tpl.rows()
            val tw = max(8, (tpl.cols() * scaleT).toInt())
            val th = targetH
            if (tw >= rw || th >= rh) continue

            val tplR = Mat()
            Imgproc.resize(tpl, tplR, org.opencv.core.Size(tw.toDouble(), th.toDouble()))
            val res = Mat()
            Imgproc.matchTemplate(roi, tplR, res, Imgproc.TM_CCOEFF_NORMED)
            tplR.release()

            val peaks = findPeaks(res, matchThreshold)
            res.release()

            for (p in peaks) {
                val absX = rx + p.x
                val absY = ry + p.y

                // Цветовая проверка
                val rb = regionBlocks(rgba, absX, absY, tw, th)
                val cd = colorDistance(sprite.blocks, rb)
                if (cd > colorTolerance) continue

                val cy = (absY + th / 2f) / fh
                if (enemyHalfOnly && cy > enemyHalfMaxY) continue

                val rect = RectF(
                    absX.toFloat() / fw,
                    absY.toFloat() / fh,
                    (absX + tw).toFloat() / fw,
                    (absY + th).toFloat() / fh
                )
                dets.add(DetectedThreat(sprite.name, rect, threatColor(sprite.name), p.score))
            }
        }

        roi.release()
        gray.release()
        rgba.release()
        return nms(dets, 0.4f)
    }

    private data class Peak(val x: Int, val y: Int, val score: Float)

    private fun findPeaks(res: Mat, threshold: Float): List<Peak> {
        val out = mutableListOf<Peak>()
        val cols = res.cols()
        val rows = res.rows()
        if (cols < 3 || rows < 3) return out
        val data = FloatArray(cols * rows)
        res.get(0, 0, data)

        for (y in 1 until rows - 1) {
            for (x in 1 until cols - 1) {
                val v = data[y * cols + x]
                if (v < threshold) continue
                var isMax = true
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        if (data[(y + dy) * cols + (x + dx)] > v) {
                            isMax = false
                            break
                        }
                    }
                    if (!isMax) break
                }
                if (isMax) out.add(Peak(x, y, v))
            }
        }
        return out.sortedByDescending { it.score }.take(3)
    }

    private fun nms(dets: List<DetectedThreat>, iouT: Float): List<DetectedThreat> {
        val sorted = dets.sortedByDescending { it.score }.toMutableList()
        val result = mutableListOf<DetectedThreat>()
        while (sorted.isNotEmpty()) {
            val best = sorted.removeAt(0)
            result.add(best)
            sorted.removeAll { iou(best.rect, it.rect) > iouT }
        }
        return result
    }
}

fun iou(a: RectF, b: RectF): Float {
    val ix1 = max(a.left, b.left)
    val iy1 = max(a.top, b.top)
    val ix2 = min(a.right, b.right)
    val iy2 = min(a.bottom, b.bottom)
    val iw = max(0f, ix2 - ix1)
    val ih = max(0f, iy2 - iy1)
    val inter = iw * ih
    val ua = a.width() * a.height() + b.width() * b.height() - inter
    return if (ua <= 0f) 0f else inter / ua
}

class Tracker {
    private class Track(
        val id: Int,
        val label: String,
        var rect: RectF,
        var hits: Int,
        var missed: Int
    )

    private val tracks = mutableListOf<Track>()
    private var nextId = 1

    fun update(dets: List<DetectedThreat>): List<DetectedThreat> {
        val matched = BooleanArray(tracks.size)
        val unmatched = mutableListOf<DetectedThreat>()

        for (d in dets) {
            var bestIdx = -1
            var bestIou = 0.3f
            for (i in tracks.indices) {
                if (matched[i] || tracks[i].label != d.label) continue
                val v = iou(tracks[i].rect, d.rect)
                if (v > bestIou) { bestIou = v; bestIdx = i }
            }
            if (bestIdx >= 0) {
                matched[bestIdx] = true
                tracks[bestIdx].rect = d.rect
                tracks[bestIdx].hits++
                tracks[bestIdx].missed = 0
            } else unmatched.add(d)
        }

        for (i in tracks.indices) if (!matched[i]) tracks[i].missed++
        for (d in unmatched) tracks.add(Track(nextId++, d.label, d.rect, 1, 0))
        tracks.removeAll { it.missed > 8 }

        return tracks.filter { it.hits >= 2 }.map {
            DetectedThreat(it.label, it.rect, threatColor(it.label), 1f)
        }
    }
}
