package com.example.engine.graphics

import android.content.Context
import android.opengl.GLES32
import android.util.Base64
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.zip.InflaterInputStream
import kotlin.math.acos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Skinned animated character (Kenney Animated Characters, CC0), converted
 * offline by tools/convert_characters.py into
 * assets/characters/<body>.b64 (zlib+base64, RGC1 format documented there).
 *
 * One loaded [SkinnedCharacter] is the shared asset (mesh, skeleton, 5 skin
 * color sets, 10 clips). Each visible character gets an [Instance] with its
 * own pose buffers; [Instance.pose] CPU-skins into a 13-float interleaved
 * vertex array matching GpuMesh.uploadBatched ([pos3, normal3, uv2=0,
 * color3, matKind=0, emissive=0]), ready for [DynamicMesh.update] and the
 * world shader with uUseVertexColor=1.
 *
 * Character space: feet at y=0, bind height [height] (1.75 m), faces +Z
 * (left hand at +X), so Mat4.trs yaw needs no correction (yaw 0 faces +Z).
 * Clips are in-place (no root travel except crouch/death/punch/kick/shoot
 * HipsCtrl offsets); the game moves the character, the clip poses it.
 * Loopable clips: idle, walk, run, jump, shoot, punch, attack.
 * One-shot (clamp, then blend back): crouch (ends crouched; play reversed
 * to stand), death (ends lying), kick. jump is a static tucked pose with
 * no root motion: vertical movement is the game's physics.
 *
 * Any load/parse failure returns null, like RgmModelLoader.
 */
