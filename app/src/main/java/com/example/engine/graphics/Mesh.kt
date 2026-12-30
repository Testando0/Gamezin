package com.example.engine.graphics

import android.opengl.GLES32
import com.example.game.model.MaterialKind
import com.example.game.world.GhostCityWorld
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class GpuMesh(
  val vaoId: Int,
  val vboId: Int,
  val eboId: Int,
  val indexCount: Int,
) {
  fun draw() {
    GLES32.glBindVertexArray(vaoId)
    GLES32.glDrawElements(GLES32.GL_TRIANGLES, indexCount, GLES32.GL_UNSIGNED_INT, 0)
    GLES32.glBindVertexArray(0)
  }

  fun dispose() {
    GLES32.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
    GLES32.glDeleteBuffers(1, intArrayOf(vboId, eboId), 0)
  }

  companion object {
    /**
     * Standard interleaved vertex layout: [px, py, pz, nx, ny, nz, u, v] (8 floats per vertex).
     */
    fun upload(vertices: FloatArray, indices: IntArray): GpuMesh {
      val vaos = IntArray(1)
      val vbos = IntArray(1)
      val ebos = IntArray(1)
      GLES32.glGenVertexArrays(1, vaos, 0)
      GLES32.glGenBuffers(1, vbos, 0)
      GLES32.glGenBuffers(1, ebos, 0)

      val vBuf = ByteBuffer.allocateDirect(vertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply { put(vertices); position(0) }

      val iBuf = ByteBuffer.allocateDirect(indices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asIntBuffer()
        .apply { put(indices); position(0) }

      GLES32.glBindVertexArray(vaos[0])

      GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, vbos[0])
      GLES32.glBufferData(GLES32.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES32.GL_STATIC_DRAW)

      GLES32.glBindBuffer(GLES32.GL_ELEMENT_ARRAY_BUFFER, ebos[0])
      GLES32.glBufferData(GLES32.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES32.GL_STATIC_DRAW)

      val stride = 8 * 4
      GLES32.glEnableVertexAttribArray(0)
      GLES32.glVertexAttribPointer(0, 3, GLES32.GL_FLOAT, false, stride, 0)

      GLES32.glEnableVertexAttribArray(1)
      GLES32.glVertexAttribPointer(1, 3, GLES32.GL_FLOAT, false, stride, 3 * 4)

      GLES32.glEnableVertexAttribArray(2)
      GLES32.glVertexAttribPointer(2, 2, GLES32.GL_FLOAT, false, stride, 6 * 4)

      GLES32.glBindVertexArray(0)
      return GpuMesh(vaos[0], vbos[0], ebos[0], indices.size)
    }

    /**
     * Batched static world layout: [px, py, pz, nx, ny, nz, u, v, r, g, b, matKind, emissive] (13 floats/vertex).
     */
    fun uploadBatched(vertices: FloatArray, indices: IntArray): GpuMesh {
      val vaos = IntArray(1)
      val vbos = IntArray(1)
      val ebos = IntArray(1)
      GLES32.glGenVertexArrays(1, vaos, 0)
      GLES32.glGenBuffers(1, vbos, 0)
      GLES32.glGenBuffers(1, ebos, 0)

      val vBuf = ByteBuffer.allocateDirect(vertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply { put(vertices); position(0) }

      val iBuf = ByteBuffer.allocateDirect(indices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asIntBuffer()
        .apply { put(indices); position(0) }

      GLES32.glBindVertexArray(vaos[0])

      GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, vbos[0])
      GLES32.glBufferData(GLES32.GL_ARRAY_BUFFER, vertices.size * 4, vBuf, GLES32.GL_STATIC_DRAW)

      GLES32.glBindBuffer(GLES32.GL_ELEMENT_ARRAY_BUFFER, ebos[0])
      GLES32.glBufferData(GLES32.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES32.GL_STATIC_DRAW)

      val stride = 13 * 4
      GLES32.glEnableVertexAttribArray(0)
      GLES32.glVertexAttribPointer(0, 3, GLES32.GL_FLOAT, false, stride, 0)

      GLES32.glEnableVertexAttribArray(1)
      GLES32.glVertexAttribPointer(1, 3, GLES32.GL_FLOAT, false, stride, 3 * 4)

      GLES32.glEnableVertexAttribArray(2)
      GLES32.glVertexAttribPointer(2, 2, GLES32.GL_FLOAT, false, stride, 6 * 4)

      GLES32.glEnableVertexAttribArray(3)
      GLES32.glVertexAttribPointer(3, 3, GLES32.GL_FLOAT, false, stride, 8 * 4)

      GLES32.glEnableVertexAttribArray(4)
      GLES32.glVertexAttribPointer(4, 2, GLES32.GL_FLOAT, false, stride, 11 * 4)

      GLES32.glBindVertexArray(0)
      return GpuMesh(vaos[0], vbos[0], ebos[0], indices.size)
    }
  }
}

/**
 * Bakes static Redland architecture into GPU chunks of 64m so the renderer
 * can frustum/distance-cull whole blocks behind the camera (invisible cut,
 * biggest LEVE win) instead of drawing the whole city every frame.
 */
class StaticChunk(
  val mesh: GpuMesh,
  val centerX: Float, val centerY: Float, val centerZ: Float,
  val radius: Float,
)
object StaticWorldBatchBuilder {
  private val unitCubeVerts = floatArrayOf(
    // Front (+Z)
    -0.5f, -0.5f,  0.5f, 0f, 0f, 1f, 0f, 0f,
     0.5f, -0.5f,  0.5f, 0f, 0f, 1f, 1f, 0f,
     0.5f,  0.5f,  0.5f, 0f, 0f, 1f, 1f, 1f,
    -0.5f,  0.5f,  0.5f, 0f, 0f, 1f, 0f, 1f,
    // Back (-Z)
     0.5f, -0.5f, -0.5f, 0f, 0f, -1f, 0f, 0f,
    -0.5f, -0.5f, -0.5f, 0f, 0f, -1f, 1f, 0f,
    -0.5f,  0.5f, -0.5f, 0f, 0f, -1f, 1f, 1f,
     0.5f,  0.5f, -0.5f, 0f, 0f, -1f, 0f, 1f,
    // Left (-X)
    -0.5f, -0.5f, -0.5f, -1f, 0f, 0f, 0f, 0f,
    -0.5f, -0.5f,  0.5f, -1f, 0f, 0f, 1f, 0f,
    -0.5f,  0.5f,  0.5f, -1f, 0f, 0f, 1f, 1f,
    -0.5f,  0.5f, -0.5f, -1f, 0f, 0f, 0f, 1f,
    // Right (+X)
     0.5f, -0.5f,  0.5f, 1f, 0f, 0f, 0f, 0f,
     0.5f, -0.5f, -0.5f, 1f, 0f, 0f, 1f, 0f,
     0.5f,  0.5f, -0.5f, 1f, 0f, 0f, 1f, 1f,
     0.5f,  0.5f,  0.5f, 1f, 0f, 0f, 0f, 1f,
    // Top (+Y)
    -0.5f,  0.5f,  0.5f, 0f, 1f, 0f, 0f, 0f,
     0.5f,  0.5f,  0.5f, 0f, 1f, 0f, 1f, 0f,
     0.5f,  0.5f, -0.5f, 0f, 1f, 0f, 1f, 1f,
    -0.5f,  0.5f, -0.5f, 0f, 1f, 0f, 0f, 1f,
    // Bottom (-Y)
    -0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0f, 0f,
     0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 1f, 0f,
     0.5f, -0.5f,  0.5f, 0f, -1f, 0f, 1f, 1f,
    -0.5f, -0.5f,  0.5f, 0f, -1f, 0f, 0f, 1f,
  )

  private data class BoxSpec(
    val tx: Float, val ty: Float, val tz: Float,
    val sx: Float, val sy: Float, val sz: Float,
    val r: Float, val g: Float, val b: Float,
    val mat: MaterialKind, val emissive: Float, val yawDeg: Float,
  )

  fun build(world: GhostCityWorld): List<StaticChunk> {
    val boxes = ArrayList<BoxSpec>()
    fun appendBox(
      tx: Float, ty: Float, tz: Float,
      sx: Float, sy: Float, sz: Float,
      r: Float, g: Float, b: Float,
      mat: MaterialKind,
      emissive: Float = 0f,
      yawDeg: Float = 0f,
    ) { boxes.add(BoxSpec(tx, ty, tz, sx, sy, sz, r, g, b, mat, emissive, yawDeg)) }

    for (box in world.staticBoxes) {
      appendBox(
        box.x, box.y, box.z,
        box.sx, box.sy, box.sz,
        box.color[0], box.color[1], box.color[2],
        box.material, box.emissiveStrength, box.yawDeg,
      )
    }

    for (t in world.treePositions) {
      appendBox(t.x, 0.22f, t.z, 1.15f, 0.22f, 1.15f, 0.72f, 0.72f, 0.74f, MaterialKind.PLAZA_TILE)
      appendBox(t.x, 1.25f, t.z, 0.38f, 2.3f, 0.38f, 0.42f, 0.25f, 0.15f, MaterialKind.WOOD_BARK)
      appendBox(t.x, 2.95f, t.z, 2.45f, 1.85f, 2.45f, 0.22f, 0.58f, 0.23f, MaterialKind.GRASS_FOLIAGE)
      appendBox(t.x + 0.48f, 2.75f, t.z + 0.32f, 1.45f, 1.35f, 1.45f, 0.30f, 0.68f, 0.28f, MaterialKind.GRASS_FOLIAGE)
      appendBox(t.x - 0.18f, 3.95f, t.z - 0.12f, 1.45f, 1.05f, 1.45f, 0.28f, 0.66f, 0.26f, MaterialKind.GRASS_FOLIAGE)
    }

    for (p in world.flowerPlanterPositions) {
      appendBox(p.x, 0.78f, p.z, 3.05f, 0.22f, 1.02f, 0.22f, 0.54f, 0.22f, MaterialKind.GRASS_FOLIAGE)
      for (f in -2..2) {
        val (fr, fg, fb) = when (kotlin.math.abs(f)) {
          2 -> Triple(1.00f, 0.45f, 0.74f)
          1 -> Triple(0.98f, 0.96f, 0.98f)
          else -> Triple(0.98f, 0.80f, 0.26f)
        }
        appendBox(
          p.x + f * 0.56f, 0.98f, p.z + (if (f % 2 == 0) 0.12f else -0.12f),
          0.26f, 0.22f, 0.26f,
          fr, fg, fb,
          MaterialKind.MATTE_PLASTER,
        )
      }
    }

    for (l in world.lampPositions) {
      appendBox(l.x, 0.30f, l.z, 0.42f, 0.42f, 0.42f, 0.16f, 0.18f, 0.22f, MaterialKind.CAR_METALLIC)
      appendBox(l.x, 2.25f, l.z, 0.15f, 3.9f, 0.15f, 0.18f, 0.20f, 0.24f, MaterialKind.CAR_METALLIC)
      appendBox(l.x, 4.30f, l.z, 0.42f, 0.48f, 0.42f, 1.00f, 0.93f, 0.72f, MaterialKind.EMISSIVE_NEON, 0.88f)
      appendBox(l.x, 4.60f, l.z, 0.56f, 0.12f, 0.56f, 0.14f, 0.16f, 0.20f, MaterialKind.CAR_METALLIC)
    }

    // Agrupa em celulas de 64m; caixa grande (chao/rua) entra na celula do
    // centro e o raio conservador da esfera garante que nunca some da tela.
    val cell = 64f
    val groups = boxes.groupBy {
      Pair(kotlin.math.floor(it.tx / cell).toInt(), kotlin.math.floor(it.tz / cell).toInt())
    }
    return groups.values.map { group ->
      val verts = FloatArray(group.size * 24 * 13)
      val indices = IntArray(group.size * 36)
      var vCursor = 0
      var iCursor = 0
      var vertBase = 0
      var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
      var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
      for (box in group) {
        val rad = box.yawDeg * (PI.toFloat() / 180f)
        val c = cos(rad)
        val s = sin(rad)
        val matF = box.mat.shaderId.toFloat()
        for (v in 0 until 24) {
          val o = v * 8
          val lx = unitCubeVerts[o] * box.sx
          val ly = unitCubeVerts[o + 1] * box.sy
          val lz = unitCubeVerts[o + 2] * box.sz
          val nx = unitCubeVerts[o + 3]
          val ny = unitCubeVerts[o + 4]
          val nz = unitCubeVerts[o + 5]
          val px = box.tx + lx * c + lz * s
          val py = box.ty + ly
          val pz = box.tz - lx * s + lz * c
          if (px < minX) minX = px; if (px > maxX) maxX = px
          if (py < minY) minY = py; if (py > maxY) maxY = py
          if (pz < minZ) minZ = pz; if (pz > maxZ) maxZ = pz
          verts[vCursor++] = px
          verts[vCursor++] = py
          verts[vCursor++] = pz
          verts[vCursor++] = nx * c + nz * s
          verts[vCursor++] = ny
          verts[vCursor++] = -nx * s + nz * c
          verts[vCursor++] = unitCubeVerts[o + 6]
          verts[vCursor++] = unitCubeVerts[o + 7]
          verts[vCursor++] = box.r
          verts[vCursor++] = box.g
          verts[vCursor++] = box.b
          verts[vCursor++] = matF
          verts[vCursor++] = box.emissive
        }
        for (face in 0 until 6) {
          val fb = vertBase + face * 4
          indices[iCursor++] = fb
          indices[iCursor++] = fb + 1
          indices[iCursor++] = fb + 2
          indices[iCursor++] = fb
          indices[iCursor++] = fb + 2
          indices[iCursor++] = fb + 3
        }
        vertBase += 24
      }
      val cx = (minX + maxX) * 0.5f
      val cy = (minY + maxY) * 0.5f
      val cz = (minZ + maxZ) * 0.5f
      val radius = sqrt(
        (maxX - cx) * (maxX - cx) + (maxY - cy) * (maxY - cy) + (maxZ - cz) * (maxZ - cz)
      )
      StaticChunk(GpuMesh.uploadBatched(verts, indices), cx, cy, cz, radius)
    }
  }
}

object ProceduralMeshFactory {

  fun createUnitCube(): GpuMesh {
    val v = floatArrayOf(
      -0.5f, -0.5f,  0.5f, 0f, 0f, 1f, 0f, 0f,
       0.5f, -0.5f,  0.5f, 0f, 0f, 1f, 1f, 0f,
       0.5f,  0.5f,  0.5f, 0f, 0f, 1f, 1f, 1f,
      -0.5f,  0.5f,  0.5f, 0f, 0f, 1f, 0f, 1f,

       0.5f, -0.5f, -0.5f, 0f, 0f, -1f, 0f, 0f,
      -0.5f, -0.5f, -0.5f, 0f, 0f, -1f, 1f, 0f,
      -0.5f,  0.5f, -0.5f, 0f, 0f, -1f, 1f, 1f,
       0.5f,  0.5f, -0.5f, 0f, 0f, -1f, 0f, 1f,

      -0.5f, -0.5f, -0.5f, -1f, 0f, 0f, 0f, 0f,
      -0.5f, -0.5f,  0.5f, -1f, 0f, 0f, 1f, 0f,
      -0.5f,  0.5f,  0.5f, -1f, 0f, 0f, 1f, 1f,
      -0.5f,  0.5f, -0.5f, -1f, 0f, 0f, 0f, 1f,

       0.5f, -0.5f,  0.5f, 1f, 0f, 0f, 0f, 0f,
       0.5f, -0.5f, -0.5f, 1f, 0f, 0f, 1f, 0f,
       0.5f,  0.5f, -0.5f, 1f, 0f, 0f, 1f, 1f,
       0.5f,  0.5f,  0.5f, 1f, 0f, 0f, 0f, 1f,

      -0.5f,  0.5f,  0.5f, 0f, 1f, 0f, 0f, 0f,
       0.5f,  0.5f,  0.5f, 0f, 1f, 0f, 1f, 0f,
       0.5f,  0.5f, -0.5f, 0f, 1f, 0f, 1f, 1f,
      -0.5f,  0.5f, -0.5f, 0f, 1f, 0f, 0f, 1f,

      -0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0f, 0f,
       0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 1f, 0f,
       0.5f, -0.5f,  0.5f, 0f, -1f, 0f, 1f, 1f,
      -0.5f, -0.5f,  0.5f, 0f, -1f, 0f, 0f, 1f,
    )
    val idx = IntArray(36)
    for (face in 0 until 6) {
      val base = face * 4
      val o = face * 6
      idx[o] = base; idx[o + 1] = base + 1; idx[o + 2] = base + 2
      idx[o + 3] = base; idx[o + 4] = base + 2; idx[o + 5] = base + 3
    }
    return GpuMesh.upload(v, idx)
  }

  fun createQuadXZ(): GpuMesh {
    val v = floatArrayOf(
      -0.5f, 0f, -0.5f, 0f, 1f, 0f, 0f, 0f,
       0.5f, 0f, -0.5f, 0f, 1f, 0f, 1f, 0f,
       0.5f, 0f,  0.5f, 0f, 1f, 0f, 1f, 1f,
      -0.5f, 0f,  0.5f, 0f, 1f, 0f, 0f, 1f,
    )
    val idx = intArrayOf(0, 2, 1, 0, 3, 2)
    return GpuMesh.upload(v, idx)
  }

  fun createSphere(stacks: Int = 8, slices: Int = 12): GpuMesh {
    val verts = ArrayList<Float>()
    val indices = ArrayList<Int>()
    for (i in 0..stacks) {
      val phi = PI.toFloat() * i / stacks
      val y = cos(phi) * 0.5f
      val r = sin(phi) * 0.5f
      for (j in 0..slices) {
        val theta = 2f * PI.toFloat() * j / slices
        val x = r * cos(theta)
        val z = r * sin(theta)
        val nx = cos(theta) * sin(phi)
        val ny = cos(phi)
        val nz = sin(theta) * sin(phi)
        verts.add(x); verts.add(y); verts.add(z)
        verts.add(nx); verts.add(ny); verts.add(nz)
        verts.add(j.toFloat() / slices); verts.add(i.toFloat() / stacks)
      }
    }
    val stride = slices + 1
    for (i in 0 until stacks) {
      for (j in 0 until slices) {
        val a = i * stride + j
        val b = a + stride
        indices.add(a); indices.add(b); indices.add(a + 1)
        indices.add(b); indices.add(b + 1); indices.add(a + 1)
      }
    }
    return GpuMesh.upload(verts.toFloatArray(), indices.toIntArray())
  }

  fun createCylinder(segments: Int = 12): GpuMesh {
    val verts = ArrayList<Float>()
    val indices = ArrayList<Int>()

    for (i in 0..segments) {
      val a = 2f * PI.toFloat() * i / segments
      val nx = cos(a); val nz = sin(a)
      val x = nx * 0.5f; val z = nz * 0.5f
      verts.add(x); verts.add(0.5f); verts.add(z); verts.add(nx); verts.add(0f); verts.add(nz); verts.add(i.toFloat() / segments); verts.add(1f)
      verts.add(x); verts.add(-0.5f); verts.add(z); verts.add(nx); verts.add(0f); verts.add(nz); verts.add(i.toFloat() / segments); verts.add(0f)
    }
    for (i in 0 until segments) {
      val b = i * 2
      indices.add(b); indices.add(b + 2); indices.add(b + 1)
      indices.add(b + 1); indices.add(b + 2); indices.add(b + 3)
    }

    val topCenter = verts.size / 8
    verts.add(0f); verts.add(0.5f); verts.add(0f); verts.add(0f); verts.add(1f); verts.add(0f); verts.add(0.5f); verts.add(0.5f)
    for (i in 0..segments) {
      val a = 2f * PI.toFloat() * i / segments
      verts.add(cos(a) * 0.5f); verts.add(0.5f); verts.add(sin(a) * 0.5f)
      verts.add(0f); verts.add(1f); verts.add(0f); verts.add(0.5f); verts.add(0.5f)
    }
    for (i in 0 until segments) {
      indices.add(topCenter); indices.add(topCenter + 1 + i + 1); indices.add(topCenter + 1 + i)
    }

    val botCenter = verts.size / 8
    verts.add(0f); verts.add(-0.5f); verts.add(0f); verts.add(0f); verts.add(-1f); verts.add(0f); verts.add(0.5f); verts.add(0.5f)
    for (i in 0..segments) {
      val a = 2f * PI.toFloat() * i / segments
      verts.add(cos(a) * 0.5f); verts.add(-0.5f); verts.add(sin(a) * 0.5f)
      verts.add(0f); verts.add(-1f); verts.add(0f); verts.add(0.5f); verts.add(0.5f)
    }
    for (i in 0 until segments) {
      indices.add(botCenter); indices.add(botCenter + 1 + i); indices.add(botCenter + 1 + i + 1)
    }

    return GpuMesh.upload(verts.toFloatArray(), indices.toIntArray())
  }

  fun createSculptedHeart(steps: Int = 28): GpuMesh {
    val verts = ArrayList<Float>()
    val indices = ArrayList<Int>()
    val rings = 6

    val outlineX = FloatArray(steps + 1)
    val outlineY = FloatArray(steps + 1)
    for (i in 0..steps) {
      val t = 2f * PI.toFloat() * i / steps
      val x = 16f * sin(t).pow(3)
      val y = 13f * cos(t) - 5f * cos(2f * t) - 2f * cos(3f * t) - cos(4f * t)
      outlineX[i] = x / 17f
      outlineY[i] = (y + 2f) / 17f
    }

    for (r in 0..rings) {
      val zFrac = -1f + 2f * r / rings
      val profile = sqrt(maxOf(0f, 1f - zFrac * zFrac))
      val zDepth = zFrac * 0.36f
      for (i in 0..steps) {
        val px = outlineX[i] * profile
        val py = outlineY[i] * profile
        val len = sqrt(px * px + py * py + zDepth * zDepth).coerceAtLeast(1e-4f)
        verts.add(px); verts.add(py); verts.add(zDepth)
        verts.add(px / len); verts.add(py / len); verts.add(zDepth / len)
        verts.add(i.toFloat() / steps); verts.add(r.toFloat() / rings)
      }
    }

    val stride = steps + 1
    for (r in 0 until rings) {
      for (i in 0 until steps) {
        val a = r * stride + i
        val b = a + stride
        indices.add(a); indices.add(a + 1); indices.add(b)
        indices.add(b); indices.add(a + 1); indices.add(b + 1)
      }
    }
    return GpuMesh.upload(verts.toFloatArray(), indices.toIntArray())
  }

  fun createTorusRing(majorR: Float = 0.5f, minorR: Float = 0.035f, majorSeg: Int = 22, minorSeg: Int = 6): GpuMesh {
    val verts = ArrayList<Float>()
    val indices = ArrayList<Int>()
    for (i in 0..majorSeg) {
      val u = 2f * PI.toFloat() * i / majorSeg
      val cu = cos(u); val su = sin(u)
      for (j in 0..minorSeg) {
        val v = 2f * PI.toFloat() * j / minorSeg
        val cv = cos(v); val sv = sin(v)
        val r = majorR + minorR * cv
        verts.add(r * cu); verts.add(r * su); verts.add(minorR * sv)
        verts.add(cv * cu); verts.add(cv * su); verts.add(sv)
        verts.add(i.toFloat() / majorSeg); verts.add(j.toFloat() / minorSeg)
      }
    }
    val stride = minorSeg + 1
    for (i in 0 until majorSeg) {
      for (j in 0 until minorSeg) {
        val a = i * stride + j
        val b = a + stride
        indices.add(a); indices.add(b); indices.add(a + 1)
        indices.add(b); indices.add(b + 1); indices.add(a + 1)
      }
    }
    return GpuMesh.upload(verts.toFloatArray(), indices.toIntArray())
  }

  fun createQuadXY(): GpuMesh {
    val verts = floatArrayOf(
      -0.5f,  0.5f, 0f, 0f, 0f, 1f, 0f, 0f,
      -0.5f, -0.5f, 0f, 0f, 0f, 1f, 0f, 1f,
       0.5f, -0.5f, 0f, 0f, 0f, 1f, 1f, 1f,
       0.5f,  0.5f, 0f, 0f, 0f, 1f, 1f, 0f,
    )
    val indices = intArrayOf(0, 1, 2, 0, 2, 3)
    return GpuMesh.upload(verts, indices)
  }
}
