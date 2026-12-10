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
    fun start() = play(listOf(tone(660.0, 140), silence(30), tone(880.0, 220)), AudioAttributes.USAGE_MEDIA)

    /** Конец приготовления: три тона вверх и длинный. */
    fun done() = play(
        listOf(tone(784.0, 160), silence(40), tone(988.0, 160), silence(40), tone(1319.0, 160), silence(40), tone(1568.0, 450)),
        AudioAttributes.USAGE_MEDIA,
    )

    /** Авария: сирена три раза по каналу будильника, слышна даже при тихом звонке. */
    fun alarm() {
        val parts = mutableListOf<ShortArray>()
        repeat(4) {
            parts += tone(1000.0, 180, 1.0); parts += tone(700.0, 180, 1.0)
            parts += tone(1000.0, 180, 1.0); parts += tone(700.0, 180, 1.0)
            parts += silence(220)
        }
        play(parts, AudioAttributes.USAGE_ALARM)
    }
}
