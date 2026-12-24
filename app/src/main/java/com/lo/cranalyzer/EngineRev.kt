package com.lo.cranalyzer

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

object EngineRev {

    fun play(durationMs: Int = 1000) {
        val sampleRate = 44100
        val numSamples = sampleRate * durationMs / 1000
        val buffer = ShortArray(numSamples)

        // Фаза коленвала (обороты)
        var crankPhase = 0.0
        // Состояние низкочастотного резонансного фильтра выхлопа
        var lp1 = 0.0
        var lp2 = 0.0
        var lp3 = 0.0
        // Фаза резонанса кузова
        var bodyPhase = 0.0

        for (i in 0 until numSamples) {
            val t = i.toDouble() / numSamples // 0..1

            // Кривая оборотов: старт 900 об/мин -> пик 5800 на 55% -> сброс к 1400
            val rpmNorm: Double = when {
                t < 0.08 -> {
                    // резкий начальный тычок газа
                    val u = t / 0.08
                    0.15 + 0.12 * u
                }
                t < 0.55 -> {
                    // раскрутка
                    val u = (t - 0.08) / 0.47
                    val ease = 1.0 - (1.0 - u).pow(2.2)
                    0.27 + 0.73 * ease
                }
                else -> {
                    // сброс газа и затухание
                    val u = (t - 0.55) / 0.45
                    val ease = u.pow(1.6)
                    1.0 - 0.78 * ease
                }
            }

            val rpm = 800.0 + 5200.0 * rpmNorm
            val revsPerSec = rpm / 60.0
            val firingFreq = revsPerSec * 4.0 // V8: 4 вспышки за оборот

            crankPhase += 2.0 * PI * firingFreq / sampleRate
            if (crankPhase > 2.0 * PI) crankPhase -= 2.0 * PI

            // Неравномерность вспышек кросс-плейн V8 (burble)
            val cylIndex = (crankPhase / (PI * 0.5)).toInt() % 4
            val uneven = when (cylIndex) {
                0 -> 1.0
                1 -> 0.78
                2 -> 0.92
                3 -> 0.72
                else -> 0.85
            }

            // Импульс выхлопа: короткий крутой фронт + длинный хвост
            val p = (crankPhase % (2.0 * PI)) / (2.0 * PI) // 0..1 за цикл вспышки
            val pulse: Double = if (p < 0.18) {
                sin(p / 0.18 * PI).pow(1.5) * 1.25
            } else {
                0.0
            } * uneven

            // Вторая гармоника выхлопа (рокот)
            val sub = sin(crankPhase * 0.5) * 0.45 + sin(crankPhase) * 0.35

            // Впускной шум / рык
            val intakeNoise = (Math.random() * 2.0 - 1.0) * 0.22 * (0.35 + 0.65 * rpmNorm)

            // Сырой сигнал до фильтра
            val raw = pulse * 1.1 + sub * 0.55 + intakeNoise

            // Каскадный резонансный фильтр (имитация трубы глушителя)
            val cutoff = 0.085 + 0.16 * rpmNorm
            lp1 += cutoff * (raw - lp1)
            lp2 += cutoff * (lp1 - lp2)
            lp3 += cutoff * 0.65 * (lp2 - lp3)

            // Перегрузка (overdrive) для злого тембра
            val drive = 2.2 + 1.8 * rpmNorm
            val shaped = kotlin.math.tanh(lp3 * drive)

            // Резонанс кузова на низких
            bodyPhase += 2.0 * PI * (42.0 + 55.0 * rpmNorm) / sampleRate
            val body = sin(bodyPhase) * 0.22 * rpmNorm

            // Огибающая громкости: мягкий вход и выход в конце
            val env = when {
                t < 0.03 -> t / 0.03
                t > 0.88 -> ((1.0 - t) / 0.12).coerceIn(0.0, 1.0)
                else -> 1.0
            }

            val sample = (shaped * 0.78 + body) * env
            val clipped = sample.coerceIn(-1.0, 1.0)
            buffer[i] = (clipped * Short.MAX_VALUE * 0.92).toInt().toShort()
        }

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(buffer.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(buffer, 0, buffer.size)
        track.play()

        Handler(Looper.getMainLooper()).postDelayed({
            try {
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }, durationMs.toLong() + 150)
    }
}
