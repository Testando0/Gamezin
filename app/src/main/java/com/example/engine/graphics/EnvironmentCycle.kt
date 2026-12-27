package com.example.engine.graphics

import com.example.engine.math.Vec3
import kotlin.math.floor

/**
 * Ciclo dia/noite dinâmico (2.8), puro e testável.
 *
 * Começa às 17:40 no golden hour que o jogo já tinha (mesma direção de sol e
 * paleta quente da 2.7.1) e completa o dia em ~12 minutos de jogo. As cores
 * vêm de keyframes interpolados (noite → amanhecer → meio-dia → golden →
 * entardecer → noite) e alimentam céu, neblina, ambiente, sol/lua, exposição
 * e força das sombras/emissivos nos shaders rápido, HQ e de céu.
 *
 * A noite é jogável de propósito: ambiente azulado suficiente para enxergar
 * rua e personagens, janelas/lâmpadas/neon mais fortes e estrelas no céu HQ.
 * Nunca é breu total.
 */
object EnvironmentCycle {
  /** Hora inicial: golden hour atual do jogo. */
  const val START_HOUR = 17f + 40f / 60f

  /** Um dia completo em 12 minutos de tempo de jogo. */
  const val CYCLE_SECONDS = 12f * 60f

  class State(
    val hour: Float,
    /** Direção para o sol (de dia) ou para a lua (à noite), normalizada. */
    val sunDir: Vec3,
    val skyZenith: FloatArray,
    val skyHorizon: FloatArray,
    val fogColor: FloatArray,
    val ambientSky: FloatArray,
    val ambientGround: FloatArray,
    /** Cor × intensidade da luz direcional (sol ou lua). */
    val sunColor: FloatArray,
    val exposure: Float,
    /** 0 = dia, 1 = noite fechada. Controla emissivo/estrelas/ambiente. */
    val nightFactor: Float,
    /** 0 = sem sombra dinâmica (economia real à noite), 1 = sombra cheia. */
    val shadowStrength: Float,
    /** Multiplicador do alpha das blob shadows. */
    val blobAlphaScale: Float,
  )

  private class Keyframe(
    val hour: Float,
    val sunDir: Vec3,
    val zenith: FloatArray,
    val horizon: FloatArray,
    val fog: FloatArray,
    val ambientSky: FloatArray,
    val ambientGround: FloatArray,
    val sunColor: FloatArray,
    val exposure: Float,
    val nightFactor: Float,
    val shadowStrength: Float,
  )

  private fun rgb(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b)

  // Keyframes ordenados por hora; o último (24h) repete o primeiro (0h).
  private val KEYFRAMES = arrayOf(
    // Noite fechada: lua azulada fraca, cidade acesa.
    Keyframe(
      0f, Vec3(-0.35f, 0.55f, 0.25f),
      rgb(0.02f, 0.04f, 0.12f), rgb(0.10f, 0.14f, 0.26f), rgb(0.07f, 0.10f, 0.18f),
      rgb(0.10f, 0.13f, 0.22f), rgb(0.05f, 0.05f, 0.07f),
      rgb(0.22f, 0.30f, 0.48f), 1.12f, 1f, 0f,
    ),
    Keyframe(
      5f, Vec3(-0.30f, 0.42f, 0.28f),
      rgb(0.03f, 0.05f, 0.14f), rgb(0.14f, 0.16f, 0.28f), rgb(0.09f, 0.12f, 0.20f),
      rgb(0.11f, 0.14f, 0.23f), rgb(0.06f, 0.06f, 0.08f),
      rgb(0.24f, 0.32f, 0.50f), 1.10f, 1f, 0f,
    ),
    // Amanhecer: sol nascendo no leste, rosa/laranja no horizonte.
    Keyframe(
      6.5f, Vec3(0.78f, 0.20f, 0.28f),
      rgb(0.16f, 0.28f, 0.58f), rgb(0.99f, 0.62f, 0.44f), rgb(0.88f, 0.66f, 0.56f),
      rgb(0.20f, 0.26f, 0.40f), rgb(0.15f, 0.12f, 0.10f),
      rgb(1.05f, 0.62f, 0.40f), 1.02f, 0.25f, 0.45f,
    ),
    // Manhã clara.
    Keyframe(
      9f, Vec3(0.55f, 0.68f, 0.32f),
      rgb(0.20f, 0.42f, 0.78f), rgb(0.72f, 0.82f, 0.94f), rgb(0.74f, 0.82f, 0.90f),
      rgb(0.26f, 0.34f, 0.48f), rgb(0.20f, 0.18f, 0.15f),
      rgb(1.12f, 1.02f, 0.88f), 0.98f, 0f, 1f,
    ),
    // Meio-dia: sol alto, luz branca, céu azul forte.
    Keyframe(
      13f, Vec3(0.15f, 0.92f, 0.22f),
      rgb(0.16f, 0.40f, 0.82f), rgb(0.66f, 0.80f, 0.95f), rgb(0.70f, 0.80f, 0.90f),
      rgb(0.28f, 0.36f, 0.50f), rgb(0.22f, 0.20f, 0.17f),
      rgb(1.18f, 1.10f, 0.98f), 0.96f, 0f, 1f,
    ),
    // Golden hour: exatamente a paleta/sol da 2.7.1 (visual amado, preservado).
    Keyframe(
      START_HOUR, Vec3(-0.62f, 0.42f, 0.38f),
      rgb(0.20f, 0.34f, 0.68f), rgb(0.98f, 0.62f, 0.42f), rgb(0.93f, 0.72f, 0.58f),
      rgb(0.24f, 0.30f, 0.45f), rgb(0.18f, 0.14f, 0.11f),
      rgb(1.24f, 0.85f, 0.55f), 1.0f, 0f, 1f,
    ),
    // Entardecer: sol baixo no oeste, sombra fraca, luzes da cidade ligando.
    Keyframe(
      19f, Vec3(-0.86f, 0.12f, 0.30f),
      rgb(0.10f, 0.16f, 0.42f), rgb(0.96f, 0.48f, 0.38f), rgb(0.62f, 0.42f, 0.42f),
      rgb(0.16f, 0.20f, 0.34f), rgb(0.11f, 0.09f, 0.09f),
      rgb(1.00f, 0.52f, 0.34f), 1.05f, 0.55f, 0.30f,
    ),
    // Noite chegando.
    Keyframe(
      20.5f, Vec3(-0.45f, 0.45f, 0.25f),
      rgb(0.03f, 0.06f, 0.16f), rgb(0.16f, 0.20f, 0.36f), rgb(0.10f, 0.13f, 0.22f),
      rgb(0.11f, 0.14f, 0.23f), rgb(0.06f, 0.06f, 0.08f),
      rgb(0.26f, 0.34f, 0.52f), 1.10f, 0.95f, 0f,
    ),
    Keyframe(
      24f, Vec3(-0.35f, 0.55f, 0.25f),
      rgb(0.02f, 0.04f, 0.12f), rgb(0.10f, 0.14f, 0.26f), rgb(0.07f, 0.10f, 0.18f),
      rgb(0.10f, 0.13f, 0.22f), rgb(0.05f, 0.05f, 0.07f),
      rgb(0.22f, 0.30f, 0.48f), 1.12f, 1f, 0f,
    ),
  )

