package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.engine.math.Vec3
import com.example.game.model.WeaponKind
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sintetizador procedural fiel (44.1kHz, sem arquivos de audio):
 * - Tiros: estalo de ruido (crack) + corpo grave (thump) + cauda/eco,
 *   com timbre proprio por arma (pistola, SMG, escopeta, fuzil).
 * - Motor continuo em loop: harmonicos de combustao + ruido de escapamento,
 *   frequencia segue velocidade/acelerador. Pneu cantando e batida metalica.
 * - Buzina bitonal rica, caixa registradora, comer, pular, clique seco.
 */
class SoundEffectsEngine {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val sampleRate = 44100

  /**
   * Teto de vozes one-shot simultâneas (2.8): sem isso, tiro+buzina+batida
   * criavam AudioTracks sem limite. Excedente é descartado, nunca enfileirado.
   */
  private val oneShotVoices = Semaphore(MAX_ONE_SHOT_VOICES)

  // Ambiente procedural (2.8): um único loop, guarda anti-duplicação.
  private val ambienceRunning = AtomicBoolean(false)
  private val ambienceGeneration = AtomicInteger(0)
  @Volatile private var ambienceRegion = AmbienceRegion.CITY
  @Volatile private var ambienceNight = 0f
  @Volatile private var lastHornTimeMs = 0L
  @Volatile private var lastShotTimeMs = 0L

  // Estado do motor continuo
  private val engineRunning = AtomicBoolean(false)
  private val engineGeneration = AtomicInteger(0)
  @Volatile private var engineRpm = 0f // 0..1
  @Volatile private var engineLoad = 0f // 0..1 acelerador
  @Volatile private var engineNitro = false // 2.4: nitro sobe o pitch + chiado

  fun playGunshot(weapon: WeaponKind) = playGunshotMixed(weapon, SpatialAudio.CENTER)

  /** Tiro posicional (NPC/remoto): atenuação + pan pela posição real. */
  fun playGunshotAt(weapon: WeaponKind, listener: Vec3, source: Vec3, listenerYawDeg: Float) {
    val mix = SpatialAudio.mix(listener, source, listenerYawDeg, maxDistance = 70f)
    if (mix.isAudible) playGunshotMixed(weapon, mix)
  }

  private fun playGunshotMixed(weapon: WeaponKind, mix: SpatialAudio.Mix) {
    val now = System.currentTimeMillis()
    val minGap = when (weapon) {
      WeaponKind.SMG -> 55L
      WeaponKind.RIFLE -> 80L
      else -> 110L
    }
    if (now - lastShotTimeMs < minGap) return
    lastShotTimeMs = now

    val (duration, crackGain, bodyFreq, bodyGain, tailGain) = when (weapon) {
      WeaponKind.PISTOL -> ShotParams(0.42f, 0.95, 150.0, 0.75, 0.20)
      WeaponKind.SMG -> ShotParams(0.30f, 0.80, 175.0, 0.55, 0.14)
      WeaponKind.SHOTGUN -> ShotParams(0.70f, 1.0, 95.0, 1.0, 0.30)
      WeaponKind.RIFLE -> ShotParams(0.60f, 1.0, 120.0, 0.90, 0.34)
      WeaponKind.NONE -> return
    }
    val random = Random(now)
    var lpNoise = 0.0
    var hpPrev = 0.0
    playToneBuffer(durationSec = duration, mix = mix) { t, _ ->
      val white = random.nextDouble(-1.0, 1.0)
      // Crack: ruido passa-alta com decaimento rapidissimo (o "estalo" do tiro)
      val hp = white - hpPrev
      hpPrev = white
      val crack = hp * crackGain * exp(-t * 90.0)
      // Corpo: ruido passa-baixa + seno grave caindo (pressao do disparo)
      lpNoise += 0.22 * (white - lpNoise)
      val bodyEnv = exp(-t * (if (weapon == WeaponKind.SHOTGUN) 14.0 else 22.0))
      val body = (lpNoise * 1.6 + sin(2.0 * PI * bodyFreq * exp(-t * 6.0) * t) * 0.8) * bodyGain * bodyEnv
      // Cauda: eco ambiente curto
      val tail = lpNoise * tailGain * exp(-t * 7.0) * (0.6 + 0.4 * sin(2.0 * PI * 3.1 * t))
      softClip(crack + body + tail)
    }
  }

  fun playDryFire() {
    playToneBuffer(durationSec = 0.09f) { t, _ ->
      val click = if (t < 0.012) 0.7 * exp(-t * 300.0) else 0.25 * sin(2.0 * PI * 2400.0 * t) * exp(-(t - 0.012) * 90.0)
      click.toFloat()
    }
  }

