package com.example

import com.example.engine.graphics.AdaptiveQualityGovernor
import com.example.engine.graphics.EnvironmentCycle
import com.example.engine.graphics.Frustum
import com.example.engine.graphics.GraphicsPreset
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.game.audio.SpatialAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Testes dos sistemas puros da etapa gráfica 2.8. */
class GraphicsOptimizationTest {

  // ---------- Perfis ----------

  @Test
  fun presetsAreOrderedAndLodGetsCheaperOnLowerPresets() {
    val entries = GraphicsPreset.entries
    assertEquals(
      listOf("LEVE", "MEDIO", "ALTO", "ULTRA"),
      entries.map { it.name },
    )
    for (i in 1 until entries.size) {
      assertTrue(entries[i].surfaceScale >= entries[i - 1].surfaceScale)
      assertTrue(entries[i].viewDistance > entries[i - 1].viewDistance)
      assertTrue(entries[i].npcSimplifiedDistance > entries[i - 1].npcSimplifiedDistance)
      assertTrue(entries[i].maxSkinnedCharacters > entries[i - 1].maxSkinnedCharacters)
      assertTrue(entries[i].vehicleDetailDistance > entries[i - 1].vehicleDetailDistance)
    }
    assertTrue(GraphicsPreset.LEVE.useFastShader)
    assertTrue(GraphicsPreset.ALTO.motionBlurAllowed)
    assertFalse(GraphicsPreset.MEDIO.motionBlurAllowed)
  }

  @Test
  fun ramCeilingAndInitialAutoPresetPreserveEntryDevices() {
    assertEquals(GraphicsPreset.LEVE, GraphicsPreset.autoCeilingForRam(2048))
    // Galaxy A14 4GB: teto MÉDIO, mas abre em LEVE como antes da 2.8
    assertEquals(GraphicsPreset.MEDIO, GraphicsPreset.autoCeilingForRam(4096))
    assertEquals(
      GraphicsPreset.LEVE,
      GraphicsPreset.initialAutoPreset(GraphicsPreset.MEDIO),
    )
    assertEquals(GraphicsPreset.ALTO, GraphicsPreset.autoCeilingForRam(6144))
    assertEquals(GraphicsPreset.ULTRA, GraphicsPreset.autoCeilingForRam(12288))
    assertEquals(
      GraphicsPreset.MEDIO,
      GraphicsPreset.initialAutoPreset(GraphicsPreset.ULTRA),
    )
    // Nome salvo da versão antiga continua restaurando
    assertEquals(GraphicsPreset.ULTRA, GraphicsPreset.fromSavedName("MAXIMO"))
    assertEquals(null, GraphicsPreset.fromSavedName("inexistente"))
  }

  // ---------- Governador adaptativo ----------

  private fun feed(
    governor: AdaptiveQualityGovernor,
    frameMs: Float,
    seconds: Float,
  ) {
    var elapsed = 0f
    val dt = 1f / 60f
    while (elapsed < seconds) {
      governor.onFrame(frameMs, dt)
      elapsed += dt
    }
  }

  @Test
  fun governorStepsDownResolutionThenPresetUnderSustainedLoad() {
    val governor = AdaptiveQualityGovernor(GraphicsPreset.ULTRA, GraphicsPreset.ALTO)
    feed(governor, frameMs = 30f, seconds = 30f)
    // Sob carga sustentada tem que chegar no mínimo absoluto, sem travar no meio
    assertEquals(GraphicsPreset.LEVE, governor.effectivePreset)
    assertEquals(AdaptiveQualityGovernor.DRS_STEPS.last(), governor.resolutionFactor, 0.001f)
  }

  @Test
  fun governorStepsUpOnlyToCeilingWhenFast() {
    val governor = AdaptiveQualityGovernor(GraphicsPreset.MEDIO, GraphicsPreset.LEVE)
    feed(governor, frameMs = 8f, seconds = 60f)
    assertEquals(GraphicsPreset.MEDIO, governor.effectivePreset)
    assertEquals(1f, governor.resolutionFactor, 0.001f)
  }

  @Test
  fun governorIgnoresIsolatedHitchesAndHoldsInDeadBand() {
    val governor = AdaptiveQualityGovernor(GraphicsPreset.ALTO, GraphicsPreset.MEDIO)
    // Um pico isolado (compilação de shader / retorno de background) não pune
    governor.onFrame(500f, 0.5f)
    feed(governor, frameMs = 16.7f, seconds = 20f)
    assertEquals(GraphicsPreset.MEDIO, governor.effectivePreset)
    assertEquals(1f, governor.resolutionFactor, 0.001f)
  }

  @Test
  fun governorManualModeHasNoDynamicResolution() {
    val governor = AdaptiveQualityGovernor(GraphicsPreset.MEDIO, GraphicsPreset.LEVE)
    governor.forceManual(GraphicsPreset.ULTRA)
    assertEquals(GraphicsPreset.ULTRA, governor.effectivePreset)
    assertEquals(1f, governor.resolutionFactor, 0.001f)
  }

  // ---------- Frustum ----------

