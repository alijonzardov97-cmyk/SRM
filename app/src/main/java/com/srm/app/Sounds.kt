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

    /** Мягкая нота с вибрато: плавное нарастание и затухание. */
    private fun pad(freq: Double, ms: Int): FloatArray {
        val n = sampleRate * ms / 1000
        val attack = (sampleRate * 0.1).toInt().coerceAtMost(n / 2)
        return FloatArray(n) { i ->
            val env = minOf(i / attack.toDouble(), 1.0) * kotlin.math.exp(-2.2 * i / n)
            val ph = 2 * PI * freq * i / sampleRate + 1.5 * sin(2 * PI * 5 * i / sampleRate)
            ((sin(ph) + 0.12 * sin(2 * ph)) * env * 0.35).toFloat()
        }
    }

    /** Начало приготовления: два низких тона с плавным нарастанием, вибрато и эхом. */
    fun start() {
        val a = pad(196.0, 400)
        val b = pad(293.7, 900)
        val offB = sampleRate * 300 / 1000
        val delay = sampleRate * 260 / 1000
        val mixed = FloatArray(offB + b.size + delay * 2)
        for (rep in 0..2) {
            val g = Math.pow(0.3, rep.toDouble()).toFloat()
            val o = delay * rep
            for (k in a.indices) mixed[o + k] += a[k] * g
            for (k in b.indices) mixed[o + offB + k] += b[k] * g
        }
        val peak = mixed.maxOf { kotlin.math.abs(it) }.coerceAtLeast(0.001f)
        val pcm = ShortArray(mixed.size) { (mixed[it] / peak * 0.8f * Short.MAX_VALUE).toInt().toShort() }
        play(listOf(pcm), AudioAttributes.USAGE_MEDIA)
    }

    /** Конец приготовления: три тона вверх и длинный. */
    fun done() = play(
        listOf(bell(523.0, 350), silence(20), bell(659.0, 350), silence(20), bell(784.0, 350), silence(20), bell(1047.0, 900)),
        AudioAttributes.USAGE_MEDIA,
    )

    /** Предупреждение: два коротких сигнала. */
    fun warn() = play(
        listOf(bell(880.0, 150), silence(90), bell(880.0, 150)),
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
