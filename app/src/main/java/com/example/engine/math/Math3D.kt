package com.example.engine.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class Vec2(val x: Float = 0f, val y: Float = 0f) {
  operator fun plus(o: Vec2) = Vec2(x + o.x, y + o.y)
  operator fun minus(o: Vec2) = Vec2(x - o.x, y - o.y)
  operator fun times(s: Float) = Vec2(x * s, y * s)
  fun length(): Float = sqrt(x * x + y * y)
  fun normalized(): Vec2 {
    val len = length()
    return if (len > 1e-5f) Vec2(x / len, y / len) else Vec2(0f, 0f)
  }
}

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
  operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
  operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
  operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
  operator fun unaryMinus() = Vec3(-x, -y, -z)

  fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z

  fun cross(o: Vec3): Vec3 =
    Vec3(
      y * o.z - z * o.y,
      z * o.x - x * o.z,
      x * o.y - y * o.x,
    )

  fun lengthSq(): Float = x * x + y * y + z * z
  fun length(): Float = sqrt(lengthSq())

  fun normalized(): Vec3 {
    val len = length()
    return if (len > 1e-5f) Vec3(x / len, y / len, z / len) else Vec3(0f, 1f, 0f)
  }

  fun xzDistanceTo(o: Vec3): Float {
    val dx = x - o.x
    val dz = z - o.z
    return sqrt(dx * dx + dz * dz)
  }

  companion object {
    val ZERO = Vec3(0f, 0f, 0f)
    val UP = Vec3(0f, 1f, 0f)
  }
}

data class AABB(
  val minX: Float,
  val minY: Float,
  val minZ: Float,
  val maxX: Float,
  val maxY: Float,
  val maxZ: Float,
) {
  val centerX: Float get() = (minX + maxX) * 0.5f
  val centerY: Float get() = (minY + maxY) * 0.5f
  val centerZ: Float get() = (minZ + maxZ) * 0.5f

  fun containsXZ(x: Float, z: Float, margin: Float = 0f): Boolean {
    return x >= minX - margin && x <= maxX + margin && z >= minZ - margin && z <= maxZ + margin
  }

  /**
   * Resolves a horizontal circle (x, z, radius) against this AABB if vertically overlapping.
   * Returns corrected (x, z) or null if no collision.
   */
  fun resolveCircleXZ(cx: Float, cz: Float, radius: Float, bottomY: Float, topY: Float): Vec2? {
    if (topY <= minY || bottomY >= maxY) return null
    val closestX = clamp(cx, minX, maxX)
    val closestZ = clamp(cz, minZ, maxZ)
    val dx = cx - closestX
    val dz = cz - closestZ
    val distSq = dx * dx + dz * dz
    if (distSq >= radius * radius) return null

    if (distSq > 1e-6f) {
      val dist = sqrt(distSq)
      val push = radius - dist
      return Vec2(cx + (dx / dist) * push, cz + (dz / dist) * push)
    }

    // Center is inside AABB; push out along shallowest axis
    val leftPen = cx - minX
    val rightPen = maxX - cx
    val topPen = cz - minZ
    val bottomPen = maxZ - cz
    val minPen = min(min(leftPen, rightPen), min(topPen, bottomPen))
    return when (minPen) {
      leftPen -> Vec2(minX - radius, cz)
      rightPen -> Vec2(maxX + radius, cz)
      topPen -> Vec2(cx, minZ - radius)
      else -> Vec2(cx, maxZ + radius)
    }
  }

  /**
   * Ray-AABB intersection returning t in [0, maxDist], or null if no hit.
   */
  fun intersectRay(origin: Vec3, dir: Vec3, maxDist: Float): Float? {
    var tMin = 0f
    var tMax = maxDist

    // X slab
    if (abs(dir.x) < 1e-6f) {
      if (origin.x < minX || origin.x > maxX) return null
    } else {
      val invD = 1f / dir.x
      var t1 = (minX - origin.x) * invD
      var t2 = (maxX - origin.x) * invD
      if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
      tMin = max(tMin, t1)
      tMax = min(tMax, t2)
      if (tMin > tMax) return null
    }

    // Y slab
    if (abs(dir.y) < 1e-6f) {
      if (origin.y < minY || origin.y > maxY) return null
    } else {
      val invD = 1f / dir.y
      var t1 = (minY - origin.y) * invD
      var t2 = (maxY - origin.y) * invD
      if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
      tMin = max(tMin, t1)
      tMax = min(tMax, t2)
      if (tMin > tMax) return null
    }

    // Z slab
    if (abs(dir.z) < 1e-6f) {
      if (origin.z < minZ || origin.z > maxZ) return null
    } else {
      val invD = 1f / dir.z
      var t1 = (minZ - origin.z) * invD
      var t2 = (maxZ - origin.z) * invD
      if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
      tMin = max(tMin, t1)
      tMax = min(tMax, t2)
      if (tMin > tMax) return null
    }

    return tMin
  }
}

object Mat4 {
  private val mulScratch = ThreadLocal.withInitial { FloatArray(16) }

