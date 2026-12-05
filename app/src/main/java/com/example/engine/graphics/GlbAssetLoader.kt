package com.example.engine.graphics

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Native glTF 2.0 binary (.glb) asset loader for REDGOV / GhostCity.
 *
 * Developers can place custom 3D models into:
 *   app/src/main/assets/models/ghostcity_plaza.glb
 *   app/src/main/assets/models/protagonist.glb
 *   app/src/main/assets/models/car_sedan.glb
 *
 * If an asset is present, this loader parses the glTF JSON + BIN chunks (magic 0x46546C67),
 * extracts POSITION, NORMAL, TEXCOORD_0, and INDICES buffers, and uploads them directly
 * to an OpenGL ES 3.2 VAO/VBO. Otherwise, GhostCity seamlessly renders its built-in
 * procedural 3D meshes.
 */
object GlbAssetLoader {
  private const val TAG = "GlbAssetLoader"
  private const val GLB_MAGIC = 0x46546C67 // "glTF"
  private const val CHUNK_JSON = 0x4E4F534A // "JSON"
  private const val CHUNK_BIN = 0x004E4942  // "BIN\0"

  data class LoadedGlbMesh(
    val mesh: GpuMesh,
    val baseColor: FloatArray,
  )

  fun tryLoadFromAssets(context: Context, assetPath: String): LoadedGlbMesh? {
    return try {
      context.assets.open(assetPath).use { stream ->
        parseGlb(stream)
      }
    } catch (_: Exception) {
      // Expected when user has not overridden procedural mesh with a custom .glb file
      null
    }
  }

  fun parseGlb(input: InputStream): LoadedGlbMesh? {
    val bytes = input.readBytes()
    if (bytes.size < 20) return null
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

    val magic = buf.int
    val version = buf.int
    buf.int // total length
    if (magic != GLB_MAGIC || version != 2) {
      Log.w(TAG, "Unsupported GLB header: magic=$magic version=$version")
      return null
    }

    var jsonText: String? = null
    var binBytes: ByteArray? = null

    while (buf.remaining() >= 8) {
      val chunkLen = buf.int
      val chunkType = buf.int
      if (chunkLen < 0 || chunkLen > buf.remaining()) break
      val chunkData = ByteArray(chunkLen)
      buf.get(chunkData)
      when (chunkType) {
        CHUNK_JSON -> jsonText = String(chunkData, Charsets.UTF_8)
        CHUNK_BIN -> binBytes = chunkData
      }
    }

    if (jsonText == null || binBytes == null) return null
    val root = JSONObject(jsonText)
    val meshes = root.optJSONArray("meshes") ?: return null
    if (meshes.length() == 0) return null

    val primitive = meshes.getJSONObject(0).getJSONArray("primitives").getJSONObject(0)
    val attributes = primitive.getJSONObject("attributes")
    val posAccIdx = attributes.getInt("POSITION")
    val normAccIdx = attributes.optInt("NORMAL", -1)
    val uvAccIdx = attributes.optInt("TEXCOORD_0", -1)
    val idxAccIdx = primitive.optInt("indices", -1)

    val accessors = root.getJSONArray("accessors")
    val bufferViews = root.getJSONArray("bufferViews")
    val binBuf = ByteBuffer.wrap(binBytes).order(ByteOrder.LITTLE_ENDIAN)

    val positions = readVec3Accessor(accessors.getJSONObject(posAccIdx), bufferViews, binBuf)
    val vertexCount = positions.size / 3
    val normals = if (normAccIdx >= 0) {
      readVec3Accessor(accessors.getJSONObject(normAccIdx), bufferViews, binBuf)
    } else {
      FloatArray(vertexCount * 3).also { arr ->
        for (i in 0 until vertexCount) arr[i * 3 + 1] = 1f
      }
    }
    val uvs = if (uvAccIdx >= 0) {
      readVec2Accessor(accessors.getJSONObject(uvAccIdx), bufferViews, binBuf)
    } else {
      FloatArray(vertexCount * 2)
    }

    val interleaved = FloatArray(vertexCount * 8)
    for (i in 0 until vertexCount) {
      val dst = i * 8
      interleaved[dst] = positions[i * 3]
      interleaved[dst + 1] = positions[i * 3 + 1]
      interleaved[dst + 2] = positions[i * 3 + 2]
      interleaved[dst + 3] = normals[i * 3]
      interleaved[dst + 4] = normals[i * 3 + 1]
      interleaved[dst + 5] = normals[i * 3 + 2]
      interleaved[dst + 6] = uvs[i * 2]
      interleaved[dst + 7] = uvs[i * 2 + 1]
    }

    val indices = if (idxAccIdx >= 0) {
      readIndicesAccessor(accessors.getJSONObject(idxAccIdx), bufferViews, binBuf)
    } else {
      IntArray(vertexCount) { it }
    }

    val baseColor = floatArrayOf(0.85f, 0.85f, 0.85f)
    val matIdx = primitive.optInt("material", -1)
    if (matIdx >= 0) {
      val materials = root.optJSONArray("materials")
      val pbr = materials?.optJSONObject(matIdx)?.optJSONObject("pbrMetallicRoughness")
      val factor = pbr?.optJSONArray("baseColorFactor")
      if (factor != null && factor.length() >= 3) {
        baseColor[0] = factor.getDouble(0).toFloat()
        baseColor[1] = factor.getDouble(1).toFloat()
        baseColor[2] = factor.getDouble(2).toFloat()
      }
    }

    return LoadedGlbMesh(GpuMesh.upload(interleaved, indices), baseColor)
  }

  private fun readVec3Accessor(acc: JSONObject, views: org.json.JSONArray, bin: ByteBuffer): FloatArray {
    val count = acc.getInt("count")
    val bv = views.getJSONObject(acc.getInt("bufferView"))
    val baseOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
    val stride = bv.optInt("byteStride", 12).coerceAtLeast(12)
    val out = FloatArray(count * 3)
    for (i in 0 until count) {
      val pos = baseOffset + i * stride
      out[i * 3] = bin.getFloat(pos)
      out[i * 3 + 1] = bin.getFloat(pos + 4)
      out[i * 3 + 2] = bin.getFloat(pos + 8)
    }
    return out
  }

  private fun readVec2Accessor(acc: JSONObject, views: org.json.JSONArray, bin: ByteBuffer): FloatArray {
    val count = acc.getInt("count")
    val bv = views.getJSONObject(acc.getInt("bufferView"))
    val baseOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
    val stride = bv.optInt("byteStride", 8).coerceAtLeast(8)
    val out = FloatArray(count * 2)
    for (i in 0 until count) {
      val pos = baseOffset + i * stride
      out[i * 2] = bin.getFloat(pos)
      out[i * 2 + 1] = bin.getFloat(pos + 4)
    }
    return out
  }

  private fun readIndicesAccessor(acc: JSONObject, views: org.json.JSONArray, bin: ByteBuffer): IntArray {
    val count = acc.getInt("count")
    val compType = acc.getInt("componentType")
    val bv = views.getJSONObject(acc.getInt("bufferView"))
    val baseOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
    val out = IntArray(count)
    when (compType) {
      5121 -> for (i in 0 until count) out[i] = bin.get(baseOffset + i).toInt() and 0xFF
      5123 -> for (i in 0 until count) out[i] = bin.getShort(baseOffset + i * 2).toInt() and 0xFFFF
      else -> for (i in 0 until count) out[i] = bin.getInt(baseOffset + i * 4)
    }
    return out
  }
}