  /** Hora do dia (0..24) para um tempo de jogo decorrido em segundos. */
  fun hourAt(elapsedSeconds: Float): Float {
    val advanced = START_HOUR + elapsedSeconds.coerceAtLeast(0f) * (24f / CYCLE_SECONDS)
    return advanced - floor(advanced / 24f) * 24f
  }

  fun stateAt(elapsedSeconds: Float): State = stateAtHour(hourAt(elapsedSeconds))

  fun stateAtHour(hourIn: Float): State {
    val hour = ((hourIn % 24f) + 24f) % 24f
    var i = 0
    while (i < KEYFRAMES.size - 2 && hour > KEYFRAMES[i + 1].hour) i++
    val a = KEYFRAMES[i]
    val b = KEYFRAMES[i + 1]
    val span = (b.hour - a.hour).coerceAtLeast(0.0001f)
    val rawT = ((hour - a.hour) / span).coerceIn(0f, 1f)
    // Smoothstep: transição natural, sem tranco nas pontas do keyframe.
    val t = rawT * rawT * (3f - 2f * rawT)

    fun mixColor(x: FloatArray, y: FloatArray) = floatArrayOf(
      x[0] + (y[0] - x[0]) * t,
      x[1] + (y[1] - x[1]) * t,
      x[2] + (y[2] - x[2]) * t,
    )
    fun mixScalar(x: Float, y: Float) = x + (y - x) * t

    val shadow = mixScalar(a.shadowStrength, b.shadowStrength)
    return State(
      hour = hour,
      sunDir = Vec3(
        mixScalar(a.sunDir.x, b.sunDir.x),
        mixScalar(a.sunDir.y, b.sunDir.y),
        mixScalar(a.sunDir.z, b.sunDir.z),
      ).normalized(),
      skyZenith = mixColor(a.zenith, b.zenith),
      skyHorizon = mixColor(a.horizon, b.horizon),
      fogColor = mixColor(a.fog, b.fog),
      ambientSky = mixColor(a.ambientSky, b.ambientSky),
      ambientGround = mixColor(a.ambientGround, b.ambientGround),
      sunColor = mixColor(a.sunColor, b.sunColor),
      exposure = mixScalar(a.exposure, b.exposure),
      nightFactor = mixScalar(a.nightFactor, b.nightFactor),
      shadowStrength = shadow,
      // Blob nunca some de vez: à noite vira só o contato com o chão.
      blobAlphaScale = 0.35f + 0.65f * shadow,
    )
  }

  /** "17:40" para o diagnóstico/modal. */
  fun formatHour(hour: Float): String {
    // Arredonda p/ o minuto mais próximo (17,6667h em float é 17:39,9999)
    val totalMinutes = ((((hour % 24f) + 24f) % 24f) * 60f + 0.5f).toInt() % (24 * 60)
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return "%02d:%02d".format(h, m)
  }
}
