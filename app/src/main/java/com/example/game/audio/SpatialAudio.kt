package com.example.game.audio

import com.example.engine.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Áudio posicional estéreo barato (2.8), puro e testável: atenuação por
 * distância + pan esquerda/direita em relação à direção que o jogador olha.
 * Sem HRTF nem reverberação — é o que cabe num celular de entrada sem custo.
 */
object SpatialAudio {
  /** Mistura pronta: ganho geral e ganhos por canal (equal-power). */
  data class Mix(
    val gain: Float,
    val pan: Float, // -1 esquerda, +1 direita
    val left: Float,
    val right: Float,
  ) {
    val isAudible: Boolean get() = gain > 0.01f
  }

  val CENTER = Mix(gain = 1f, pan = 0f, left = 1f, right = 1f)
  val SILENT = Mix(gain = 0f, pan = 0f, left = 0f, right = 0f)

  /**
   * [listenerYawDeg] segue a convenção do jogo: frente = (sin(yaw), cos(yaw))
   * no plano XZ. Além de [maxDistance] o som nem é gerado (economia real).
   */
  fun mix(
    listener: Vec3,
    source: Vec3,
    listenerYawDeg: Float,
    maxDistance: Float = 60f,
    referenceDistance: Float = 6f,
  ): Mix {
    val dx = source.x - listener.x
    val dy = source.y - listener.y
    val dz = source.z - listener.z
    val dist = sqrt(dx * dx + dy * dy + dz * dz)
    if (dist >= maxDistance) return SILENT
    if (dist < 0.5f) return CENTER

    // Atenuação suave 1/(1+d/ref), com fade final até o corte.
    val attenuation = 1f / (1f + dist / referenceDistance.coerceAtLeast(0.5f))
    val fade = ((maxDistance - dist) / (maxDistance * 0.25f)).coerceIn(0f, 1f)
    val gain = (attenuation * fade).coerceIn(0f, 1f)

    val yawRad = listenerYawDeg * (PI.toFloat() / 180f)
    // Vetor "direita" do ouvinte no plano XZ.
    val rightX = cos(yawRad)
    val rightZ = -sin(yawRad)
    val pan = ((dx * rightX + dz * rightZ) / dist).coerceIn(-0.85f, 0.85f)

    // Equal-power: potência total constante ao varrer o pan.
    val angle = (pan + 1f) * (PI.toFloat() / 4f)
    return Mix(
      gain = gain,
      pan = pan,
      left = gain * cos(angle) * 1.4142f,
      right = gain * sin(angle) * 1.4142f,
    )
  }
}

/** Regiões do ambiente procedural (vento/cidade/água) por área e hora. */
enum class AmbienceRegion {
  CITY,
  PARK,
  WATER,
  HIGHWAY,
  INTERIOR,
}
