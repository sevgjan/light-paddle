package io.github.sevgjan.paddle

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Small offline synth: every sound is rendered once into a FloatArray and handed to [Mixer]. */
object Synth {
    fun hz(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    /** A sum of decaying sine partials: [partials] are (frequency ratio, level, decay seconds). */
    fun partials(rate: Int, freq: Double, seconds: Double, partials: List<Triple<Double, Double, Double>>, attack: Double = 0.002): FloatArray {
        val n = (rate * seconds).toInt()
        val out = FloatArray(n)
        for ((ratio, level, decay) in partials) {
            val w = 2 * PI * freq * ratio / rate
            for (i in 0 until n) {
                val t = i.toDouble() / rate
                val env = (if (t < attack) t / attack else 1.0) * exp(-t / decay)
                out[i] += (level * env * sin(w * i)).toFloat()
            }
        }
        return out
    }

    /** A music-box tine: bright attack, long sine tail. */
    fun tine(rate: Int, freq: Double): FloatArray =
        partials(rate, freq, 1.6, listOf(Triple(1.0, 0.55, 0.55), Triple(2.0, 0.16, 0.18), Triple(4.2, 0.08, 0.05), Triple(6.8, 0.03, 0.02)))

    /** A small bell or gong. */
    fun bell(rate: Int, freq: Double, seconds: Double = 2.4, level: Double = 0.5): FloatArray =
        partials(rate, freq, seconds, listOf(Triple(1.0, level, seconds / 3), Triple(2.76, level * .35, seconds / 6), Triple(5.4, level * .15, seconds / 14), Triple(1.003, level * .4, seconds / 3)))

    /** A short percussive click: filtered noise burst. */
    fun click(rate: Int, seconds: Double = 0.02, brightness: Double = 0.6, level: Double = 0.4, seed: Int = 1): FloatArray {
        val n = (rate * seconds).toInt()
        val out = FloatArray(n)
        val r = Random(seed)
        var lp = 0.0
        for (i in 0 until n) {
            val x = r.nextDouble() * 2 - 1
            lp += brightness * (x - lp)
            out[i] = (level * lp * exp(-i.toDouble() / n * 5)).toFloat()
        }
        return out
    }

    /** Square, triangle or sine tone with a short attack and release. */
    fun tone(rate: Int, freq: Double, seconds: Double, shape: Shape = Shape.Square, level: Double = 0.3, release: Double = 0.03): FloatArray {
        val n = (rate * seconds).toInt()
        val out = FloatArray(n)
        val period = rate / freq
        for (i in 0 until n) {
            val ph = (i % period) / period
            val v = when (shape) {
                Shape.Square -> if (ph < 0.5) 1.0 else -1.0
                Shape.Triangle -> 4 * kotlin.math.abs(ph - 0.5) - 1
                Shape.Sine -> sin(2 * PI * ph)
            }
            val t = i.toDouble() / rate
            val tail = (seconds - t)
            val env = minOf(1.0, t / 0.004, if (tail < release) tail / release else 1.0)
            out[i] = (level * v * env).toFloat()
        }
        return out
    }

    enum class Shape { Square, Triangle, Sine }

    /** 16-bit mono WAV of [pcm] at [rate]. */
    fun wav(pcm: FloatArray, rate: Int): ByteArray {
        val data = pcm.size * 2
        val b = java.nio.ByteBuffer.allocate(44 + data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(data)
        for (x in pcm) b.putShort((Mixer.softClip(x) * Short.MAX_VALUE).toInt().toShort())
        return b.array()
    }
}
