package com.example

import com.example.engine.graphics.Frustum
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrustumTest {
  private fun cameraFrustum(): Frustum {
    val proj = Mat4.perspective(58f, 2f, 0.25f, 150f)
    val view = Mat4.lookAt(Vec3(0f, 3f, 0f), Vec3(0f, 3f, -10f))
    val vp = Mat4.multiply(FloatArray(16), proj, view)
    return Frustum().apply { update(vp) }
  }

  @Test
  fun frenteVisivelAtrasCortado() {
    val f = cameraFrustum()
    assertTrue(f.sphereVisible(0f, 1f, -20f, 1.6f))
    assertFalse(f.sphereVisible(0f, 1f, 20f, 1.6f))
  }

  @Test
  fun ladosEAlemDoFarCortados() {
    val f = cameraFrustum()
    assertFalse(f.sphereVisible(-80f, 1f, -20f, 1.6f))
    assertTrue(f.sphereVisible(15f, 1f, -20f, 1.6f))
    assertFalse(f.sphereVisible(0f, 1f, -200f, 1.6f))
    assertFalse(f.sphereVisible(0f, 80f, -20f, 1.6f))
  }

  @Test
  fun esferaParcialNaBordaNuncaSome() {
    val f = cameraFrustum()
    // Chunk grande tocando a borda e carro parcial na direita continuam
    assertTrue(f.sphereVisible(-40f, 10f, -20f, 45f))
    assertTrue(f.sphereVisible(24f, 1f, -20f, 3.4f))
    assertFalse(f.sphereVisible(0f, 10f, 30f, 5f))
  }
}