  fun identity(out: FloatArray = FloatArray(16)): FloatArray {
    for (i in 0 until 16) out[i] = 0f
    out[0] = 1f; out[5] = 1f; out[10] = 1f; out[15] = 1f
    return out
  }

  fun setTranslate(m: FloatArray, x: Float, y: Float, z: Float): FloatArray {
    identity(m)
    m[12] = x; m[13] = y; m[14] = z
    return m
  }

  fun multiply(out: FloatArray, a: FloatArray, b: FloatArray): FloatArray {
    val r = mulScratch.get()!!
    for (col in 0 until 4) {
      val c4 = col * 4
      for (row in 0 until 4) {
        r[c4 + row] =
          a[row] * b[c4] +
            a[4 + row] * b[c4 + 1] +
            a[8 + row] * b[c4 + 2] +
            a[12 + row] * b[c4 + 3]
      }
    }
    r.copyInto(out)
    return out
  }

  fun trs(
    tx: Float,
    ty: Float,
    tz: Float,
    rxDeg: Float = 0f,
    ryDeg: Float = 0f,
    rzDeg: Float = 0f,
    sx: Float = 1f,
    sy: Float = 1f,
    sz: Float = 1f,
    out: FloatArray = FloatArray(16),
  ): FloatArray {
    val rx = rxDeg * (PI.toFloat() / 180f)
    val ry = ryDeg * (PI.toFloat() / 180f)
    val rz = rzDeg * (PI.toFloat() / 180f)

    val cx = cos(rx); val sxr = sin(rx)
    val cy = cos(ry); val syr = sin(ry)
    val cz = cos(rz); val szr = sin(rz)

    // Rotation order: Y * X * Z (natural yaw, pitch, roll for characters & vehicles)
    val r00 = cy * cz + syr * sxr * szr
    val r10 = cx * szr
    val r20 = -syr * cz + cy * sxr * szr

    val r01 = -cy * szr + syr * sxr * cz
    val r11 = cx * cz
    val r21 = syr * szr + cy * sxr * cz

    val r02 = syr * cx
    val r12 = -sxr
    val r22 = cy * cx

    out[0] = r00 * sx; out[1] = r10 * sx; out[2] = r20 * sx; out[3] = 0f
    out[4] = r01 * sy; out[5] = r11 * sy; out[6] = r21 * sy; out[7] = 0f
    out[8] = r02 * sz; out[9] = r12 * sz; out[10] = r22 * sz; out[11] = 0f
    out[12] = tx; out[13] = ty; out[14] = tz; out[15] = 1f
    return out
  }

  fun perspective(fovDeg: Float, aspect: Float, near: Float, far: Float, out: FloatArray = FloatArray(16)): FloatArray {
    val f = 1f / tan((fovDeg * PI.toFloat() / 180f) * 0.5f)
    val nf = 1f / (near - far)
    for (i in 0 until 16) out[i] = 0f
    out[0] = f / max(aspect, 0.1f)
    out[5] = f
    out[10] = (far + near) * nf
    out[11] = -1f
    out[14] = 2f * far * near * nf
    return out
  }

  fun ortho(
    left: Float,
    right: Float,
    bottom: Float,
    top: Float,
    near: Float,
    far: Float,
    out: FloatArray = FloatArray(16),
  ): FloatArray {
    for (i in 0 until 16) out[i] = 0f
    out[0] = 2f / (right - left)
    out[5] = 2f / (top - bottom)
    out[10] = -2f / (far - near)
    out[12] = -(right + left) / (right - left)
    out[13] = -(top + bottom) / (top - bottom)
    out[14] = -(far + near) / (far - near)
    out[15] = 1f
    return out
  }

  fun lookAt(eye: Vec3, target: Vec3, up: Vec3 = Vec3.UP, out: FloatArray = FloatArray(16)): FloatArray {
    val f = (target - eye).normalized()
    var s = f.cross(up)
    if (s.lengthSq() < 1e-6f) {
      s = f.cross(Vec3(0f, 0f, 1f))
    }
    s = s.normalized()
    val u = s.cross(f)

    out[0] = s.x; out[4] = s.y; out[8] = s.z; out[12] = -s.dot(eye)
    out[1] = u.x; out[5] = u.y; out[9] = u.z; out[13] = -u.dot(eye)
    out[2] = -f.x; out[6] = -f.y; out[10] = -f.z; out[14] = f.dot(eye)
    out[3] = 0f; out[7] = 0f; out[11] = 0f; out[15] = 1f
    return out
  }
}

fun clamp(v: Float, minVal: Float, maxVal: Float): Float = max(minVal, min(maxVal, v))

fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * clamp(t, 0f, 1f)

fun lerpVec3(a: Vec3, b: Vec3, t: Float): Vec3 =
  Vec3(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t))

fun wrapAngleDeg(angle: Float): Float {
  var a = angle % 360f
  if (a > 180f) a -= 360f
  if (a < -180f) a += 360f
  return a
}

fun lerpAngleDeg(current: Float, target: Float, t: Float): Float {
  val diff = wrapAngleDeg(target - current)
  return wrapAngleDeg(current + diff * clamp(t, 0f, 1f))
}