class SkinnedCharacter private constructor(
  /** Body name as loaded, e.g. "medium". */
  val name: String,
  val vertexCount: Int,
  val indexCount: Int,
  val jointCount: Int,
  /** Bind-pose height in meters (1.75). Posed height is slightly less. */
  val height: Float,
  /** minX, minY, minZ, maxX, maxY, maxZ of the bind pose, meters. */
  val bounds: FloatArray,
  val jointNames: List<String>,
  val skinNames: List<String>,
  val clipNames: List<String>,
  /** Triangle indices (sequential for current assets, but do not assume). */
  val indices: IntArray,
  private val parents: IntArray,
  private val restT: FloatArray, // jointCount * 3
  private val restR: FloatArray, // jointCount * 4, quat xyzw
  private val restS: FloatArray, // jointCount * 3
  private val inverseBind: FloatArray, // jointCount * 16, column-major
  private val hipsDeltaScale: Float,
  private val positions: FloatArray, // vertexCount * 3, bind pose
  private val normals: FloatArray, // vertexCount * 3, bind pose
  private val jointIndices: ByteArray, // vertexCount * 4, unsigned bytes
  private val weights: FloatArray, // vertexCount * 4, rows sum to 1
  private val skinColors: ByteArray, // skinCount * vertexCount * 3, unsigned
  private val clips: Array<Clip>,
) {
  private class Track(
    val joint: Int,
    val kind: Int, // 0 = rotation delta quat, 1 = translation delta meters
    val times: FloatArray, // seconds, ascending
    val values: FloatArray, // 4 or 3 floats per key
  )

  private class Clip(
    val name: String,
    val duration: Float,
    val tracks: Array<Track>,
  )

  /** Joint index of "RightHand" (27 in current assets), or -1. */
  val rightHandJoint: Int = jointNames.indexOf("RightHand")
  val leftHandJoint: Int = jointNames.indexOf("LeftHand")
  val headJoint: Int = jointNames.indexOf("Head")

  /** Ombros->maos dos dois lados (pose sentada no carro, 2.7). */
  private val armJoints: IntArray = intArrayOf(
    jointNames.indexOf("LeftShoulder"), jointNames.indexOf("LeftArm"),
    jointNames.indexOf("LeftForeArm"), jointNames.indexOf("LeftHand"),
    jointNames.indexOf("RightShoulder"), jointNames.indexOf("RightArm"),
    jointNames.indexOf("RightForeArm"), jointNames.indexOf("RightHand"),
  )
  private val chestJoints: IntArray = intArrayOf(
    jointNames.indexOf("Chest"), jointNames.indexOf("UpperChest"),
  )

  fun jointIndex(jointName: String): Int = jointNames.indexOf(jointName)

  /** Clip index for [Instance.pose], or -1 if there is no such clip. */
  fun clipIndex(clipName: String): Int = clipNames.indexOf(clipName)

  /** Duration in seconds, or 0 if the clip does not exist. */
  fun clipDuration(clipIndex: Int): Float =
    if (clipIndex in clips.indices) clips[clipIndex].duration else 0f

  fun clipDuration(clipName: String): Float = clipDuration(clipIndex(clipName))

  /** Skin color set index, or -1. Names: see [skinNames]. */
  fun skinIndex(skinName: String): Int = skinNames.indexOf(skinName)

  fun createInstance(): Instance = Instance()

  /** Dynamic VBO sized for this character. Call on the GL thread. */
  fun createDynamicMesh(): DynamicMesh = DynamicMesh(vertexCount, indices)

  /**
   * One posed copy of the character. Buffers are allocated once here;
   * pose()/poseBlend()/poseBind() allocate nothing. Not thread-safe:
   * pose and read [vertices] on the same (render) thread.
   */
  inner class Instance {
    /** Skinned vertices, 13 floats each, updated by every pose call. */
    val vertices: FloatArray = FloatArray(vertexCount * FLOATS_PER_VERTEX)

    /** Active skin color set; clamped into range on pose. */
    var skinIndex: Int = 0

    /** RGB multiplier applied to skin colors while skinning. */
    var tintR: Float = 1f
    var tintG: Float = 1f
    var tintB: Float = 1f

    private val localT = FloatArray(jointCount * 3)
    private val localR = FloatArray(jointCount * 4)
    private val localT2 = FloatArray(jointCount * 3)
    private val localR2 = FloatArray(jointCount * 4)
    private val globalMats = FloatArray(jointCount * 16)
    private val skinMats = FloatArray(jointCount * 16)
    private val scratchMat = FloatArray(16)
    private val scratchQuat = FloatArray(4)

    init {
      poseBind()
    }

    fun setTint(r: Float, g: Float, b: Float) {
      tintR = r; tintG = g; tintB = b
    }

    /** Bind (T) pose. Also the state right after createInstance(). */
    fun poseBind() {
      restT.copyInto(localT)
      restR.copyInto(localR)
      computeGlobalsAndSkin()
    }

    /**
     * Pose from a clip at [timeSec]. [loop] wraps time into the clip,
     * otherwise it clamps to [0, duration]. Invalid clip index = bind pose.
     */
    fun pose(clipIndex: Int, timeSec: Float, loop: Boolean = true) {
      if (clipIndex !in clips.indices) {
        poseBind()
        return
      }
      sampleClip(clips[clipIndex], wrapTime(clips[clipIndex], timeSec, loop), localT, localR)
      computeGlobalsAndSkin()
    }

    /** Name-based pose; returns false (bind pose) if the clip is missing. */
    fun pose(clipName: String, timeSec: Float, loop: Boolean = true): Boolean {
      val idx = clipIndex(clipName)
      pose(idx, timeSec, loop)
      return idx >= 0
    }

    /**
     * Blend two clips: result = A * (1 - [weightB]) + B * [weightB]
     * (translation lerp, rotation slerp). For idle<->walk transitions and
     * recovering from one-shot clips. Invalid clip = bind pose for that side.
     */
    fun poseBlend(
      clipA: Int, timeA: Float,
      clipB: Int, timeB: Float,
      weightB: Float,
      loop: Boolean = true,
    ) {
      sampleSide(clipA, timeA, loop, localT, localR)
      sampleSide(clipB, timeB, loop, localT2, localR2)
      val w = weightB.coerceIn(0f, 1f)
      var i = 0
      while (i < localT.size) {
        localT[i] += (localT2[i] - localT[i]) * w
        i++
      }
      var j = 0
      while (j < jointCount) {
        slerpInto(localR, j * 4, localR2, j * 4, w, localR, j * 4)
        j++
      }
      computeGlobalsAndSkin()
    }

    /**
     * 2.7.1: pose sentada no carro. Base idle->crouch 1.0 (medido no
     * asset: topo da cabeca medium 1.295 / small 1.332 acima da raiz,
     * contra 1.338/1.366 do blend 0.88 da 2.7) + bracos puxados para a
     * pose de mira (maos a frente/para baixo: motorista no volante,
     * passageiro no colo), cotovelos para dentro — nada de mao/braco
     * fora da porta. Com a escala sentada 0.85 do renderer o topo fica
     * <=1.14 acima da raiz (ver VehicleSeats).
     */
    fun poseSeated(driver: Boolean, animTime: Float) {
      val idleIdx = clipIndex("idle")
      val crouchIdx = clipIndex("crouch")
      val shootIdx = clipIndex("shoot")
      sampleSide(idleIdx, animTime, true, localT, localR)
      sampleSide(crouchIdx, 0.42f, false, localT2, localR2)
      val w = 1.0f
      var i = 0
      while (i < localT.size) {
        localT[i] += (localT2[i] - localT[i]) * w
        i++
      }
      var j = 0
      while (j < jointCount) {
        slerpInto(localR, j * 4, localR2, j * 4, w, localR, j * 4)
        j++
      }
      if (shootIdx >= 0) {
        sampleSide(shootIdx, 0.53f, false, localT2, localR2)
        val armWeight = if (driver) 0.62f else 0.38f
        for (joint in armJoints) {
          if (joint >= 0) {
            slerpInto(localR, joint * 4, localR2, joint * 4, armWeight, localR, joint * 4)
          }
        }
        for (joint in chestJoints) {
          if (joint >= 0) {
            slerpInto(localR, joint * 4, localR2, joint * 4, 0.25f, localR, joint * 4)
          }
        }
      }
      computeGlobalsAndSkin()
    }

    /**
     * Column-major 4x4 global matrix of [joint] in character space from
     * the last pose call (before the renderer's model matrix). Compose
     * with the model matrix for world-space weapon attachment.
     */
    fun jointMatrix(joint: Int, out: FloatArray, offset: Int = 0) {
      if (joint !in 0 until jointCount) {
        for (k in 0 until 16) out[offset + k] = if (k % 5 == 0) 1f else 0f
        return
      }
      globalMats.copyInto(out, offset, joint * 16, joint * 16 + 16)
    }

    /** Joint origin in character space from the last pose call. */
    fun jointPosition(joint: Int, out: FloatArray, offset: Int = 0) {
      if (joint !in 0 until jointCount) {
        out[offset] = 0f; out[offset + 1] = 0f; out[offset + 2] = 0f
        return
      }
      val m = joint * 16
      out[offset] = globalMats[m + 12]
      out[offset + 1] = globalMats[m + 13]
      out[offset + 2] = globalMats[m + 14]
    }

    fun rightHandMatrix(out: FloatArray, offset: Int = 0) =
      jointMatrix(rightHandJoint, out, offset)

    fun rightHandPosition(out: FloatArray, offset: Int = 0) =
      jointPosition(rightHandJoint, out, offset)

    // ------------------------------------------------------------ internals

    private fun wrapTime(clip: Clip, timeSec: Float, loop: Boolean): Float {
      if (clip.duration <= 0f) return 0f
      return if (loop) {
        var t = timeSec % clip.duration
        if (t < 0f) t += clip.duration
        t
      } else {
        timeSec.coerceIn(0f, clip.duration)
      }
    }

    private fun sampleSide(
      clipIndex: Int, timeSec: Float, loop: Boolean,
      outT: FloatArray, outR: FloatArray,
    ) {
      if (clipIndex !in clips.indices) {
        restT.copyInto(outT)
        restR.copyInto(outR)
        return
      }
      val clip = clips[clipIndex]
      sampleClip(clip, wrapTime(clip, timeSec, loop), outT, outR)
    }

    private fun sampleClip(clip: Clip, time: Float, outT: FloatArray, outR: FloatArray) {
      restT.copyInto(outT)
      restR.copyInto(outR)
      for (track in clip.tracks) {
        val times = track.times
        val values = track.values
        val stride = if (track.kind == 0) 4 else 3
        // Binary search: last key with times[key] <= time.
        var lo = 0
        var hi = times.size - 1
        while (lo < hi) {
          val mid = (lo + hi + 1) ushr 1
          if (times[mid] <= time) lo = mid else hi = mid - 1
        }
        val key = lo
        val frac: Float
        val next: Int
        if (key >= times.size - 1 || time <= times[0]) {
          frac = 0f
          next = key
        } else {
          next = key + 1
          val span = times[next] - times[key]
          frac = if (span > 0f) (time - times[key]) / span else 0f
        }
        if (track.kind == 0) {
          // q = qRest * qDelta(sampled)
          slerpInto(values, key * stride, values, next * stride, frac, scratchQuat, 0)
          val ro = track.joint * 4
          quatMultiply(restR, ro, scratchQuat, 0, outR, ro)
        } else {
          val to = track.joint * 3
          val ko = key * stride
          val no = next * stride
          outT[to] = restT[to] +
            (values[ko] + (values[no] - values[ko]) * frac) * hipsDeltaScale
          outT[to + 1] = restT[to + 1] +
            (values[ko + 1] + (values[no + 1] - values[ko + 1]) * frac) * hipsDeltaScale
          outT[to + 2] = restT[to + 2] +
            (values[ko + 2] + (values[no + 2] - values[ko + 2]) * frac) * hipsDeltaScale
        }
      }
    }

    private fun computeGlobalsAndSkin() {
      var j = 0
      while (j < jointCount) {
        composeLocal(j, scratchMat)
        val parent = parents[j]
        if (parent < 0) {
          scratchMat.copyInto(globalMats, j * 16)
        } else {
          multiply(globalMats, j * 16, globalMats, parent * 16, scratchMat, 0)
        }
        multiply(skinMats, j * 16, globalMats, j * 16, inverseBind, j * 16)
        j++
      }
      skinVertices()
    }

    private fun composeLocal(joint: Int, out: FloatArray) {
      val ro = joint * 4
      var x = localR[ro]; var y = localR[ro + 1]
      var z = localR[ro + 2]; var w = localR[ro + 3]
      val invLen = 1f / sqrt(x * x + y * y + z * z + w * w).coerceAtLeast(1e-9f)
      x *= invLen; y *= invLen; z *= invLen; w *= invLen
      val so = joint * 3
      // 2.7: cabeca menor (0.80) em volta do pivo do pescoco (origem do
      // joint Head). Vertices com peso dividido Neck/Head interpolam a
      // escala pelo skinning, entao nao abre costura no pescoco.
      val headScale = if (joint == headJoint) HEAD_SCALE else 1f
      val sx = restS[so] * headScale
      val sy = restS[so + 1] * headScale
      val sz = restS[so + 2] * headScale
      val r00 = 1f - 2f * (y * y + z * z)
      val r01 = 2f * (x * y - z * w)
      val r02 = 2f * (x * z + y * w)
      val r10 = 2f * (x * y + z * w)
      val r11 = 1f - 2f * (x * x + z * z)
      val r12 = 2f * (y * z - x * w)
      val r20 = 2f * (x * z - y * w)
      val r21 = 2f * (y * z + x * w)
      val r22 = 1f - 2f * (x * x + y * y)
      out[0] = r00 * sx; out[1] = r10 * sx; out[2] = r20 * sx; out[3] = 0f
      out[4] = r01 * sy; out[5] = r11 * sy; out[6] = r21 * sy; out[7] = 0f
      out[8] = r02 * sz; out[9] = r12 * sz; out[10] = r22 * sz; out[11] = 0f
      out[12] = localT[so]; out[13] = localT[so + 1]; out[14] = localT[so + 2]
      out[15] = 1f
    }

    private fun skinVertices() {
      val skin = skinIndex.coerceIn(0, (skinNames.size - 1).coerceAtLeast(0))
      val colorBase = skin * vertexCount * 3
      val tr = tintR; val tg = tintG; val tb = tintB
      var v = 0
      while (v < vertexCount) {
        val po = v * 3
        val px = positions[po]; val py = positions[po + 1]; val pz = positions[po + 2]
        val nx = normals[po]; val ny = normals[po + 1]; val nz = normals[po + 2]
        var ox = 0f; var oy = 0f; var oz = 0f
        var onx = 0f; var ony = 0f; var onz = 0f
        val jo = v * 4
        var k = 0
        while (k < 4) {
          val w = weights[jo + k]
          if (w > 0f) {
            val m = (jointIndices[jo + k].toInt() and 0xFF) * 16
            ox += w * (skinMats[m] * px + skinMats[m + 4] * py +
              skinMats[m + 8] * pz + skinMats[m + 12])
            oy += w * (skinMats[m + 1] * px + skinMats[m + 5] * py +
              skinMats[m + 9] * pz + skinMats[m + 13])
            oz += w * (skinMats[m + 2] * px + skinMats[m + 6] * py +
              skinMats[m + 10] * pz + skinMats[m + 14])
            onx += w * (skinMats[m] * nx + skinMats[m + 4] * ny + skinMats[m + 8] * nz)
            ony += w * (skinMats[m + 1] * nx + skinMats[m + 5] * ny + skinMats[m + 9] * nz)
            onz += w * (skinMats[m + 2] * nx + skinMats[m + 6] * ny + skinMats[m + 10] * nz)
          }
          k++
        }
        val invN = 1f / sqrt(onx * onx + ony * ony + onz * onz).coerceAtLeast(1e-9f)
        val o = v * FLOATS_PER_VERTEX
        vertices[o] = ox; vertices[o + 1] = oy; vertices[o + 2] = oz
        vertices[o + 3] = onx * invN; vertices[o + 4] = ony * invN
        vertices[o + 5] = onz * invN
        vertices[o + 6] = 0f; vertices[o + 7] = 0f
        vertices[o + 8] = (skinColors[colorBase + po].toInt() and 0xFF) / 255f * tr
        vertices[o + 9] = (skinColors[colorBase + po + 1].toInt() and 0xFF) / 255f * tg
        vertices[o + 10] = (skinColors[colorBase + po + 2].toInt() and 0xFF) / 255f * tb
        vertices[o + 11] = 0f; vertices[o + 12] = 0f
        v++
      }
    }
  }

  companion object {
    private const val TAG = "SkinnedCharacter"
    const val FLOATS_PER_VERTEX = 13

    /** 2.7: escala da cabeca (Kenney vem cabecudo; Redzin pediu menor). */
    const val HEAD_SCALE = 0.80f

    /** Bodies shipped in assets/characters/. */
    val BODY_NAMES: List<String> = listOf("small", "medium", "large", "feminine")

    /**
     * Load assets/characters/<body>.b64 ("small", "medium", "large" or
     * "feminine"). Returns null on any failure. Safe off the GL thread.
     */
    fun load(context: Context, body: String): SkinnedCharacter? {
      return try {
        val encoded = context.assets.open("characters/$body.b64")
          .use { it.readBytes() }
        val compressed = Base64.decode(encoded, Base64.DEFAULT)
        val bytes = InflaterInputStream(compressed.inputStream())
          .use { it.readBytes() }
        parse(bytes, body)
      } catch (e: Exception) {
        Log.w(TAG, "Falha ao carregar personagem $body: ${e.message}")
        null
      }
    }

    /** Parse decompressed RGC1 bytes. Returns null on any inconsistency. */
    fun parse(bytes: ByteArray, name: String): SkinnedCharacter? {
      return try {
        parseOrThrow(bytes, name)
      } catch (e: Exception) {
        Log.w(TAG, "Personagem $name inválido: ${e.message}")
        null
      }
    }

    private fun parseOrThrow(bytes: ByteArray, name: String): SkinnedCharacter {
      val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      require(buf.remaining() >= 52) { "arquivo curto" }
      require(
        buf.get() == 'R'.code.toByte() && buf.get() == 'G'.code.toByte() &&
          buf.get() == 'C'.code.toByte() && buf.get() == '1'.code.toByte(),
      ) { "magic inválido" }
      val version = buf.short.toInt() and 0xFFFF
      require(version == 1) { "versão $version" }
      val jointCount = buf.short.toInt() and 0xFFFF
      val vertexCount = buf.int
      val indexCount = buf.int
      val skinCount = buf.get().toInt() and 0xFF
      val clipCount = buf.get().toInt() and 0xFF
      buf.short // reserved
      require(jointCount in 1..127) { "jointCount $jointCount" }
      require(vertexCount in 1..200_000) { "vertexCount $vertexCount" }
      require(indexCount in 1..600_000) { "indexCount $indexCount" }
      require(skinCount in 1..32) { "skinCount $skinCount" }
      val height = buf.float
      val hipsDeltaScale = buf.float
      val bounds = FloatArray(6) { buf.float }

      fun readName(): String {
        val len = buf.get().toInt() and 0xFF
        val b = ByteArray(len)
        buf.get(b)
        return String(b, Charsets.UTF_8)
      }

      val jointNames = List(jointCount) { readName() }
      val parents = IntArray(jointCount) { buf.get().toInt() }
      for (j in 0 until jointCount) {
        require(parents[j] in -1 until j) { "pai inválido no joint $j" }
      }
      val restT = FloatArray(jointCount * 3)
      val restR = FloatArray(jointCount * 4)
      val restS = FloatArray(jointCount * 3)
      for (j in 0 until jointCount) {
        restT[j * 3] = buf.float; restT[j * 3 + 1] = buf.float
        restT[j * 3 + 2] = buf.float
        restR[j * 4] = buf.float; restR[j * 4 + 1] = buf.float
        restR[j * 4 + 2] = buf.float; restR[j * 4 + 3] = buf.float
        restS[j * 3] = buf.float; restS[j * 3 + 1] = buf.float
        restS[j * 3 + 2] = buf.float
      }
      val inverseBind = FloatArray(jointCount * 16)
      buf.asFloatBuffer().get(inverseBind)
      buf.position(buf.position() + jointCount * 16 * 4)

      val positions = FloatArray(vertexCount * 3)
      val spanX = bounds[3] - bounds[0]
      val spanY = bounds[4] - bounds[1]
      val spanZ = bounds[5] - bounds[2]
      var v = 0
      while (v < vertexCount) {
        positions[v * 3] = bounds[0] + (buf.short.toInt() + 32768) / 65535f * spanX
        positions[v * 3 + 1] = bounds[1] + (buf.short.toInt() + 32768) / 65535f * spanY
        positions[v * 3 + 2] = bounds[2] + (buf.short.toInt() + 32768) / 65535f * spanZ
        v++
      }
      val normals = FloatArray(vertexCount * 3)
      var n = 0
      while (n < normals.size) {
        normals[n] = buf.get() / 127f
        n++
      }
      val jointIndices = ByteArray(vertexCount * 4)
      buf.get(jointIndices)
      val weights = FloatArray(vertexCount * 4)
      v = 0
      while (v < vertexCount) {
        var sum = 0f
        for (k in 0 until 4) {
          val w = (buf.get().toInt() and 0xFF) / 255f
          weights[v * 4 + k] = w
          sum += w
        }
        if (sum > 0f) {
          for (k in 0 until 4) weights[v * 4 + k] /= sum
        } else {
          weights[v * 4] = 1f
        }
        v++
      }
      val skinNames = List(skinCount) { readName() }
      val skinColors = ByteArray(skinCount * vertexCount * 3)
      buf.get(skinColors)
      val indices = IntArray(indexCount) { buf.short.toInt() and 0xFFFF }
      for (idx in indices) require(idx < vertexCount) { "índice fora do mesh" }

      val clips = Array(clipCount) {
        val clipName = readName()
        val duration = buf.float
        val trackCount = buf.short.toInt() and 0xFFFF
        val tracks = Array(trackCount) {
          val joint = buf.get().toInt() and 0xFF
          val kind = buf.get().toInt() and 0xFF
          val keyCount = buf.short.toInt() and 0xFFFF
          require(joint < jointCount) { "track joint $joint" }
          require(kind == 0 || kind == 1) { "track kind $kind" }
          require(keyCount in 1..4096) { "keyCount $keyCount" }
          val stride = if (kind == 0) 4 else 3
          val times = FloatArray(keyCount)
          val values = FloatArray(keyCount * stride)
          for (key in 0 until keyCount) {
            times[key] = (buf.short.toInt() and 0xFFFF) / 1000f
            if (kind == 0) {
              for (c in 0 until 4) values[key * 4 + c] = buf.short / 32767f
            } else {
              for (c in 0 until 3) values[key * 3 + c] = buf.short / 1000f
            }
          }
          Track(joint, kind, times, values)
        }
        Clip(clipName, duration, tracks)
      }

      return SkinnedCharacter(
        name = name,
        vertexCount = vertexCount,
        indexCount = indexCount,
        jointCount = jointCount,
        height = height,
        bounds = bounds,
        jointNames = jointNames,
        skinNames = skinNames,
        clipNames = clips.map { it.name },
        indices = indices,
        parents = parents,
        restT = restT,
        restR = restR,
        restS = restS,
        inverseBind = inverseBind,
        hipsDeltaScale = hipsDeltaScale,
        positions = positions,
        normals = normals,
        jointIndices = jointIndices,
        weights = weights,
        skinColors = skinColors,
        clips = clips,
      )
    }

    /** out = a * b, column-major 4x4. The out region must not overlap a or b. */
    private fun multiply(
      out: FloatArray, outOff: Int,
      a: FloatArray, aOff: Int,
      b: FloatArray, bOff: Int,
    ) {
      var col = 0
      while (col < 4) {
        val b0 = b[bOff + col * 4]
        val b1 = b[bOff + col * 4 + 1]
        val b2 = b[bOff + col * 4 + 2]
        val b3 = b[bOff + col * 4 + 3]
        val o = outOff + col * 4
        // Read the whole column before writing: out may alias a.
        val r0 = a[aOff] * b0 + a[aOff + 4] * b1 + a[aOff + 8] * b2 + a[aOff + 12] * b3
        val r1 = a[aOff + 1] * b0 + a[aOff + 5] * b1 + a[aOff + 9] * b2 + a[aOff + 13] * b3
        val r2 = a[aOff + 2] * b0 + a[aOff + 6] * b1 + a[aOff + 10] * b2 + a[aOff + 14] * b3
        val r3 = a[aOff + 3] * b0 + a[aOff + 7] * b1 + a[aOff + 11] * b2 + a[aOff + 15] * b3
        out[o] = r0; out[o + 1] = r1; out[o + 2] = r2; out[o + 3] = r3
        col++
      }
    }

    /** out = a * b (Hamilton; applies b first, then a). out may alias a. */
    private fun quatMultiply(
      a: FloatArray, aOff: Int,
      b: FloatArray, bOff: Int,
      out: FloatArray, outOff: Int,
    ) {
      val x1 = a[aOff]; val y1 = a[aOff + 1]; val z1 = a[aOff + 2]; val w1 = a[aOff + 3]
      val x2 = b[bOff]; val y2 = b[bOff + 1]; val z2 = b[bOff + 2]; val w2 = b[bOff + 3]
      out[outOff] = w1 * x2 + x1 * w2 + y1 * z2 - z1 * y2
      out[outOff + 1] = w1 * y2 - x1 * z2 + y1 * w2 + z1 * x2
      out[outOff + 2] = w1 * z2 + x1 * y2 - y1 * x2 + z1 * w2
      out[outOff + 3] = w1 * w2 - x1 * x2 - y1 * y2 - z1 * z2
    }

    /** Slerp between quats a and b into out. out may alias a. */
    private fun slerpInto(
      a: FloatArray, aOff: Int,
      b: FloatArray, bOff: Int,
      t: Float,
      out: FloatArray, outOff: Int,
    ) {
      var ax = a[aOff]; var ay = a[aOff + 1]; var az = a[aOff + 2]; var aw = a[aOff + 3]
      var bx = b[bOff]; var by = b[bOff + 1]; var bz = b[bOff + 2]; var bw = b[bOff + 3]
      val invA = 1f / sqrt(ax * ax + ay * ay + az * az + aw * aw).coerceAtLeast(1e-9f)
      ax *= invA; ay *= invA; az *= invA; aw *= invA
      val invB = 1f / sqrt(bx * bx + by * by + bz * bz + bw * bw).coerceAtLeast(1e-9f)
      bx *= invB; by *= invB; bz *= invB; bw *= invB
      var dot = ax * bx + ay * by + az * bz + aw * bw
      if (dot < 0f) {
        bx = -bx; by = -by; bz = -bz; bw = -bw
        dot = -dot
      }
      if (dot > 0.9995f || t <= 0f) {
        // Near-identical (or t=0): normalized lerp is exact enough.
        val x = ax + (bx - ax) * t
        val y = ay + (by - ay) * t
        val z = az + (bz - az) * t
        val w = aw + (bw - aw) * t
        val inv = 1f / sqrt(x * x + y * y + z * z + w * w).coerceAtLeast(1e-9f)
        out[outOff] = x * inv; out[outOff + 1] = y * inv
        out[outOff + 2] = z * inv; out[outOff + 3] = w * inv
        return
      }
      val theta = acos(dot.coerceAtMost(1f))
      val sinTheta = sin(theta).coerceAtLeast(1e-9f)
      val wa = sin((1f - t) * theta) / sinTheta
      val wb = sin(t * theta) / sinTheta
      out[outOff] = ax * wa + bx * wb
      out[outOff + 1] = ay * wa + by * wb
      out[outOff + 2] = az * wa + bz * wb
      out[outOff + 3] = aw * wa + bw * wb
    }
  }
}

