package com.example.engine.graphics

import kotlin.math.sqrt

/**
 * Frustum culling real (2.8): 6 planos extraídos da matriz view-projection
 * column-major (mesmo layout de [com.example.engine.math.Mat4]) e teste de
 * esfera conservador — objeto só é descartado se a esfera inteira estiver
 * fora de algum plano, então nada some na borda da tela.
 *
 * Reutilizável sem alocação: uma instância p/ câmera, outra p/ luz (sombras).
 */
class Frustum {
  // 6 planos × (a, b, c, d), normalizados: distância = a·x + b·y + c·z + d.
  private val planes = FloatArray(24)

  fun setFromViewProjection(m: FloatArray) {
    // Linhas da matriz column-major: row i = (m[i], m[4+i], m[8+i], m[12+i]).
    // Planos de Gribb–Hartmann: esquerda/direita/baixo/cima/perto/longe.
    setPlane(0, m[3] + m[0], m[7] + m[4], m[11] + m[8], m[15] + m[12])
    setPlane(1, m[3] - m[0], m[7] - m[4], m[11] - m[8], m[15] - m[12])
    setPlane(2, m[3] + m[1], m[7] + m[5], m[11] + m[9], m[15] + m[13])
    setPlane(3, m[3] - m[1], m[7] - m[5], m[11] - m[9], m[15] - m[13])
    setPlane(4, m[3] + m[2], m[7] + m[6], m[11] + m[10], m[15] + m[14])
    setPlane(5, m[3] - m[2], m[7] - m[6], m[11] - m[10], m[15] - m[14])
  }

  private fun setPlane(index: Int, a: Float, b: Float, c: Float, d: Float) {
    val len = sqrt(a * a + b * b + c * c)
    val o = index * 4
    if (len < 1e-8f) {
      // Plano degenerado: nunca descarta (conservador).
      planes[o] = 0f; planes[o + 1] = 0f; planes[o + 2] = 0f; planes[o + 3] = 1e9f
      return
    }
    val inv = 1f / len
    planes[o] = a * inv
    planes[o + 1] = b * inv
    planes[o + 2] = c * inv
    planes[o + 3] = d * inv
  }

  /** True se a esfera toca o frustum (pode estar visível). */
  fun intersectsSphere(cx: Float, cy: Float, cz: Float, radius: Float): Boolean {
    var o = 0
    while (o < 24) {
      val dist = planes[o] * cx + planes[o + 1] * cy + planes[o + 2] * cz + planes[o + 3]
      if (dist < -radius) return false
      o += 4
    }
    return true
  }
}
