package com.srm.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** Звуки без файлов: тоны синтезируются на лету. Тревога идёт по каналу будильника. */
class Sounds(private val scope: CoroutineScope) {
    private val sampleRate = 22050

    private fun tone(freq: Double, ms: Int, volume: Double = 0.8): ShortArray {
        val n = sampleRate * ms / 1000
        val fade = (sampleRate * 0.01).toInt().coerceAtMost(n / 2)
        return ShortArray(n) { i ->
            val env = when {
                i < fade -> i / fade.toDouble()
                i > n - fade -> (n - i) / fade.toDouble()
                else -> 1.0
            }
            (sin(2 * PI * freq * i / sampleRate) * env * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    /** Мягкий «колокольчик»: плавное нарастание, затухание, без резких обертонов. */
    private fun bell(freq: Double, ms: Int, volume: Double = 0.3): ShortArray {
        val n = sampleRate * ms / 1000
        val attack = (sampleRate * 0.04).toInt().coerceAtMost(n / 2)
        return ShortArray(n) { i ->
            val env = minOf(i / attack.toDouble(), 1.0) * kotlin.math.exp(-3.5 * i / n)
            val x = sin(2 * PI * freq * i / sampleRate) + 0.15 * sin(2 * PI * freq * 2 * i / sampleRate)
            (x * env * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun silence(ms: Int) = ShortArray(sampleRate * ms / 1000)

    private fun play(parts: List<ShortArray>, usage: Int) {
        val samples = ShortArray(parts.sumOf { it.size }).also { out ->
            var o = 0
            parts.forEach { p -> p.copyInto(out, o); o += p.size }
        }
        scope.launch(Dispatchers.Default) {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                )
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            try {
                track.write(samples, 0, samples.size)
                track.play()
                delay(samples.size * 1000L / sampleRate + 250)
            } finally {
                track.release()
            }
        }
    }

    /** Начало приготовления: два восходящих тона. */
    fun start() = play(listOf(bell(523.0, 380), silence(20), bell(659.0, 600)), AudioAttributes.USAGE_MEDIA)

    /** Конец приготовления: три тона вверх и длинный. */
    fun done() = play(
        listOf(bell(523.0, 350), silence(20), bell(659.0, 350), silence(20), bell(784.0, 350), silence(20), bell(1047.0, 900)),
        AudioAttributes.USAGE_MEDIA,
    )

    /** Один цикл сирены (около секунды) по каналу будильника; повторяется, пока тревога не сброшена. */
    fun alarm() {
        val parts = mutableListOf<ShortArray>()
        repeat(1) {
            parts += tone(1000.0, 180, 1.0); parts += tone(700.0, 180, 1.0)
            parts += tone(1000.0, 180, 1.0); parts += tone(700.0, 180, 1.0)
            parts += silence(220)
        }
        play(parts, AudioAttributes.USAGE_ALARM)
    }
}