/**
 * Streaming VBO for per-frame skinned vertices, same VAO layout as
 * GpuMesh.uploadBatched (attribs 0..4, 13 floats/vertex). Mesh.kt has no
 * dynamic mesh, so this lives here.
 *
 * [gpuMesh] is a view sharing this mesh's GL ids so existing drawPart-style
 * code (which takes a GpuMesh) can draw it. Dispose through
 * [DynamicMesh.dispose] only, never through gpuMesh.
 * All methods must run on the GL thread.
 */
class DynamicMesh(
  val vertexCount: Int,
  indices: IntArray,
) {
  val indexCount: Int = indices.size
  val vaoId: Int
  val vboId: Int
  val eboId: Int

  /** GpuMesh view over the same GL objects, for drawPart-style drawing. */
  val gpuMesh: GpuMesh

  private val byteSize: Int = vertexCount * SkinnedCharacter.FLOATS_PER_VERTEX * 4
  private val uploadBuffer: FloatBuffer = ByteBuffer
    .allocateDirect(byteSize)
    .order(ByteOrder.nativeOrder())
    .asFloatBuffer()

  init {
    val vaos = IntArray(1)
    val vbos = IntArray(1)
    val ebos = IntArray(1)
    GLES32.glGenVertexArrays(1, vaos, 0)
    GLES32.glGenBuffers(1, vbos, 0)
    GLES32.glGenBuffers(1, ebos, 0)
    vaoId = vaos[0]; vboId = vbos[0]; eboId = ebos[0]

    val iBuf = ByteBuffer.allocateDirect(indices.size * 4)
      .order(ByteOrder.nativeOrder())
      .asIntBuffer()
      .apply { put(indices); position(0) }

    GLES32.glBindVertexArray(vaoId)
    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, vboId)
    GLES32.glBufferData(GLES32.GL_ARRAY_BUFFER, byteSize, null, GLES32.GL_DYNAMIC_DRAW)
    GLES32.glBindBuffer(GLES32.GL_ELEMENT_ARRAY_BUFFER, eboId)
    GLES32.glBufferData(
      GLES32.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES32.GL_STATIC_DRAW,
    )
    val stride = SkinnedCharacter.FLOATS_PER_VERTEX * 4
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

    gpuMesh = GpuMesh(vaoId, vboId, eboId, indexCount)
  }

  /**
   * Upload [vertices] (vertexCount * 13 floats, e.g. Instance.vertices).
   * Orphans the buffer first so the GPU never stalls on the previous frame.
   */
  fun update(vertices: FloatArray) {
    uploadBuffer.clear()
    uploadBuffer.put(vertices, 0, vertexCount * SkinnedCharacter.FLOATS_PER_VERTEX)
    uploadBuffer.position(0)
    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, vboId)
    GLES32.glBufferData(GLES32.GL_ARRAY_BUFFER, byteSize, null, GLES32.GL_DYNAMIC_DRAW)
    GLES32.glBufferSubData(GLES32.GL_ARRAY_BUFFER, 0, byteSize, uploadBuffer)
    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, 0)
  }

  fun draw() {
    GLES32.glBindVertexArray(vaoId)
    GLES32.glDrawElements(GLES32.GL_TRIANGLES, indexCount, GLES32.GL_UNSIGNED_INT, 0)
    GLES32.glBindVertexArray(0)
    DrawStats.record(indexCount)
  }

  fun dispose() {
    GLES32.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
    GLES32.glDeleteBuffers(1, intArrayOf(vboId, eboId), 0)
  }
}