  /** Motor continuo: chame a cada frame dirigindo; pare ao sair do carro. */
  fun updateEngine(speedKmh: Float, throttle: Boolean, nitroBoost: Boolean = false) {
    engineRpm = (abs(speedKmh) / 110f).coerceIn(0f, 1f)
    engineLoad = if (throttle) 1f else 0.25f
    engineNitro = nitroBoost
    if (engineRunning.compareAndSet(false, true)) {
      val generation = engineGeneration.incrementAndGet()
      scope.launch { engineLoop(generation) }
    }
  }

  fun stopEngine() {
    engineGeneration.incrementAndGet()
    engineRunning.set(false)
    engineNitro = false
  }

  private fun engineLoop(generation: Int) {
    var track: AudioTrack? = null
    try {
      val chunk = 2048
      track = AudioTrack.Builder()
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
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(chunk * 4)
        .build()
      track.play()
      val pcm = ShortArray(chunk)
      val random = Random(42)
      var phase = 0.0
      var lp = 0.0
      while (engineRunning.get() && generation == engineGeneration.get()) {
        // Marcha lenta ~55Hz de combustao, sobe com RPM e carga
        val baseFreq = 52.0 + engineRpm * 165.0 + engineLoad * 22.0 +
          if (engineNitro) 58.0 else 0.0
        for (i in 0 until chunk) {
          phase += baseFreq / sampleRate
          val p = phase % 1.0
          // Onda de combustao: dente de serra suavizada + harmonicos
          val saw = 2.0 * p - 1.0
          val harm = sin(2.0 * PI * p) * 0.55 + sin(4.0 * PI * p) * 0.30 + sin(6.0 * PI * p) * 0.16
          val exhaust = random.nextDouble(-1.0, 1.0) * (0.10 + engineLoad * 0.16) +
            if (engineNitro) random.nextDouble(-1.0, 1.0) * 0.20 else 0.0
          val raw = saw * 0.34 + harm * 0.42 + exhaust
          lp += (0.16 + engineRpm * 0.25) * (raw - lp)
          val gain = 0.16 + engineLoad * 0.20 + engineRpm * 0.12 +
            if (engineNitro) 0.06 else 0.0
          pcm[i] = (softClip(lp * gain * 2.4) * Short.MAX_VALUE).toInt().toShort()
        }
        track.write(pcm, 0, chunk)
      }
    } catch (_: Throwable) {
      // audio indisponivel: ignora
    } finally {
      try {
        track?.stop()
        track?.release()
      } catch (_: Throwable) {
      }
    }
  }

  fun playTireSkid() {
    val random = Random(System.nanoTime())
    var lp = 0.0
    playToneBuffer(durationSec = 0.45f) { t, env ->
      val white = random.nextDouble(-1.0, 1.0)
      lp += 0.45 * (white - lp)
      val squeal = sin(2.0 * PI * (880.0 + 240.0 * sin(t * 22.0)) * t) * 0.16
      softClip((lp * 0.5 + squeal) * env * (0.4 + 0.6 * exp(-t * 3.0)))
    }
  }

  fun playCrash() = playCrashMixed(SpatialAudio.CENTER)

  fun playCrashAt(listener: Vec3, source: Vec3, listenerYawDeg: Float) {
    val mix = SpatialAudio.mix(listener, source, listenerYawDeg, maxDistance = 55f)
    if (mix.isAudible) playCrashMixed(mix)
  }

  private fun playCrashMixed(mix: SpatialAudio.Mix) {
    val random = Random(System.nanoTime())
    var lp = 0.0
    playToneBuffer(durationSec = 0.55f, mix = mix) { t, _ ->
      val white = random.nextDouble(-1.0, 1.0)
      lp += 0.30 * (white - lp)
      val metal = (sin(2.0 * PI * 317.0 * t) + 0.6 * sin(2.0 * PI * 523.0 * t) + 0.4 * sin(2.0 * PI * 891.0 * t)) *
        0.22 * exp(-t * 16.0)
      val thud = sin(2.0 * PI * (90.0 * exp(-t * 5.0) + 38.0) * t) * 0.8 * exp(-t * 11.0)
      softClip(lp * 0.9 * exp(-t * 9.0) + metal + thud)
    }
  }

  fun playCarHorn() = playCarHornMixed(SpatialAudio.CENTER)

  fun playCarHornAt(listener: Vec3, source: Vec3, listenerYawDeg: Float) {
    val mix = SpatialAudio.mix(listener, source, listenerYawDeg, maxDistance = 60f)
    if (mix.isAudible) playCarHornMixed(mix)
  }

