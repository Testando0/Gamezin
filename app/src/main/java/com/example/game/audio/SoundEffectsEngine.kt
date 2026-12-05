package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Lightweight procedural audio synthesizer using Android AudioTrack.
 * Produces real-time car horns, impact thuds, cash chimes, and eating sounds
 * without bundling external audio asset files.
 */
class SoundEffectsEngine {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val sampleRate = 22050
  @Volatile
  private var lastHornTimeMs = 0L

  fun playCarHorn() {
    val now = System.currentTimeMillis()
    if (now - lastHornTimeMs < 350L) return
    lastHornTimeMs = now

    // Classic dual-tone urban car horn (400 Hz + 505 Hz)
    playToneBuffer(durationSec = 0.32f) { t, env ->
      val s1 = sin(2.0 * PI * 400.0 * t)
      val s2 = sin(2.0 * PI * 505.0 * t)
      val harmonic = 0.25 * sin(2.0 * PI * 800.0 * t)
      ((s1 + s2 + harmonic) * 0.28 * env).toFloat()
    }
  }

  fun playImpactHit() {
    playToneBuffer(durationSec = 0.26f) { t, _ ->
      val env = exp(-t * 18.0)
      val freq = 135.0 * exp(-t * 7.5) + 42.0
      val thud = sin(2.0 * PI * freq * t)
      val alert = if (t > 0.05) 0.35 * sin(2.0 * PI * 680.0 * t) * exp(-(t - 0.05) * 14.0) else 0.0
      ((thud * 0.65 * env) + alert).toFloat()
    }
  }

  fun playCashPurchase() {
    playToneBuffer(durationSec = 0.24f) { t, _ ->
      val freq = if (t < 0.09) 987.77 else 1318.51 // B5 -> E6 crisp register chime
      val env = exp(-((if (t < 0.09) t else t - 0.09) * 18.0))
      (sin(2.0 * PI * freq * t) * 0.35 * env).toFloat()
    }
  }

  fun playEatDrink() {
    playToneBuffer(durationSec = 0.22f) { t, _ ->
      val env = exp(-t * 14.0)
      val freq = 420.0 + 220.0 * sin(t * 28.0)
      (sin(2.0 * PI * freq * t) * 0.26 * env).toFloat()
    }
  }

  fun playJump() {
    playToneBuffer(durationSec = 0.14f) { t, _ ->
      val env = exp(-t * 20.0)
      val freq = 160.0 + t * 900.0
      (sin(2.0 * PI * freq * t) * 0.24 * env).toFloat()
    }
  }

  private fun playToneBuffer(durationSec: Float, generator: (Double, Double) -> Float) {
    scope.launch {
      try {
        val numSamples = (sampleRate * durationSec).toInt().coerceAtLeast(256)
        val pcm = ShortArray(numSamples)
        for (i in 0 until numSamples) {
          val t = i.toDouble() / sampleRate
          val fadeIn = (i / (sampleRate * 0.012)).coerceAtMost(1.0)
          val fadeOut = ((numSamples - i) / (sampleRate * 0.035)).coerceAtMost(1.0)
          val sample = generator(t, fadeIn * fadeOut).coerceIn(-1f, 1f)
          pcm[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }

        val track = AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_GAME)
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
          .setTransferMode(AudioTrack.MODE_STATIC)
          .setBufferSizeInBytes(pcm.size * 2)
          .build()

        track.write(pcm, 0, pcm.size)
        track.play()
        Thread.sleep((durationSec * 1000f).toLong() + 60L)
        track.stop()
        track.release()
      } catch (_: Throwable) {
        // Ignore audio errors on headless/muted environments
      }
    }
  }
}
