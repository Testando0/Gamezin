package com.example.engine.graphics

import android.content.Context
import android.util.Base64
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.InflaterInputStream

/**
 * Loader for REDGOV .rgm models (offline-converted CC0 packs, see
 * tools/convert_models.py). Format, little-endian:
 *   magic 'RGM1' | u32 vertexCount | u32 indexCount | 6 x f32 bounds
 *   vertexCount * 13 f32 [pos3, normal3, uv2, color3, matKind, emissive]
 *   indexCount * u32
 * Any failure returns null so a bad/missing model never crashes the world.
 */
object RgmModelLoader {
  private const val TAG = "RgmModelLoader"
  private const val HEADER_BYTES = 4 + 4 + 4 + 6 * 4
  const val FLOATS_PER_VERTEX = 13

  class RgmModel(
    val vertices: FloatArray,
    val indices: IntArray,
    /** minX, minY, minZ, maxX, maxY, maxZ in model space (meters). */
    val bounds: FloatArray,
  ) {
    val vertexCount: Int get() = vertices.size / FLOATS_PER_VERTEX
  }

  fun load(context: Context, assetName: String): RgmModel? {
    return try {
      // Models ship as zlib+base64 text (.rgm.b64) so they can live in git.
      val encoded = context.assets.open("models/$assetName.b64").use { it.readBytes() }
      val compressed = Base64.decode(encoded, Base64.DEFAULT)
      val bytes = InflaterInputStream(compressed.inputStream()).use { it.readBytes() }
      parse(bytes)
    } catch (e: Exception) {
      Log.w(TAG, "Falha ao carregar modelo $assetName: ${e.message}")
      null
    }
  }

  fun parse(bytes: ByteArray): RgmModel? {
    if (bytes.size < HEADER_BYTES) return null
    if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'G'.code.toByte() ||
      bytes[2] != 'M'.code.toByte() || bytes[3] != '1'.code.toByte()
    ) {
      return null
    }
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    buf.position(4)
    val vertexCount = buf.int
    val indexCount = buf.int
    if (vertexCount <= 0 || indexCount <= 0) return null
    val expected = HEADER_BYTES + vertexCount * FLOATS_PER_VERTEX * 4 + indexCount * 4
    if (bytes.size < expected) return null
    val bounds = FloatArray(6) { buf.float }
    val vertices = FloatArray(vertexCount * FLOATS_PER_VERTEX)
    buf.asFloatBuffer().get(vertices)
    buf.position(HEADER_BYTES + vertexCount * FLOATS_PER_VERTEX * 4)
    val indices = IntArray(indexCount)
    buf.asIntBuffer().get(indices)
    return RgmModel(vertices, indices, bounds)
  }
}

/** One baked chunk of placed .rgm models (a city or a highway stretch). */
class ModelChunk(
  val mesh: GpuMesh,
  val centerX: Float,
  val centerZ: Float,
  val radius: Float,
  /** Centro Y e raio 3D reais (vertices) para o frustum culling. */
  val centerY: Float,
  val radius3d: Float,
)

/**
 * Bakes declarative model placements into per-chunk GPU meshes with
 * distance culling. Placements use yaw multiples of 90 degrees so the
 * AABB colliders registered by the world stay exact.
 */
object ModelChunkBuilder {

  fun build(
    context: Context,
    placements: List<com.example.game.world.ModelPlacement>,
  ): List<ModelChunk> {
    val cache = HashMap<String, RgmModelLoader.RgmModel?>()
    val chunks = ArrayList<ModelChunk>()
    for ((_, group) in placements.groupBy { it.chunk }) {
      var totalVerts = 0
      var totalIndices = 0
      val loaded = ArrayList<Pair<com.example.game.world.ModelPlacement, RgmModelLoader.RgmModel>>()
      for (p in group) {
        val model = cache.getOrPut(p.model) { RgmModelLoader.load(context, p.model) }
        if (model == null) continue
        loaded += p to model
        totalVerts += model.vertexCount
        totalIndices += model.indices.size
      }
      if (loaded.isEmpty()) continue

      val verts = FloatArray(totalVerts * RgmModelLoader.FLOATS_PER_VERTEX)
      val indices = IntArray(totalIndices)
      var vCursor = 0
      var iCursor = 0
      var vertBase = 0
      var minX = Float.MAX_VALUE
      var maxX = -Float.MAX_VALUE
      var minY = Float.MAX_VALUE
      var maxY = -Float.MAX_VALUE
      var minZ = Float.MAX_VALUE
      var maxZ = -Float.MAX_VALUE

      for ((p, model) in loaded) {
        val rad = p.yawDeg * (Math.PI.toFloat() / 180f)
        val c = kotlin.math.cos(rad)
        val s = kotlin.math.sin(rad)
        val src = model.vertices
        var i = 0
        while (i < src.size) {
          val lx = src[i] * p.scale
          val ly = src[i + 1] * p.scale
          val lz = src[i + 2] * p.scale
          val nx = src[i + 3]
          val ny = src[i + 4]
          val nz = src[i + 5]
          val wx = p.x + lx * c + lz * s
          val wz = p.z - lx * s + lz * c
          val wy = ly + p.y
          verts[vCursor++] = wx
          verts[vCursor++] = wy
          verts[vCursor++] = wz
          verts[vCursor++] = nx * c + nz * s
          verts[vCursor++] = ny
          verts[vCursor++] = -nx * s + nz * c
          // uv, color, matKind, emissive copy verbatim
          for (k in 6 until RgmModelLoader.FLOATS_PER_VERTEX) {
            verts[vCursor++] = src[i + k]
          }
          if (wx < minX) minX = wx
          if (wx > maxX) maxX = wx
          if (wy < minY) minY = wy
          if (wy > maxY) maxY = wy
          if (wz < minZ) minZ = wz
          if (wz > maxZ) maxZ = wz
          i += RgmModelLoader.FLOATS_PER_VERTEX
        }
        for (idx in model.indices) {
          indices[iCursor++] = vertBase + idx
        }
        vertBase += model.vertexCount
      }

      val centerX = (minX + maxX) * 0.5f
      val centerY = (minY + maxY) * 0.5f
      val centerZ = (minZ + maxZ) * 0.5f
      val radius = kotlin.math.sqrt(
        (maxX - centerX) * (maxX - centerX) + (maxZ - centerZ) * (maxZ - centerZ),
      )
      val radius3d = kotlin.math.sqrt(
        (maxX - centerX) * (maxX - centerX) +
          (maxY - centerY) * (maxY - centerY) +
          (maxZ - centerZ) * (maxZ - centerZ),
      )
      chunks += ModelChunk(GpuMesh.uploadBatched(verts, indices), centerX, centerZ, radius, centerY, radius3d)
    }
    return chunks
  }
}