  private fun playCarHornMixed(mix: SpatialAudio.Mix) {
    val now = System.currentTimeMillis()
    if (now - lastHornTimeMs < 350L) return
    lastHornTimeMs = now
    // Buzina bitonal rica (400 + 505 Hz) com harmonicos e ataque natural
    playToneBuffer(durationSec = 0.42f, mix = mix) { t, env ->
      val attack = (t / 0.025).coerceAtMost(1.0)
      val s = sin(2.0 * PI * 400.0 * t) + sin(2.0 * PI * 505.0 * t) +
        0.35 * sin(2.0 * PI * 800.0 * t) + 0.28 * sin(2.0 * PI * 1010.0 * t) +
        0.12 * sin(2.0 * PI * 1200.0 * t)
      (s * 0.20 * env * attack).toFloat()
    }
  }

  fun playImpactHit() {
    val random = Random(System.nanoTime())
    playToneBuffer(durationSec = 0.30f) { t, _ ->
      val env = exp(-t * 16.0)
      val freq = 135.0 * exp(-t * 7.5) + 42.0
      val thud = sin(2.0 * PI * freq * t) * 0.7 * env
      val noise = random.nextDouble(-1.0, 1.0) * 0.35 * exp(-t * 28.0)
      softClip(thud + noise)
    }
  }

