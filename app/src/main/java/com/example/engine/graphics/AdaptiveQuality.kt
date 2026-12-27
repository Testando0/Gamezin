package com.example.engine.graphics

import kotlin.math.exp

/**
 * Governador de qualidade adaptativa (2.8), puro e testável.
 *
 * Entrada: tempo real de frame. Saída: preset efetivo + fator de resolução
 * dinâmica (DRS) quantizado. Regras para não oscilar:
 * - EMA do frame time (constante de ~0,5s), picos isolados não derrubam nada;
 * - histerese: desce acima de 19,5ms sustentados, sobe abaixo de 13,5ms;
 * - tempo de sustentação (1,2s p/ descer, 4s p/ subir) + cooldown de 2,5s
 *   após qualquer mudança, então o FBO não é reconstruído toda hora;
 * - descer mexe primeiro na resolução (barato) e só depois no preset;
 *   subir devolve a resolução antes de tentar um preset maior;
 * - nunca passa do teto (RAM ou escolha do jogador ao religar o automático).
 */
class AdaptiveQualityGovernor(
  ceiling: GraphicsPreset,
  initial: GraphicsPreset,
) {
  var ceiling: GraphicsPreset = ceiling
    private set

  var effectivePreset: GraphicsPreset = clampToCeiling(initial, ceiling)
    private set

  /** Índice em [DRS_STEPS]; 0 = resolução cheia do preset. */
  var drsStep: Int = 0
    private set

  val resolutionFactor: Float get() = DRS_STEPS[drsStep]

  var emaFrameMs: Float = 16.7f
    private set

  private var slowTimeSec = 0f
  private var fastTimeSec = 0f
  private var cooldownSec = STARTUP_GRACE_SEC
  private var warmedUp = false

  fun reset(ceiling: GraphicsPreset, initial: GraphicsPreset) {
    this.ceiling = ceiling
    effectivePreset = clampToCeiling(initial, ceiling)
    drsStep = 0
    emaFrameMs = 16.7f
    slowTimeSec = 0f
    fastTimeSec = 0f
    cooldownSec = STARTUP_GRACE_SEC
    warmedUp = false
  }

  /** Jogador escolheu manualmente: o governador só espelha, sem DRS. */
  fun forceManual(preset: GraphicsPreset) {
    ceiling = preset
    effectivePreset = preset
    drsStep = 0
    slowTimeSec = 0f
    fastTimeSec = 0f
    cooldownSec = CHANGE_COOLDOWN_SEC
  }

  /**
   * Alimenta um frame. Retorna true se preset ou resolução mudaram.
   * Frames absurdos (retorno de background, compilação de shader) são
   * ignorados em vez de punir a qualidade.
   */
  fun onFrame(frameMs: Float, dtSec: Float): Boolean {
    if (dtSec <= 0f || frameMs <= 0f || frameMs > MAX_CREDIBLE_FRAME_MS) return false
    val clampedMs = frameMs.coerceIn(2f, 50f)
    if (!warmedUp) {
      emaFrameMs = clampedMs
      warmedUp = true
    } else {
      val alpha = 1f - exp(-dtSec / EMA_TAU_SEC)
      emaFrameMs += (clampedMs - emaFrameMs) * alpha
    }

    if (cooldownSec > 0f) {
      cooldownSec -= dtSec
      slowTimeSec = 0f
      fastTimeSec = 0f
      return false
    }

    when {
      emaFrameMs > SLOW_THRESHOLD_MS -> {
        slowTimeSec += dtSec
        fastTimeSec = 0f
      }
      emaFrameMs < FAST_THRESHOLD_MS -> {
        fastTimeSec += dtSec
        slowTimeSec = 0f
      }
      else -> {
        slowTimeSec = 0f
        fastTimeSec = 0f
      }
    }

    // Sob carga pesada de verdade, reage mais rápido (sem oscilar: a
    // histerese p/ subir continua longa).
    val slowSustainNeeded = if (emaFrameMs > SEVERE_THRESHOLD_MS) {
      SEVERE_SUSTAIN_SEC
    } else {
      SLOW_SUSTAIN_SEC
    }
    if (slowTimeSec >= slowSustainNeeded) {
      slowTimeSec = 0f
      return stepDown()
    }
    if (fastTimeSec >= FAST_SUSTAIN_SEC) {
      fastTimeSec = 0f
      return stepUp()
    }
    return false
  }

  private fun stepDown(): Boolean {
    // Resolução primeiro até o piso confortável; depois o preset, devolvendo
    // parte da resolução para a imagem não desabar de uma vez.
    if (drsStep < DRS_PRESET_DROP_STEP) {
      drsStep++
    } else if (effectivePreset.ordinal > 0) {
      effectivePreset = effectivePreset.steppedDown()
      drsStep = DRS_AFTER_PRESET_DROP_STEP
    } else if (drsStep < DRS_STEPS.lastIndex) {
      drsStep++
    } else {
      return false // já está no mínimo absoluto (LEVE + menor resolução)
    }
    cooldownSec = if (emaFrameMs > SEVERE_THRESHOLD_MS) {
      SEVERE_COOLDOWN_SEC
    } else {
      CHANGE_COOLDOWN_SEC
    }
    return true
  }

  private fun stepUp(): Boolean {
    if (drsStep > 0) {
      drsStep--
    } else if (effectivePreset.ordinal < ceiling.ordinal) {
      effectivePreset = effectivePreset.steppedUp(ceiling)
      drsStep = DRS_AFTER_PRESET_RISE_STEP
    } else {
      return false // já está no teto com resolução cheia
    }
    cooldownSec = CHANGE_COOLDOWN_SEC
    return true
  }

  companion object {
    /** Fatores de resolução dinâmica quantizados (sem reconstruir FBO por frame). */
    val DRS_STEPS = floatArrayOf(1.0f, 0.92f, 0.85f, 0.78f, 0.70f, 0.62f)

    private const val EMA_TAU_SEC = 0.5f
    private const val SLOW_THRESHOLD_MS = 19.5f
    private const val FAST_THRESHOLD_MS = 13.5f
    private const val SLOW_SUSTAIN_SEC = 1.2f
    private const val SEVERE_THRESHOLD_MS = 26f
    private const val SEVERE_SUSTAIN_SEC = 0.6f
    private const val SEVERE_COOLDOWN_SEC = 1.5f
    private const val FAST_SUSTAIN_SEC = 4.0f
    private const val CHANGE_COOLDOWN_SEC = 2.5f
    private const val STARTUP_GRACE_SEC = 3.0f
    private const val MAX_CREDIBLE_FRAME_MS = 100f

    /** Desce a resolução até 0,78 antes de trocar de preset. */
    private const val DRS_PRESET_DROP_STEP = 3

    /** Ao trocar de preset (para baixo ou para cima), recomeça em 0,92/0,85. */
    private const val DRS_AFTER_PRESET_DROP_STEP = 1
    private const val DRS_AFTER_PRESET_RISE_STEP = 2

    private fun clampToCeiling(
      preset: GraphicsPreset,
      ceiling: GraphicsPreset,
    ): GraphicsPreset =
      GraphicsPreset.entries[minOf(preset.ordinal, ceiling.ordinal)]
  }
}

/** Ring buffer de tempos de frame p/ média e p95 do diagnóstico. */
class FrameTimeStats(private val capacity: Int = 120) {
  private val samples = FloatArray(capacity)
  private var count = 0
  private var cursor = 0

  fun add(frameMs: Float) {
    if (frameMs <= 0f || frameMs > 250f) return
    samples[cursor] = frameMs
    cursor = (cursor + 1) % capacity
    if (count < capacity) count++
  }

  fun averageMs(): Float {
    if (count == 0) return 0f
    var sum = 0f
    for (i in 0 until count) sum += samples[i]
    return sum / count
  }

  fun p95Ms(): Float {
    if (count == 0) return 0f
    val sorted = samples.copyOf(count)
    sorted.sort()
    val idx = ((count - 1) * 0.95f).toInt().coerceIn(0, count - 1)
    return sorted[idx]
  }

  fun fps(): Int {
    val avg = averageMs()
    return if (avg > 0f) (1000f / avg).toInt().coerceAtLeast(1) else 0
  }
}
