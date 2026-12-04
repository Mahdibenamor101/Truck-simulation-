package com.truckgame.sim

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Procedurally generated diesel engine loop + air horn (no audio files needed). */
class EngineSound {
    private val rate = 22050
    private var engine: AudioTrack? = null
    private var horn: AudioTrack? = null
    private var engineOn = false
    private var hornOn = false
    private var lastRate = 0
    private var lastVol = -1f

    init {
        try {
            engine = makeLoop(engineSamples())
            horn = makeLoop(hornSamples())
        } catch (e: Exception) {
            engine = null
            horn = null
        }
    }

    private fun makeLoop(data: ShortArray): AudioTrack {
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(data.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        t.write(data, 0, data.size)
        t.setLoopPoints(0, data.size, -1)
        return t
    }

    /** One second loop with a 30 Hz fundamental (an integer number of cycles, so it loops cleanly). */
    private fun engineSamples(): ShortArray {
        val n = rate
        val out = ShortArray(n)
        val rnd = Random(3)
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            var s = 0f
            for (k in 1..8) {
                val amp = (1f / k) * if (k % 3 == 0) 1.8f else 1f
                s += sin(TWO_PI_F * 30f * k * t) * amp
            }
            lp += (rnd.nextFloat() * 2f - 1f - lp) * 0.2f
            val pulse = sin(TWO_PI_F * 90f * t)
            val env = 0.6f + 0.4f * if (pulse > 0f) pulse else 0f
            val v = clampF((s * 0.35f + lp * 0.25f) * env, -1f, 1f)
            out[i] = (v * 11000f).toInt().toShort()
        }
        return out
    }

    private fun hornSamples(): ShortArray {
        val n = rate
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / rate
            var s = 0f
            for (f in floatArrayOf(311f, 370f)) {
                s += sin(TWO_PI_F * f * t) + sin(TWO_PI_F * f * 3f * t) / 3f + sin(TWO_PI_F * f * 5f * t) / 5f
            }
            out[i] = (clampF(s * 0.3f, -1f, 1f) * 9000f).toInt().toShort()
        }
        return out
    }

    fun update(rpm: Float, throttle: Float, hornPressed: Boolean, active: Boolean) {
        val e = engine ?: return
        try {
            if (!active || rpm < 200f) {
                if (engineOn) { e.pause(); engineOn = false }
            } else {
                if (!engineOn) { e.play(); engineOn = true }
                val r = (rate * rpm / 650f).toInt().coerceIn(rate / 2, 88000)
                if (abs(r - lastRate) > 150) {
                    e.setPlaybackRate(r)
                    lastRate = r
                }
                val vol = 0.25f + 0.5f * throttle
                if (abs(vol - lastVol) > 0.02f) {
                    e.setVolume(vol)
                    lastVol = vol
                }
            }
            val hn = horn ?: return
            val wantHorn = active && hornPressed
            if (wantHorn && !hornOn) { hn.play(); hornOn = true }
            if (!wantHorn && hornOn) { hn.pause(); hornOn = false }
        } catch (_: IllegalStateException) {
        }
    }

    fun stop() = update(0f, 0f, false, false)

    fun release() {
        engine?.release()
        horn?.release()
        engine = null
        horn = null
    }
}