  fun playCashPurchase() {
    playToneBuffer(durationSec = 0.26f) { t, _ ->
      val freq = if (t < 0.09) 987.77 else 1318.51
      val env = exp(-((if (t < 0.09) t else t - 0.09) * 16.0))
      ((sin(2.0 * PI * freq * t) + 0.3 * sin(4.0 * PI * freq * t)) * 0.30 * env).toFloat()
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

  /** Ding classico de elevador (dois tons sine suaves). */
  fun playElevatorDing() {
    playToneBuffer(durationSec = 0.85f) { t, _ ->
      val first = sin(2.0 * PI * 1046.5 * t) * exp(-t * 5.5)
      val second = if (t > 0.16) sin(2.0 * PI * 1568.0 * (t - 0.16)) * exp(-(t - 0.16) * 6.5) else 0.0
      ((first + second * 0.8) * 0.26).toFloat()
    }
  }

  /** Portas do elevador deslizando (ruido filtrado + clique final). */
  fun playElevatorDoor() {
    val random = Random(System.nanoTime())
    var lp = 0.0
    playToneBuffer(durationSec = 1.05f) { t, env ->
      val white = random.nextDouble(-1.0, 1.0)
      lp += 0.08 * (white - lp)
      val slide = lp * 1.5 * sin(PI * (t / 1.05).coerceIn(0.0, 1.0))
      val click = if (t > 0.92) sin(2.0 * PI * 320.0 * (t - 0.92)) * exp(-(t - 0.92) * 40.0) * 0.35 else 0.0
      softClip((slide + click) * env)
    }
  }

  /** Respingo de agua ao entrar/sair/nadar. */
  fun playSplash() {
    val random = Random(System.nanoTime())
    var lp = 0.0
    playToneBuffer(durationSec = 0.5f) { t, _ ->
      val white = random.nextDouble(-1.0, 1.0)
      lp += 0.35 * (white - lp)
      val droplets = sin(2.0 * PI * (900.0 + 500.0 * sin(t * 30.0)) * t) * 0.05 * exp(-t * 8.0)
      softClip(lp * 1.3 * exp(-t * 6.0) + droplets)
    }
  }

  private data class ShotParams(
    val duration: Float,
    val crackGain: Double,
    val bodyFreq: Double,
    val bodyGain: Double,
    val tailGain: Double,
  )

  private fun softClip(x: Double): Float {
    // Saturacao suave: evita estouro e da "peso" ao tiro/motor
    val y = x / (1.0 + abs(x) * 0.65)
    return y.coerceIn(-1.0, 1.0).toFloat()
  }

  /**
   * Ambiente procedural por região/hora (2.8), volume baixo, sem arquivos:
   * cidade = rumor grave + vento; parque = vento + pássaros de dia;
   * água = ruído com swell; rodovia = vento de pista; interior = quase nada.
   * Chamar repetido só atualiza os parâmetros; nunca duplica o loop.
   */
  fun updateAmbience(region: AmbienceRegion, nightFactor: Float) {
    ambienceRegion = region
    ambienceNight = nightFactor.coerceIn(0f, 1f)
    if (ambienceRunning.compareAndSet(false, true)) {
      val generation = ambienceGeneration.incrementAndGet()
      scope.launch { ambienceLoop(generation) }
    }
  }

  fun stopAmbience() {
    ambienceGeneration.incrementAndGet()
    ambienceRunning.set(false)
  }

  private fun ambienceLoop(generation: Int) {
    var track: AudioTrack? = null
    try {
      val chunk = 2048
      track = AudioTrack.Builder()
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
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()
        )
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(chunk * 2 * 2)
        .build()
      track.play()
      val pcm = ShortArray(chunk * 2)
      val random = Random(1234)
      var lpLeft = 0.0
      var lpRight = 0.0
      var sampleIndex = 0L
      var birdPhase = 0.0
      var nextBirdAt = sampleRate * 2L
      while (ambienceRunning.get() && generation == ambienceGeneration.get()) {
        val region = ambienceRegion
        val night = ambienceNight
        val baseGain = when (region) {
          AmbienceRegion.CITY -> 0.050
          AmbienceRegion.PARK -> 0.042
          AmbienceRegion.WATER -> 0.058
          AmbienceRegion.HIGHWAY -> 0.055
          AmbienceRegion.INTERIOR -> 0.012
        } * (1.0 - night * 0.35)
        val filterCoeff = when (region) {
          AmbienceRegion.WATER -> 0.10
          AmbienceRegion.PARK -> 0.05
          AmbienceRegion.HIGHWAY -> 0.16
          AmbienceRegion.INTERIOR -> 0.03
          AmbienceRegion.CITY -> 0.07
        }
        for (i in 0 until chunk) {
          val t = sampleIndex.toDouble() / sampleRate
          // Vento/água: ruído filtrado com respiração lenta, canais decorrelacionados
          lpLeft += filterCoeff * (random.nextDouble(-1.0, 1.0) - lpLeft)
          lpRight += filterCoeff * (random.nextDouble(-1.0, 1.0) - lpRight)
          val swell = 0.75 + 0.25 * sin(2.0 * PI * 0.07 * t) *
            if (region == AmbienceRegion.WATER) 1.6 else 1.0
          var left = lpLeft * baseGain * swell
          var right = lpRight * baseGain * swell
          if (region == AmbienceRegion.CITY || region == AmbienceRegion.HIGHWAY) {
            // Rumor distante de trânsito
            val rumble = sin(2.0 * PI * 46.0 * t) * 0.10 * baseGain
            left += rumble
            right += rumble
          }
          if (region == AmbienceRegion.PARK && night < 0.4f) {
            // Pássaros de dia: chirps curtos esparsos
            if (sampleIndex >= nextBirdAt) {
              birdPhase = 0.0
              nextBirdAt = sampleIndex + sampleRate * (2 + random.nextInt(5))
            }
            if (birdPhase < 0.22) {
              val chirpFreq = 2600.0 + 900.0 * sin(birdPhase * 55.0)
              val chirp = sin(2.0 * PI * chirpFreq * birdPhase) *
                sin(PI * birdPhase / 0.22) * 0.035 * (1.0 - night)
              left += chirp
              right += chirp * 0.8
              birdPhase += 1.0 / sampleRate
            }
          }
          if (region == AmbienceRegion.PARK && night >= 0.4f) {
            // Grilos à noite no parque
            val cricket = sin(2.0 * PI * 4200.0 * t) *
              (0.5 + 0.5 * sin(2.0 * PI * 13.0 * t)) * 0.012 * night
            left += cricket
            right += cricket
          }
          pcm[i * 2] = (left.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
          pcm[i * 2 + 1] = (right.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
          sampleIndex++
        }
        track.write(pcm, 0, pcm.size)
      }
    } catch (_: Throwable) {
      // audio indisponivel: ignora
    } finally {
      if (generation == ambienceGeneration.get()) ambienceRunning.set(false)
      try {
        track?.stop()
        track?.release()
      } catch (_: Throwable) {
      }
    }
  }

  private fun playToneBuffer(
    durationSec: Float,
    mix: SpatialAudio.Mix = SpatialAudio.CENTER,
    generator: (Double, Double) -> Float,
  ) {
    if (!mix.isAudible) return
    if (!oneShotVoices.tryAcquire()) return // teto de vozes: descarta o excedente
    scope.launch {
      try {
        val numSamples = (sampleRate * durationSec).toInt().coerceAtLeast(256)
        val stereo = mix.left != 1f || mix.right != 1f
        val channels = if (stereo) 2 else 1
        val pcm = ShortArray(numSamples * channels)
        for (i in 0 until numSamples) {
          val t = i.toDouble() / sampleRate
          val fadeIn = (i / (sampleRate * 0.004)).coerceAtMost(1.0)
          val fadeOut = ((numSamples - i) / (sampleRate * 0.03)).coerceAtMost(1.0)
          val sample = generator(t, fadeIn * fadeOut).coerceIn(-1f, 1f)
          if (stereo) {
            pcm[i * 2] = (sample * mix.left * Short.MAX_VALUE).toInt().toShort()
            pcm[i * 2 + 1] = (sample * mix.right * Short.MAX_VALUE).toInt().toShort()
          } else {
            pcm[i] = (sample * Short.MAX_VALUE).toInt().toShort()
          }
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
              .setChannelMask(
                if (stereo) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO,
              )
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
      } finally {
        oneShotVoices.release()
      }
    }
  }

  companion object {
    const val MAX_ONE_SHOT_VOICES = 8
  }
}
