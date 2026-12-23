package com.lo.cranalyzer

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import java.util.Random

object EngineRev {

    fun play(durationMs: Int = 1000) {
        val sampleRate = 44100
        val numSamples = sampleRate * durationMs / 1000
        val buffer = ShortArray(numSamples)
        var phase = 0.0
        val rnd = Random()

        for (i in 0 until numSamples) {
            val progress = i.toDouble() / numSamples
            // обороты: разгон к 60%, потом сброс
            val rpm = if (progress < 0.6) progress / 0.6 else 1.0 - (progress - 0.6) / 0.4
            val freq = 45.0 + 150.0 * rpm * rpm
            phase += 2 * Math.PI * freq / sampleRate
            val saw = 2.0 * ((phase / (2 * Math.PI)) - Math.floor((phase / (2 * Math.PI)) + 0.5))
            val noise = (rnd.nextDouble() * 2 - 1) * 0.18 * rpm
            val amp = 0.6 * (0.25 + 0.75 * rpm)
            val sample = ((saw * 0.7 + noise) * amp).coerceIn(-1.0, 1.0)
            buffer[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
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
        }, durationMs.toLong() + 100)
    }
}
