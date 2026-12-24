package com.lo.cranalyzer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

    private var interpreter: Interpreter? = null
    private var labels: List<String> = emptyList()

    private var inputW = 320
    private var inputH = 320
    private var channelsLast = true

    private var anchors = 0
    private var channelFirst = false
    private var numClasses = 0
    private var outFloats = FloatArray(0)
    private var isFloatInput = true

    var modelReady: Boolean = false
        private set

    var lastError: String = ""
        private set

    var confThreshold = 0.35f

    init {
        loadModel(context)
    }

    private fun loadModel(context: Context) {
        try {
            val (modelFile, labelsFile) = AssetsExtractor.ensureFiles(context)
            if (!modelFile.exists() || !labelsFile.exists()) {
                modelReady = false
                lastError = "файлы не скачаны: ${AssetsExtractor.lastStatus}"
                return
            }

            val modelBytes = modelFile.readBytes()
            val modelBuffer = ByteBuffer.allocateDirect(modelBytes.size)
                .order(ByteOrder.nativeOrder())
                .put(modelBytes)
            modelBuffer.rewind()

            interpreter = Interpreter(modelBuffer, Interpreter.Options().setNumThreads(2))

            labels = labelsFile.readLines(Charsets.UTF_8)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            numClasses = labels.size

            val inTensor = interpreter!!.getInputTensor(0)
            val inShape = inTensor.shape()
            if (inShape.size < 4) {
                modelReady = false
                lastError = "inShape=${inShape.contentToString()}"
                return
            }

            channelsLast = inShape.last() == 3
            if (channelsLast) {
                inputH = inShape[1]
                inputW = inShape[2]
            } else {
                inputH = inShape[2]
                inputW = inShape[3]
            }
            isFloatInput = inTensor.dataType() == org.tensorflow.lite.DataType.FLOAT32

            val outShape = interpreter!!.getOutputTensor(0).shape()
            if (outShape.size < 3) {
                modelReady = false
                lastError = "outShape=${outShape.contentToString()}"
                return
            }

            val n = 4 + numClasses
            val d1 = outShape[1]
            val d2 = outShape[2]
            channelFirst = d1 == n && d2 != n
            anchors = when {
                channelFirst -> d2
                d2 == n -> d1
                else -> 0
            }
            outFloats = FloatArray(outShape.fold(1) { a, b -> a * b })

            if (labels.isEmpty() || anchors == 0) {
                modelReady = false
                lastError = "shape=${outShape.contentToString()} labels=$numClasses n=$n"
                return
            }

            modelReady = true
            lastError = "ok"
        } catch (t: Throwable) {
            modelReady = false
            lastError = "tflite:${t.javaClass.simpleName}:${t.message?.take(60)}"
        }
    }

    fun detect(bitmap: Bitmap): List<DetectedThreat> {
        val interp = interpreter ?: return emptyList()
        if (!modelReady) return emptyList()

        val w = bitmap.width
        val h = bitmap.height
        val scale = min(inputW.toFloat() / w, inputH.toFloat() / h)
        val newW = (w * scale).toInt().coerceAtLeast(1)
        val newH = (h * scale).toInt().coerceAtLeast(1)
        val padX = (inputW - newW) / 2
        val padY = (inputH - newH) / 2

        val resized = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        val canvasBmp = Bitmap.createBitmap(inputW, inputH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBmp)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(resized, padX.toFloat(), padY.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        resized.recycle()

        val pixels = IntArray(inputW * inputH)
        canvasBmp.getPixels(pixels, 0, inputW, 0, 0, inputW, inputH)
        canvasBmp.recycle()

        val elements = inputW * inputH * 3
        val inputBuffer: ByteBuffer = if (isFloatInput) {
            val bb = ByteBuffer.allocateDirect(elements * 4).order(ByteOrder.nativeOrder())
            if (channelsLast) {
                for (p in pixels) {
                    bb.putFloat(Color.red(p) / 255f)
                    bb.putFloat(Color.green(p) / 255f)
                    bb.putFloat(Color.blue(p) / 255f)
                }
            } else {
                for (p in pixels) bb.putFloat(Color.red(p) / 255f)
                for (p in pixels) bb.putFloat(Color.green(p) / 255f)
                for (p in pixels) bb.putFloat(Color.blue(p) / 255f)
            }
            bb.rewind()
            bb
        } else {
            val bb = ByteBuffer.allocateDirect(elements).order(ByteOrder.nativeOrder())
            if (channelsLast) {
                for (p in pixels) {
                    bb.put(Color.red(p).toByte())
                    bb.put(Color.green(p).toByte())
                    bb.put(Color.blue(p).toByte())
                }
            } else {
                for (p in pixels) bb.put(Color.red(p).toByte())
                for (p in pixels) bb.put(Color.green(p).toByte())
                for (p in pixels) bb.put(Color.blue(p).toByte())
            }
            bb.rewind()
            bb
        }

        val outBuffer = ByteBuffer.allocateDirect(outFloats.size * 4).order(ByteOrder.nativeOrder())
        try {
            interp.run(inputBuffer, outBuffer)
        } catch (t: Throwable) {
            throw IllegalStateException(
                "run:${t.message?.take(50)} in=${inputW}x${inputH} cf=$channelsLast dt=${interpreter!!.getInputTensor(0).dataType()}",
                t
            )
        }
        outBuffer.rewind()
        outBuffer.asFloatBuffer().get(outFloats)

        val dets = mutableListOf<DetectedThreat>()
        val n = numClasses

        for (i in 0 until anchors) {
            var cx: Float
            var cy: Float
            var bw: Float
            var bh: Float
            var bestScore = 0f
            var bestClass = -1

            if (channelFirst) {
                cx = outFloats[i]
                cy = outFloats[anchors + i]
                bw = outFloats[2 * anchors + i]
                bh = outFloats[3 * anchors + i]
                for (c in 0 until n) {
                    val s = outFloats[(4 + c) * anchors + i]
                    if (s > bestScore) {
                        bestScore = s
                        bestClass = c
                    }
                }
            } else {
                val base = i * (4 + n)
                cx = outFloats[base]
                cy = outFloats[base + 1]
                bw = outFloats[base + 2]
                bh = outFloats[base + 3]
                for (c in 0 until n) {
                    val s = outFloats[base + 4 + c]
                    if (s > bestScore) {
                        bestScore = s
                        bestClass = c
                    }
                }
            }

            if (bestScore < confThreshold || bestClass < 0) continue

            val x1 = (cx - bw / 2f - padX) / scale / w
            val y1 = (cy - bh / 2f - padY) / scale / h
            val x2 = (cx + bw / 2f - padX) / scale / w
            val y2 = (cy + bh / 2f - padY) / scale / h
            val rect = RectF(
                x1.coerceIn(0f, 1f),
                y1.coerceIn(0f, 1f),
                x2.coerceIn(0f, 1f),
                y2.coerceIn(0f, 1f)
            )
            val label = labels[bestClass]
            dets.add(DetectedThreat(label, rect, threatColor(label), bestScore))
        }

        return nms(dets, 0.45f)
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
                if (v > bestIou) {
                    bestIou = v
                    bestIdx = i
                }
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