  @Test
  fun frustumWithIdentityMatrixCullsOutsideSpheres() {
    val frustum = Frustum()
    frustum.setFromViewProjection(Mat4.identity())
    assertTrue(frustum.intersectsSphere(0f, 0f, 0f, 0.5f))
    assertFalse(frustum.intersectsSphere(10f, 0f, 0f, 1f))
    assertFalse(frustum.intersectsSphere(0f, -10f, 0f, 1f))
    // Esfera grande tocando a borda continua visível (conservador)
    assertTrue(frustum.intersectsSphere(1.4f, 0f, 0f, 0.6f))
  }

  @Test
  fun frustumWithPerspectiveSeesAheadAndCullsBehind() {
    val proj = Mat4.perspective(58f, 16f / 9f, 0.25f, 200f)
    val view = Mat4.lookAt(Vec3(0f, 2f, 10f), Vec3(0f, 2f, 0f))
    val vp = Mat4.multiply(FloatArray(16), proj, view)
    val frustum = Frustum()
    frustum.setFromViewProjection(vp)
    // À frente da câmera (olhando p/ -Z)
    assertTrue(frustum.intersectsSphere(0f, 2f, -30f, 2f))
    // Atrás da câmera
    assertFalse(frustum.intersectsSphere(0f, 2f, 40f, 2f))
    // Muito à esquerda, fora do campo de visão
    assertFalse(frustum.intersectsSphere(-120f, 2f, -30f, 2f))
    // Além do far plane
    assertFalse(frustum.intersectsSphere(0f, 2f, -400f, 5f))
  }

  // ---------- Ciclo dia/noite ----------

  @Test
  fun environmentStartsAtGoldenHourAndCyclesInTwelveMinutes() {
    assertEquals(EnvironmentCycle.START_HOUR, EnvironmentCycle.hourAt(0f), 0.001f)
    val golden = EnvironmentCycle.stateAt(0f)
    assertEquals(0f, golden.nightFactor, 0.001f)
    assertEquals(1f, golden.shadowStrength, 0.001f)
    // Mesma direção de sol da 2.7.1
    val expected = Vec3(-0.62f, 0.42f, 0.38f).normalized()
    assertEquals(expected.x, golden.sunDir.x, 0.01f)
    assertEquals(expected.y, golden.sunDir.y, 0.01f)
    assertEquals(expected.z, golden.sunDir.z, 0.01f)
    // 12 minutos depois volta ao mesmo horário
    assertEquals(
      EnvironmentCycle.START_HOUR,
      EnvironmentCycle.hourAt(EnvironmentCycle.CYCLE_SECONDS),
      0.01f,
    )
  }

  @Test
  fun nightIsPlayableWithMoonlightAndNoDynamicShadow() {
    val night = EnvironmentCycle.stateAtHour(0f)
    assertEquals(1f, night.nightFactor, 0.001f)
    assertEquals(0f, night.shadowStrength, 0.001f)
    // Ambiente noturno existe (nunca breu total) e blob vira só contato
    assertTrue(night.ambientSky[2] > 0.1f)
    assertTrue(night.blobAlphaScale in 0.3f..0.4f)
    val noon = EnvironmentCycle.stateAtHour(13f)
    assertEquals(0f, noon.nightFactor, 0.001f)
    assertTrue(noon.sunDir.y > 0.85f)
    assertTrue(noon.sunColor[0] > night.sunColor[0])
  }

  @Test
  fun environmentInterpolatesSmoothlyBetweenKeyframes() {
    var previousNight = -1f
    var hour = 17.5f
    while (hour <= 21f) {
      val state = EnvironmentCycle.stateAtHour(hour)
      assertTrue(state.nightFactor >= previousNight - 0.001f)
      assertTrue(state.sunDir.length() in 0.99f..1.01f)
      previousNight = state.nightFactor
      hour += 0.25f
    }
    assertEquals("17:40", EnvironmentCycle.formatHour(EnvironmentCycle.START_HOUR))
    assertEquals("00:00", EnvironmentCycle.formatHour(24f))
  }

  // ---------- Áudio espacial ----------

  @Test
  fun spatialAudioAttenuatesAndPansByDirection() {
    val listener = Vec3(0f, 0f, 0f)
    // Convenção do jogo: yaw 0 olha p/ +Z; direita é +X
    val right = SpatialAudio.mix(listener, Vec3(20f, 0f, 0f), listenerYawDeg = 0f)
    assertTrue(right.pan > 0.5f)
    assertTrue(right.right > right.left)
    val left = SpatialAudio.mix(listener, Vec3(-20f, 0f, 0f), listenerYawDeg = 0f)
    assertTrue(left.pan < -0.5f)
    assertTrue(left.left > left.right)

    val near = SpatialAudio.mix(listener, Vec3(0f, 0f, 4f), listenerYawDeg = 0f)
    val far = SpatialAudio.mix(listener, Vec3(0f, 0f, 40f), listenerYawDeg = 0f)
    assertTrue(near.gain > far.gain)
    assertTrue(near.isAudible)

    // Além do alcance nem gera som; em cima do ouvinte é centro cheio
    val inaudible = SpatialAudio.mix(listener, Vec3(0f, 0f, 200f), listenerYawDeg = 0f)
    assertFalse(inaudible.isAudible)
    val onTop = SpatialAudio.mix(listener, Vec3(0.1f, 0f, 0f), listenerYawDeg = 0f)
    assertEquals(1f, onTop.gain, 0.001f)
    assertEquals(0f, onTop.pan, 0.001f)
  }
}
