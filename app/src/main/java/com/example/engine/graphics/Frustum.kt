package com.example.engine.graphics

import kotlin.math.sqrt

/**
 * Frustum culling conservador: extrai os 6 planos do view-projection
 * (Gribb-Hartmann, matriz column-major igual ao Mat4) e testa esferas.
 * Esfera so e cortada quando esta inteira fora de algum plano, entao
 * nada visivel some na borda da tela. Sem alocacao por frame.
 */
class Frustum {
  // 6 planos x (a, b, c, d) normalizados: distancia = a*x + b*y + c*z + d
  private val planes = FloatArray(24)

  fun update(viewProj: FloatArray) {
    // Linhas da matriz column-major: linha i = m[i], m[4+i], m[8+i], m[12+i]
    setPlane(0, viewProj, 3, 0, 1f) // esquerda: linha3 + linha0
    setPlane(1, viewProj, 3, 0, -1f) // direita: linha3 - linha0
    setPlane(2, viewProj, 3, 1, 1f) // baixo: linha3 + linha1
    setPlane(3, viewProj, 3, 1, -1f) // cima: linha3 - linha1
    setPlane(4, viewProj, 3, 2, 1f) // perto: linha3 + linha2
    setPlane(5, viewProj, 3, 2, -1f) // longe: linha3 - linha2
  }

  private fun setPlane(index: Int, m: FloatArray, rowA: Int, rowB: Int, sign: Float) {
    val a = m[rowA] + sign * m[rowB]
    val b = m[4 + rowA] + sign * m[4 + rowB]
    val c = m[8 + rowA] + sign * m[8 + rowB]
    val d = m[12 + rowA] + sign * m[12 + rowB]
    val len = sqrt(a * a + b * b + c * c)
    val o = index * 4
    if (len > 1e-8f) {
      planes[o] = a / len
      planes[o + 1] = b / len
      planes[o + 2] = c / len
      planes[o + 3] = d / len
    } else {
      // Plano degenerado nunca corta nada
      planes[o] = 0f
      planes[o + 1] = 0f
      planes[o + 2] = 0f
      planes[o + 3] = Float.MAX_VALUE
    }
  }

  /** True se a esfera toca ou esta dentro do frustum (conservador). */
  fun sphereVisible(x: Float, y: Float, z: Float, radius: Float): Boolean {
    for (i in 0 until 6) {
      val o = i * 4
      val dist = planes[o] * x + planes[o + 1] * y + planes[o + 2] * z + planes[o + 3]
      if (dist < -radius) return false
    }
    return true
  }
}
