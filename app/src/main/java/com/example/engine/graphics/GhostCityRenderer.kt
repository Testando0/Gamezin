package com.example.engine.graphics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES32
import android.os.Debug
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.game.model.MaterialKind
import com.example.game.model.NpcMood
import com.example.game.model.NpcRole
import com.example.game.model.NpcState
import com.example.game.model.OutfitCatalog
import com.example.game.model.PlayerPosture
import com.example.game.model.PlayerState
import com.example.game.model.ProjectedNametag
import com.example.game.model.RemotePlayerState
import com.example.game.model.VehicleKind
import com.example.game.model.VehicleSeats
import com.example.game.model.VehicleState
import com.example.game.model.WeaponKind
import com.example.game.model.WeaponSkinCatalog
import com.example.game.model.WeaponSkinDef
import com.example.game.simulation.GameSimulation
import com.example.game.model.ElevatorLayout
import com.example.game.model.ElevatorPhase
import com.example.game.world.CarModelCatalog
import com.example.game.world.CarModelSpec
import com.example.game.world.GhostCityWorld
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class GhostCityRenderer(
  private val context: Context,
  private val world: GhostCityWorld,
  private val simulation: GameSimulation,
) : GLSurfaceView.Renderer {

  // Lazily compiled GL programs so first-frame startup completes well under SurfaceSyncGroup's 1000ms window
  private var worldProgram = 0
  private var fastWorldProgram = 0
  private var shadowProgram = 0
  private var blobProgram = 0
  private var signProgram = 0
  private var skyProgram = 0
  private var fastSkyProgram = 0
  private var postProgram = 0

  private class WorldUniforms(program: Int) {
    val uModel = GLES32.glGetUniformLocation(program, "uModel")
    val uViewProj = GLES32.glGetUniformLocation(program, "uViewProj")
    val uLightSpaceMatrix = GLES32.glGetUniformLocation(program, "uLightSpaceMatrix")
    val uBaseColor = GLES32.glGetUniformLocation(program, "uBaseColor")
    val uMaterialKindF = GLES32.glGetUniformLocation(program, "uMaterialKindF")
    val uEmissive = GLES32.glGetUniformLocation(program, "uEmissive")
    val uUseVertexColor = GLES32.glGetUniformLocation(program, "uUseVertexColor")
    val uCameraPos = GLES32.glGetUniformLocation(program, "uCameraPos")
    val uSunDir = GLES32.glGetUniformLocation(program, "uSunDir")
    val uFogColor = GLES32.glGetUniformLocation(program, "uFogColor")
    val uFogStart = GLES32.glGetUniformLocation(program, "uFogStart")
    val uFogEnd = GLES32.glGetUniformLocation(program, "uFogEnd")
    val uTime = GLES32.glGetUniformLocation(program, "uTime")
    val uUseDynamicShadows = GLES32.glGetUniformLocation(program, "uUseDynamicShadows")
    val uUseReflections = GLES32.glGetUniformLocation(program, "uUseReflections")
    val uEnhancedAmbient = GLES32.glGetUniformLocation(program, "uEnhancedAmbient")
    val uShadowMap = GLES32.glGetUniformLocation(program, "uShadowMap")
    val uShadowTexelSize = GLES32.glGetUniformLocation(program, "uShadowTexelSize")
    // 2.8: ambiente dinâmico (ciclo dia/noite). Locations podem ser -1 se o
    // shader não declarar; todo uso passa por guarda.
    val uSunColor = GLES32.glGetUniformLocation(program, "uSunColor")
    val uAmbientSky = GLES32.glGetUniformLocation(program, "uAmbientSky")
    val uAmbientGround = GLES32.glGetUniformLocation(program, "uAmbientGround")
    val uSkyZenith = GLES32.glGetUniformLocation(program, "uSkyZenith")
    val uSkyHorizon = GLES32.glGetUniformLocation(program, "uSkyHorizon")
    val uNightFactor = GLES32.glGetUniformLocation(program, "uNightFactor")
    val uShadowStrength = GLES32.glGetUniformLocation(program, "uShadowStrength")
    val uExposure = GLES32.glGetUniformLocation(program, "uExposure")
  }

  private var worldU: WorldUniforms? = null
  private var fastWorldU: WorldUniforms? = null

  private var uShadowModel = -1
  private var uShadowLightMat = -1
  private var uBlobVp = -1

  // Blob shadows instanciadas (2.8): VAO próprio + buffer dinâmico reutilizado
  private var blobVao = 0
  private var blobQuadVbo = 0
  private var blobQuadEbo = 0
  private var blobInstanceVbo = 0
  private val blobInstanceData = FloatArray(MAX_BLOB_INSTANCES * 8)
  private val blobInstanceBuffer = ByteBuffer
    .allocateDirect(MAX_BLOB_INSTANCES * 8 * 4)
    .order(ByteOrder.nativeOrder())
    .asFloatBuffer()
  private var uSignModel = -1
  private var uSignVp = -1
  private var uSignTex = -1
  private var signTextureId = 0
  private var uSkyVp = -1
  private var uSkySun = -1
  private var uSkyTime = -1
  private var uSkyZenith = -1
  private var uSkyHorizon = -1
  private var uSkySunColor = -1
  private var uSkyNight = -1
  private var uFastSkyVp = -1
  private var uFastSkySun = -1
  private var uFastSkyZenith = -1
  private var uFastSkyHorizon = -1
  private var uFastSkySunColor = -1
  private var uFastSkyNight = -1
  private var uPostScene = -1
  private var uPostDepth = -1
  private var uPostTexel = -1
  private var uPostFxaa = -1
  private var uPostSsao = -1
  private var uPostBloom = -1
  private var uPostVol = -1
  private var uPostSunPos = -1
  private var uPostSunVis = -1
  private var uPostSunColor = -1
  private var uPostFar = -1
  private var uPostExposure = -1
  private var uPostMotionBlur = -1

  // GPU Meshes
  private var staticChunks: List<StaticWorldChunk> = emptyList()
  private var modelChunks: List<ModelChunk> = emptyList()
  private lateinit var cubeMesh: GpuMesh
  private lateinit var sphereMesh: GpuMesh
  private lateinit var cylinderMesh: GpuMesh
  private lateinit var quadXzMesh: GpuMesh
  private lateinit var quadXyMesh: GpuMesh
  private lateinit var heartMesh: GpuMesh
  private lateinit var torusMesh: GpuMesh
  private var screenQuadVao = 0

  // Optional .glb overrides
  private var customPlazaGlb: GlbAssetLoader.LoadedGlbMesh? = null
  private var customPlayerGlb: GlbAssetLoader.LoadedGlbMesh? = null
  private var customCarGlb: GlbAssetLoader.LoadedGlbMesh? = null
  // 2.2: carros Kenney Car Kit (body + rodas separadas que giram/estercam)
  private class CarMeshes(val spec: CarModelSpec, val body: GpuMesh, val wheelLeft: GpuMesh, val wheelRight: GpuMesh)
  private var carMeshes: Map<String, CarMeshes> = emptyMap()
  private var frameTimeSec = 0f

  // 2.3: personagens animados com esqueleto (Kenney Protagonists CC0)
  private var charBodies: Map<String, SkinnedCharacter> = emptyMap()
  private class CharSlot(
    val body: String,
    val instance: SkinnedCharacter.Instance,
    val mesh: DynamicMesh,
  )
  private val charSlots = HashMap<String, CharSlot>()
  private var skinnedThisFrame = 0
  private val handPosTmp = FloatArray(3)

  // Shadow Map FBO
  private var shadowFbo = 0
  private var shadowDepthTex = 0
  private var currentShadowSize = 0

  // Scaled Scene FBO (supports 0.55x glBlitFramebuffer in LEVE and FXAA/SSAO/Bloom in MEDIO/MAXIMO)
  private var sceneFbo = 0
  private var sceneColorTex = 0
  private var sceneDepthTex = 0
  private var sceneWidth = 0
  private var sceneHeight = 0

  private var surfaceWidth = 1280
  private var surfaceHeight = 720

  // Reusable matrices (zero per-frame allocations)
  private val identityMatrix = Mat4.identity()
  private val projMatrix = FloatArray(16)
  private val viewMatrix = FloatArray(16)
  private val viewProjMatrix = FloatArray(16)
  private val viewNoTrans = FloatArray(16)
  private val viewProjNoTrans = FloatArray(16)
  private val lightViewMatrix = FloatArray(16)
  private val lightProjMatrix = FloatArray(16)
  private val lightSpaceMatrix = FloatArray(16)
  private val modelMatrix = FloatArray(16)

  // 2.8: ambiente do ciclo dia/noite (começa no golden hour da 2.7.1)
  private var environment: EnvironmentCycle.State = EnvironmentCycle.stateAt(0f)
  private val sunDir: Vec3 get() = environment.sunDir
  private val fogColor: FloatArray get() = environment.fogColor

  // 2.8: frustum culling (câmera + luz), governador adaptativo e diagnóstico
  private val cameraFrustum = Frustum()
  private val lightFrustum = Frustum()
  private val governor = AdaptiveQualityGovernor(
    GraphicsPreset.MEDIO,
    GraphicsPreset.LEVE,
  )
  private var governorInitialized = false
  private var lastRequestedPreset: GraphicsPreset? = null
  private var lastAutoQuality: Boolean? = null
  private var currentPreset: GraphicsPreset = GraphicsPreset.LEVE
  private var dynamicShadowActive = false
  private val frameStats = FrameTimeStats()
  private var diagnosticsAccumSec = 0f
  private var modelChunksDrawn = 0
  private var staticChunksDrawn = 0
  private var prevCameraForward: Vec3? = null
  private var motionBlurUvX = 0f
  private var motionBlurUvY = 0f

  private var activeWorldProgram = 0
  private var activeUModel = -1
  private var activeUBaseColor = -1
  private var activeUMatKind = -1
  private var activeUEmissive = -1
  private var activeUUseVertColor = -1

  private var lastFrameNanos = System.nanoTime()
  private var fpsAccumTime = 0f
  private var fpsFrames = 0
  private var renderedFrameCount = 0

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    GLES32.glEnable(GLES32.GL_DEPTH_TEST)
    GLES32.glEnable(GLES32.GL_CULL_FACE)
    GLES32.glCullFace(GLES32.GL_BACK)

    renderedFrameCount = 0
    worldProgram = 0
    fastWorldProgram = 0
    shadowProgram = 0
    blobProgram = 0
    blobVao = 0
    blobQuadVbo = 0
    blobQuadEbo = 0
    blobInstanceVbo = 0
    governorInitialized = false
    prevCameraForward = null
    signProgram = 0
    signTextureId = 0
    skyProgram = 0
    fastSkyProgram = 0
    postProgram = 0
    shadowFbo = 0
    shadowDepthTex = 0
    currentShadowSize = 0
    sceneFbo = 0
    sceneColorTex = 0
    sceneDepthTex = 0
    sceneWidth = 0
    sceneHeight = 0

    // Always compile ONLY the lightweight fast shaders on surface creation so Frame 0
    // swaps immediately well inside Android's 1000ms SurfaceSyncGroup window.
    ensureFastShaders()

    staticChunks = StaticWorldBatchBuilder.buildChunks(world)
    modelChunks = ModelChunkBuilder.build(context, world.modelPlacements)
    carMeshes = CarModelCatalog.specs.mapNotNull { (key, spec) ->
      val body = RgmModelLoader.load(context, spec.bodyModel)?.let { GpuMesh.uploadBatched(it.vertices, it.indices) }
      val left = RgmModelLoader.load(context, spec.wheelLeftModel)?.let { GpuMesh.uploadBatched(it.vertices, it.indices) }
      val right = RgmModelLoader.load(context, spec.wheelRightModel)?.let { GpuMesh.uploadBatched(it.vertices, it.indices) }
      if (body != null && left != null && right != null) key to CarMeshes(spec, body, left, right) else null
    }.toMap()
    charBodies = SkinnedCharacter.BODY_NAMES.mapNotNull { name ->
      SkinnedCharacter.load(context, name)?.let { name to it }
    }.toMap()
    charSlots.clear()
    cubeMesh = ProceduralMeshFactory.createUnitCube()
    sphereMesh = ProceduralMeshFactory.createSphere(8, 12)
    cylinderMesh = ProceduralMeshFactory.createCylinder(12)
    quadXzMesh = ProceduralMeshFactory.createQuadXZ()
    quadXyMesh = ProceduralMeshFactory.createQuadXY()
    heartMesh = ProceduralMeshFactory.createSculptedHeart(28)
    torusMesh = ProceduralMeshFactory.createTorusRing(0.5f, 0.032f, 22, 6)
    screenQuadVao = createFullscreenQuadVao()
    signTextureId = createMonumentSignTexture()

    // Only attempt .glb parsing if user actually added custom files under assets/models/
    val modelFiles = try { context.assets.list("models") } catch (_: Exception) { null }
    if (modelFiles != null && modelFiles.isNotEmpty()) {
      customPlazaGlb = GlbAssetLoader.tryLoadFromAssets(context, "models/redland_plaza.glb")
      customPlayerGlb = GlbAssetLoader.tryLoadFromAssets(context, "models/protagonist.glb")
      customCarGlb = GlbAssetLoader.tryLoadFromAssets(context, "models/car_sedan.glb")
    }

    lastFrameNanos = System.nanoTime()
  }

  private fun ensureFastShaders() {
    if (fastWorldProgram == 0) {
      fastWorldProgram = ShaderPrograms.compileProgram(ShaderPrograms.WORLD_FAST_VERTEX_SHADER, ShaderPrograms.WORLD_FAST_FRAGMENT_SHADER)
      fastWorldU = WorldUniforms(fastWorldProgram)
    }
    if (fastSkyProgram == 0) {
      fastSkyProgram = ShaderPrograms.compileProgram(ShaderPrograms.SKY_VERTEX_SHADER, ShaderPrograms.SKY_FAST_FRAGMENT_SHADER)
      uFastSkyVp = GLES32.glGetUniformLocation(fastSkyProgram, "uViewProjNoTrans")
      uFastSkySun = GLES32.glGetUniformLocation(fastSkyProgram, "uSunDir")
      uFastSkyZenith = GLES32.glGetUniformLocation(fastSkyProgram, "uSkyZenith")
      uFastSkyHorizon = GLES32.glGetUniformLocation(fastSkyProgram, "uSkyHorizon")
      uFastSkySunColor = GLES32.glGetUniformLocation(fastSkyProgram, "uSunColor")
      uFastSkyNight = GLES32.glGetUniformLocation(fastSkyProgram, "uNightFactor")
    }
    if (blobProgram == 0) {
      blobProgram = ShaderPrograms.compileProgram(ShaderPrograms.BLOB_VERTEX_SHADER, ShaderPrograms.BLOB_FRAGMENT_SHADER)
      uBlobVp = GLES32.glGetUniformLocation(blobProgram, "uViewProj")
      createBlobInstancedMesh()
    }
    if (signProgram == 0) {
      signProgram = ShaderPrograms.compileProgram(ShaderPrograms.SIGN_VERTEX_SHADER, ShaderPrograms.SIGN_FRAGMENT_SHADER)
      uSignModel = GLES32.glGetUniformLocation(signProgram, "uModel")
      uSignVp = GLES32.glGetUniformLocation(signProgram, "uViewProj")
      uSignTex = GLES32.glGetUniformLocation(signProgram, "uSignTex")
    }
  }

  /**
   * Incrementally compiles one heavy shader program per frame after Frame 0 has already
   * been presented to SurfaceFlinger, preventing startup stalls on slower GPUs/emulators.
   */
  private fun stepIncrementalHighQualityShaders(): Boolean {
    if (worldProgram == 0) {
      worldProgram = ShaderPrograms.compileProgram(ShaderPrograms.WORLD_VERTEX_SHADER, ShaderPrograms.WORLD_FRAGMENT_SHADER)
      worldU = WorldUniforms(worldProgram)
      return false
    }
    if (skyProgram == 0) {
      skyProgram = ShaderPrograms.compileProgram(ShaderPrograms.SKY_VERTEX_SHADER, ShaderPrograms.SKY_FRAGMENT_SHADER)
      uSkyVp = GLES32.glGetUniformLocation(skyProgram, "uViewProjNoTrans")
      uSkySun = GLES32.glGetUniformLocation(skyProgram, "uSunDir")
      uSkyTime = GLES32.glGetUniformLocation(skyProgram, "uTime")
      uSkyZenith = GLES32.glGetUniformLocation(skyProgram, "uSkyZenith")
      uSkyHorizon = GLES32.glGetUniformLocation(skyProgram, "uSkyHorizon")
      uSkySunColor = GLES32.glGetUniformLocation(skyProgram, "uSunColor")
      uSkyNight = GLES32.glGetUniformLocation(skyProgram, "uNightFactor")
      return false
    }
    if (shadowProgram == 0) {
      shadowProgram = ShaderPrograms.compileProgram(ShaderPrograms.SHADOW_VERTEX_SHADER, ShaderPrograms.SHADOW_FRAGMENT_SHADER)
      uShadowModel = GLES32.glGetUniformLocation(shadowProgram, "uModel")
      uShadowLightMat = GLES32.glGetUniformLocation(shadowProgram, "uLightSpaceMatrix")
      return false
    }
    if (postProgram == 0) {
      postProgram = ShaderPrograms.compileProgram(ShaderPrograms.POST_VERTEX_SHADER, ShaderPrograms.POST_FRAGMENT_SHADER)
      uPostScene = GLES32.glGetUniformLocation(postProgram, "uSceneTex")
      uPostDepth = GLES32.glGetUniformLocation(postProgram, "uDepthTex")
      uPostTexel = GLES32.glGetUniformLocation(postProgram, "uTexelSize")
      uPostFxaa = GLES32.glGetUniformLocation(postProgram, "uUseFxaa")
      uPostSsao = GLES32.glGetUniformLocation(postProgram, "uUseSsao")
      uPostBloom = GLES32.glGetUniformLocation(postProgram, "uUseBloom")
      uPostVol = GLES32.glGetUniformLocation(postProgram, "uUseVolumetric")
      uPostSunPos = GLES32.glGetUniformLocation(postProgram, "uSunScreenPos")
      uPostSunVis = GLES32.glGetUniformLocation(postProgram, "uSunVisible")
      uPostSunColor = GLES32.glGetUniformLocation(postProgram, "uSunColor")
      uPostFar = GLES32.glGetUniformLocation(postProgram, "uFarPlane")
      uPostExposure = GLES32.glGetUniformLocation(postProgram, "uExposure")
      uPostMotionBlur = GLES32.glGetUniformLocation(postProgram, "uMotionBlurUv")
      return false
    }
    return true
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    surfaceWidth = width.coerceAtLeast(1)
    surfaceHeight = height.coerceAtLeast(1)
    GLES32.glViewport(0, 0, surfaceWidth, surfaceHeight)
  }

  override fun onDrawFrame(gl: GL10?) {
    val now = System.nanoTime()
    val rawDt = (now - lastFrameNanos) / 1_000_000_000f
    lastFrameNanos = now
    val dt = rawDt.coerceIn(0.001f, 0.05f)
    DrawStats.reset()
    modelChunksDrawn = 0
    staticChunksDrawn = 0

    val frame = simulation.step(dt)
    val requestedPreset = frame.graphicsPreset
    environment = EnvironmentCycle.stateAt(frame.elapsedTime)

    // 2.8: governador adaptativo. Manual = preset fixo sem DRS; Automático =
    // teto no preset escolhido, efetivo sobe/desce pelo frame time real.
    if (!governorInitialized) {
      governorInitialized = true
      if (frame.graphicsAuto) {
        governor.reset(requestedPreset, GraphicsPreset.initialAutoPreset(requestedPreset))
      } else {
        governor.forceManual(requestedPreset)
      }
      lastRequestedPreset = requestedPreset
      lastAutoQuality = frame.graphicsAuto
    } else if (requestedPreset != lastRequestedPreset || frame.graphicsAuto != lastAutoQuality) {
      if (frame.graphicsAuto) {
        // Religou o automático: mantém o efetivo atual, teto vira o escolhido.
        val keep = governor.effectivePreset
        governor.reset(requestedPreset, keep)
      } else {
        governor.forceManual(requestedPreset)
      }
      lastRequestedPreset = requestedPreset
      lastAutoQuality = frame.graphicsAuto
    }
    if (frame.graphicsAuto && renderedFrameCount > 60) {
      governor.onFrame(rawDt * 1000f, dt)
    }
    val governedPreset = governor.effectivePreset
    val resolutionFactor = if (frame.graphicsAuto) governor.resolutionFactor else 1f

    // During the initial window launch sync (~first 30 frames), render with lightweight
    // fast shaders directly to FBO 0 so WindowManager & ViewRootImpl never contend with
    // heavy shader compilation or offscreen FBO allocation.
    val preset = if (renderedFrameCount < 30) {
      GraphicsPreset.LEVE
    } else if (!governedPreset.useFastShader) {
      val ready = stepIncrementalHighQualityShaders()
      if (ready) governedPreset else GraphicsPreset.LEVE
    } else {
      governedPreset
    }
    currentPreset = preset
    renderedFrameCount++

    frameStats.add(rawDt * 1000f)
    fpsAccumTime += dt
    fpsFrames++
    if (fpsAccumTime >= 0.5f) {
      val measuredFps = (fpsFrames / fpsAccumTime).toInt().coerceAtLeast(1)
      simulation.updateMeasuredFps(measuredFps)
      fpsAccumTime = 0f
      fpsFrames = 0
    }

    // Sombra dinâmica só com sol útil: à noite/com sol baixo ela desliga e
    // as blob shadows instanciadas assumem (economia real, sem perder chão).
    dynamicShadowActive = preset.useDynamicShadows && environment.shadowStrength > 0.25f
    if (dynamicShadowActive && currentShadowSize != preset.shadowMapSize) {
      rebuildShadowFbo(preset.shadowMapSize)
    }

    val renderScale = preset.surfaceScale * resolutionFactor
    val targetSceneW = (surfaceWidth * renderScale).toInt().coerceAtLeast(320)
    val targetSceneH = (surfaceHeight * renderScale).toInt().coerceAtLeast(180)
    val useScaledFbo = renderedFrameCount > 30 && (renderScale < 0.99f || preset.useOffscreenPostProcess)
    if (useScaledFbo && (sceneWidth != targetSceneW || sceneHeight != targetSceneH)) {
      rebuildSceneFbo(targetSceneW, targetSceneH)
    }

    val aspect = surfaceWidth.toFloat() / surfaceHeight.toFloat()
    Mat4.perspective(58f, aspect, 0.25f, preset.viewDistance, projMatrix)
    Mat4.lookAt(frame.cameraPos, frame.cameraTarget, Vec3.UP, viewMatrix)
    Mat4.multiply(viewProjMatrix, projMatrix, viewMatrix)
    cameraFrustum.setFromViewProjection(viewProjMatrix)

    viewMatrix.copyInto(viewNoTrans)
    viewNoTrans[12] = 0f; viewNoTrans[13] = 0f; viewNoTrans[14] = 0f
    Mat4.multiply(viewProjNoTrans, projMatrix, viewNoTrans)

    updateProjectedNametags(frame, preset.viewDistance)
    updateMotionBlur(frame, preset)

    if (dynamicShadowActive) {
      val focus = frame.cameraTarget
      val sunPos = Vec3(focus.x + sunDir.x * 55f, focus.y + sunDir.y * 55f, focus.z + sunDir.z * 55f)
      Mat4.lookAt(sunPos, focus, Vec3.UP, lightViewMatrix)
      Mat4.ortho(-36f, 36f, -36f, 36f, 5f, 120f, lightProjMatrix)
      Mat4.multiply(lightSpaceMatrix, lightProjMatrix, lightViewMatrix)
      lightFrustum.setFromViewProjection(lightSpaceMatrix)
      if (shadowFbo != 0) {
        renderShadowPass(frame)
      }
    }

    if (useScaledFbo && sceneFbo != 0) {
      GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, sceneFbo)
      GLES32.glViewport(0, 0, sceneWidth, sceneHeight)
    } else {
      GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, 0)
      GLES32.glViewport(0, 0, surfaceWidth, surfaceHeight)
    }

    GLES32.glClearColor(fogColor[0], fogColor[1], fogColor[2], 1f)
    GLES32.glClear(GLES32.GL_COLOR_BUFFER_BIT or GLES32.GL_DEPTH_BUFFER_BIT)

    renderSkyPass(frame.elapsedTime, preset)
    renderWorldPass(frame, preset)

    if (preset.useBlobShadows || !dynamicShadowActive) {
      renderBlobShadows(frame)
    }

    if (useScaledFbo && sceneFbo != 0) {
      if (preset.useOffscreenPostProcess) {
        renderPostProcessPass(preset, frame.cameraPos)
      } else {
        GLES32.glBindFramebuffer(GLES32.GL_READ_FRAMEBUFFER, sceneFbo)
        GLES32.glBindFramebuffer(GLES32.GL_DRAW_FRAMEBUFFER, 0)
        GLES32.glBlitFramebuffer(
          0, 0, sceneWidth, sceneHeight,
          0, 0, surfaceWidth, surfaceHeight,
          GLES32.GL_COLOR_BUFFER_BIT,
          GLES32.GL_LINEAR,
        )
        GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, 0)
      }
    }

    // Diagnóstico ~2x/s, nunca push de HUD por frame.
    diagnosticsAccumSec += dt
    if (diagnosticsAccumSec >= 0.5f) {
      diagnosticsAccumSec = 0f
      val runtime = Runtime.getRuntime()
      simulation.updateGraphicsDiagnostics(
        GraphicsDiagnostics(
          fps = frameStats.fps(),
          frameMsAvg = frameStats.averageMs(),
          frameMsP95 = frameStats.p95Ms(),
          drawCalls = DrawStats.drawCalls,
          triangles = DrawStats.triangles,
          modelChunksDrawn = modelChunksDrawn,
          modelChunksTotal = modelChunks.size,
          staticChunksDrawn = staticChunksDrawn,
          staticChunksTotal = staticChunks.size,
          effectivePreset = preset,
          autoQuality = frame.graphicsAuto,
          resolutionScale = if (useScaledFbo && sceneFbo != 0) {
            sceneWidth.toFloat() / surfaceWidth.toFloat()
          } else {
            1f
          },
          javaHeapMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).toInt(),
          nativeHeapMb = (Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)).toInt(),
          timeOfDayHours = environment.hour,
        ),
      )
    }
  }

  /**
   * Motion blur de câmera (2.8): projeta a direção anterior da câmera na
   * tela atual e usa o deslocamento como vetor de borrão no post. Só
   * ALTO/ULTRA, só se o jogador ligou, intensidade do modal. HUD é Compose
   * e nunca passa por este passe.
   */
  private fun updateMotionBlur(frame: GameSimulation.RenderFrame, preset: GraphicsPreset) {
    val forward = (frame.cameraTarget - frame.cameraPos).normalized()
    val prev = prevCameraForward
    prevCameraForward = forward
    motionBlurUvX = 0f
    motionBlurUvY = 0f
    if (prev == null || !frame.motionBlurEnabled || !preset.motionBlurAllowed) return
    if (!preset.useOffscreenPostProcess) return
    // Ponto longe na direção anterior, projetado com a matriz atual.
    val px = frame.cameraPos.x + prev.x * 60f
    val py = frame.cameraPos.y + prev.y * 60f
    val pz = frame.cameraPos.z + prev.z * 60f
    val clipX = viewProjMatrix[0] * px + viewProjMatrix[4] * py + viewProjMatrix[8] * pz + viewProjMatrix[12]
    val clipY = viewProjMatrix[1] * px + viewProjMatrix[5] * py + viewProjMatrix[9] * pz + viewProjMatrix[13]
    val clipW = viewProjMatrix[3] * px + viewProjMatrix[7] * py + viewProjMatrix[11] * pz + viewProjMatrix[15]
    if (clipW <= 0.1f) return
    val strength = frame.motionBlurIntensity.coerceIn(0f, 1f) * 0.55f
    var uvX = (clipX / clipW) * 0.5f * strength
    var uvY = (clipY / clipW) * 0.5f * strength
    val len = sqrt(uvX * uvX + uvY * uvY)
    val maxLen = 0.035f
    if (len > maxLen) {
      uvX *= maxLen / len
      uvY *= maxLen / len
    }
    // Abaixo do limiar visual, zero: parado não borra nada.
    if (len > 0.0012f) {
      motionBlurUvX = uvX
      motionBlurUvY = uvY
    }
  }

  private fun renderShadowPass(frame: GameSimulation.RenderFrame) {
    GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, shadowFbo)
    GLES32.glViewport(0, 0, currentShadowSize, currentShadowSize)
    GLES32.glClear(GLES32.GL_DEPTH_BUFFER_BIT)
    GLES32.glCullFace(GLES32.GL_FRONT)

    GLES32.glUseProgram(shadowProgram)
    GLES32.glUniformMatrix4fv(uShadowLightMat, 1, false, lightSpaceMatrix, 0)
    GLES32.glUniformMatrix4fv(uShadowModel, 1, false, identityMatrix, 0)

    // O ortho da sombra tem 72m de largura: caster além de ~52m do foco
    // (diagonal do ortho) nunca aparece no mapa. Antes eram 130m.
    val focusX = frame.cameraTarget.x
    val focusZ = frame.cameraTarget.z
    fun casterVisible(cx: Float, cy: Float, cz: Float, radius: Float): Boolean {
      val dx = cx - focusX
      val dz = cz - focusZ
      val reach = 52f + radius
      if (dx * dx + dz * dz > reach * reach) return false
      return lightFrustum.intersectsSphere(cx, cy, cz, radius)
    }

    for (chunk in staticChunks) {
      if (!chunk.castsShadow) continue
      if (casterVisible(chunk.centerX, chunk.centerY, chunk.centerZ, chunk.radius)) {
        chunk.mesh.draw()
      }
    }
    for (chunk in modelChunks) {
      if (casterVisible(chunk.centerX, chunk.centerY, chunk.centerZ, chunk.radius)) {
        chunk.mesh.draw()
      }
    }

    for (v in frame.vehicles) {
      if (!casterVisible(v.position.x, v.position.y + 0.85f, v.position.z, 3.4f)) continue
      Mat4.trs(v.position.x, 0.85f, v.position.z, 0f, v.yawDeg, 0f, 2.1f, 1.3f, 4.3f, modelMatrix)
      GLES32.glUniformMatrix4fv(uShadowModel, 1, false, modelMatrix, 0)
      cubeMesh.draw()
    }
    if (frame.player.vehicleId == null &&
      casterVisible(frame.player.position.x, frame.player.position.y + 0.9f, frame.player.position.z, 1.4f)
    ) {
      Mat4.trs(frame.player.position.x, frame.player.position.y + 0.9f, frame.player.position.z, 0f, frame.player.yawDeg, 0f, 0.65f, 1.7f, 0.55f, modelMatrix)
      GLES32.glUniformMatrix4fv(uShadowModel, 1, false, modelMatrix, 0)
      cubeMesh.draw()
    }
    skinnedThisFrame = 0
    for (npc in frame.npcs) {
      if (npc.vehicleId != null) continue // sentada: sombra e a do carro
      if (!casterVisible(npc.position.x, npc.position.y + 0.9f, npc.position.z, 1.4f)) continue
      Mat4.trs(npc.position.x, npc.position.y + 0.9f, npc.position.z, 0f, npc.yawDeg, 0f, 0.6f, 1.7f, 0.5f, modelMatrix)
      GLES32.glUniformMatrix4fv(uShadowModel, 1, false, modelMatrix, 0)
      cubeMesh.draw()
    }
    for (rp in frame.remotePlayers) {
      if (rp.isInVehicle && rp.vehicleId != null) {
        continue // carro real ja projetou sombra; ocupante sentado dentro
      }
      if (!casterVisible(rp.position.x, rp.position.y + 0.9f, rp.position.z, 3.4f)) continue
      if (rp.isInVehicle) {
        Mat4.trs(rp.position.x, 0.85f, rp.position.z, 0f, rp.yawDeg, 0f, 2.1f, 1.3f, 4.3f, modelMatrix)
      } else {
        Mat4.trs(rp.position.x, rp.position.y + 0.9f, rp.position.z, 0f, rp.yawDeg, 0f, 0.65f, 1.7f, 0.55f, modelMatrix)
      }
      GLES32.glUniformMatrix4fv(uShadowModel, 1, false, modelMatrix, 0)
      cubeMesh.draw()
    }

    GLES32.glCullFace(GLES32.GL_BACK)
    GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, 0)
  }

  private fun renderSkyPass(elapsedTime: Float, preset: GraphicsPreset) {
    GLES32.glDepthFunc(GLES32.GL_LEQUAL)
    GLES32.glDisable(GLES32.GL_CULL_FACE)

    var drawn = false
    if (preset.useFastShader) {
      if (fastSkyProgram != 0) {
        GLES32.glUseProgram(fastSkyProgram)
        GLES32.glUniformMatrix4fv(uFastSkyVp, 1, false, viewProjNoTrans, 0)
        GLES32.glUniform3f(uFastSkySun, sunDir.x, sunDir.y, sunDir.z)
        if (uFastSkyZenith >= 0) {
          GLES32.glUniform3f(uFastSkyZenith, environment.skyZenith[0], environment.skyZenith[1], environment.skyZenith[2])
        }
        if (uFastSkyHorizon >= 0) {
          GLES32.glUniform3f(uFastSkyHorizon, environment.skyHorizon[0], environment.skyHorizon[1], environment.skyHorizon[2])
        }
        if (uFastSkySunColor >= 0) {
          GLES32.glUniform3f(uFastSkySunColor, environment.sunColor[0], environment.sunColor[1], environment.sunColor[2])
        }
        if (uFastSkyNight >= 0) GLES32.glUniform1f(uFastSkyNight, environment.nightFactor)
        drawn = true
      }
    } else if (skyProgram != 0) {
      GLES32.glUseProgram(skyProgram)
      GLES32.glUniformMatrix4fv(uSkyVp, 1, false, viewProjNoTrans, 0)
      GLES32.glUniform3f(uSkySun, sunDir.x, sunDir.y, sunDir.z)
      GLES32.glUniform1f(uSkyTime, elapsedTime)
      if (uSkyZenith >= 0) {
        GLES32.glUniform3f(uSkyZenith, environment.skyZenith[0], environment.skyZenith[1], environment.skyZenith[2])
      }
      if (uSkyHorizon >= 0) {
        GLES32.glUniform3f(uSkyHorizon, environment.skyHorizon[0], environment.skyHorizon[1], environment.skyHorizon[2])
      }
      if (uSkySunColor >= 0) {
        GLES32.glUniform3f(uSkySunColor, environment.sunColor[0], environment.sunColor[1], environment.sunColor[2])
      }
      if (uSkyNight >= 0) GLES32.glUniform1f(uSkyNight, environment.nightFactor)
      drawn = true
    }

    if (drawn) {
      cubeMesh.draw()
    }

    GLES32.glEnable(GLES32.GL_CULL_FACE)
    GLES32.glDepthFunc(GLES32.GL_LESS)
  }

  private fun renderWorldPass(frame: GameSimulation.RenderFrame, preset: GraphicsPreset) {
    val u = (if (preset.useFastShader) fastWorldU else worldU) ?: return
    activeWorldProgram = if (preset.useFastShader) fastWorldProgram else worldProgram
    if (activeWorldProgram == 0) return
    activeUModel = u.uModel
    activeUBaseColor = u.uBaseColor
    activeUMatKind = u.uMaterialKindF
    activeUEmissive = u.uEmissive
    activeUUseVertColor = u.uUseVertexColor

    GLES32.glUseProgram(activeWorldProgram)
    GLES32.glUniformMatrix4fv(u.uViewProj, 1, false, viewProjMatrix, 0)
    GLES32.glUniform3f(u.uCameraPos, frame.cameraPos.x, frame.cameraPos.y, frame.cameraPos.z)
    GLES32.glUniform3f(u.uSunDir, sunDir.x, sunDir.y, sunDir.z)
    GLES32.glUniform3f(u.uFogColor, fogColor[0], fogColor[1], fogColor[2])
    GLES32.glUniform1f(u.uFogStart, preset.fogStart)
    GLES32.glUniform1f(u.uFogEnd, preset.fogEnd)
    // Ambiente dinâmico do ciclo dia/noite (guarda em toda location)
    if (u.uSunColor >= 0) {
      GLES32.glUniform3f(u.uSunColor, environment.sunColor[0], environment.sunColor[1], environment.sunColor[2])
    }
    if (u.uAmbientSky >= 0) {
      GLES32.glUniform3f(u.uAmbientSky, environment.ambientSky[0], environment.ambientSky[1], environment.ambientSky[2])
    }
    if (u.uAmbientGround >= 0) {
      GLES32.glUniform3f(u.uAmbientGround, environment.ambientGround[0], environment.ambientGround[1], environment.ambientGround[2])
    }
    if (u.uSkyZenith >= 0) {
      GLES32.glUniform3f(u.uSkyZenith, environment.skyZenith[0], environment.skyZenith[1], environment.skyZenith[2])
    }
    if (u.uSkyHorizon >= 0) {
      GLES32.glUniform3f(u.uSkyHorizon, environment.skyHorizon[0], environment.skyHorizon[1], environment.skyHorizon[2])
    }
    if (u.uNightFactor >= 0) GLES32.glUniform1f(u.uNightFactor, environment.nightFactor)
    if (u.uShadowStrength >= 0) GLES32.glUniform1f(u.uShadowStrength, environment.shadowStrength)
    if (u.uExposure >= 0) GLES32.glUniform1f(u.uExposure, environment.exposure)

    if (!preset.useFastShader) {
      GLES32.glUniformMatrix4fv(u.uLightSpaceMatrix, 1, false, lightSpaceMatrix, 0)
      GLES32.glUniform1f(u.uTime, frame.elapsedTime)
      GLES32.glUniform1i(u.uUseDynamicShadows, if (dynamicShadowActive) 1 else 0)
      GLES32.glUniform1i(u.uUseReflections, if (preset.useReflections) 1 else 0)
      GLES32.glUniform1i(u.uEnhancedAmbient, if (preset != GraphicsPreset.LEVE) 1 else 0)
      if (dynamicShadowActive && shadowDepthTex != 0) {
        GLES32.glActiveTexture(GLES32.GL_TEXTURE0)
        GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, shadowDepthTex)
        GLES32.glUniform1i(u.uShadowMap, 0)
        GLES32.glUniform1f(u.uShadowTexelSize, 1f / currentShadowSize.coerceAtLeast(512))
      }
    }

    if (customPlazaGlb != null) {
      val glb = customPlazaGlb!!
      GLES32.glUniform1i(activeUUseVertColor, 0)
      drawPart(glb.mesh, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, glb.baseColor[0], glb.baseColor[1], glb.baseColor[2], MaterialKind.MATTE_PLASTER, 0f)
    } else {
      // Mundo estático em chunks espaciais: só os visíveis (frustum +
      // distância/neblina). O chunk do chão tem raio gigante e sempre entra.
      GLES32.glUniform1i(activeUUseVertColor, 1)
      GLES32.glUniformMatrix4fv(activeUModel, 1, false, identityMatrix, 0)
      for (chunk in staticChunks) {
        val dx = chunk.centerX - frame.cameraPos.x
        val dz = chunk.centerZ - frame.cameraPos.z
        val reach = preset.fogEnd + chunk.radius
        if (dx * dx + dz * dz > reach * reach) continue
        if (!cameraFrustum.intersectsSphere(chunk.centerX, chunk.centerY, chunk.centerZ, chunk.radius)) continue
        chunk.mesh.draw()
        staticChunksDrawn++
      }
      GLES32.glUniform1i(activeUUseVertColor, 0)
    }

    // Cidades novas (modelos .rgm) com frustum + distancia/neblina
    if (modelChunks.isNotEmpty()) {
      GLES32.glUniform1i(activeUUseVertColor, 1)
      GLES32.glUniformMatrix4fv(activeUModel, 1, false, identityMatrix, 0)
      for (chunk in modelChunks) {
        val dx = chunk.centerX - frame.cameraPos.x
        val dz = chunk.centerZ - frame.cameraPos.z
        val reach = preset.fogEnd + chunk.radius
        if (dx * dx + dz * dz > reach * reach) continue
        if (!cameraFrustum.intersectsSphere(chunk.centerX, chunk.centerY, chunk.centerZ, chunk.radius)) continue
        chunk.mesh.draw()
        modelChunksDrawn++
      }
      GLES32.glUniform1i(activeUUseVertColor, 0)
    }

    val mz = world.monumentCenter.z
    val bob = sin(frame.elapsedTime * 2.1f) * 0.14f
    val heartSpin = sin(frame.elapsedTime * 0.65f) * 14f
    GLES32.glDisable(GLES32.GL_CULL_FACE)
    drawPart(heartMesh, 0f, 3.65f + bob, mz, 0f, heartSpin, 0f, 2.05f, 2.05f, 2.05f, 1.0f, 0.36f, 0.66f, MaterialKind.EMISSIVE_NEON, 0.76f)
    GLES32.glEnable(GLES32.GL_CULL_FACE)

    drawPart(torusMesh, 0f, 3.65f, mz, 0f, 24f, 28f, 4.95f, 4.95f, 4.95f, 0.94f, 0.94f, 0.96f, MaterialKind.CAR_METALLIC, 0.18f)
    drawPart(torusMesh, 0f, 3.65f, mz, 0f, -24f, -28f, 4.95f, 4.95f, 4.95f, 0.94f, 0.94f, 0.96f, MaterialKind.CAR_METALLIC, 0.18f)

    frameTimeSec = frame.elapsedTime
    renderAnimatedFountain(frame.elapsedTime, preset.useFastShader)
    renderWaterSurfaces(frame)
    renderElevator(frame)

    val maxDistSq = preset.viewDistance * preset.viewDistance
    val npcSimplifiedDistSq = preset.npcSimplifiedDistance * preset.npcSimplifiedDistance
    for (v in frame.vehicles) {
      val dx = v.position.x - frame.cameraPos.x
      val dz = v.position.z - frame.cameraPos.z
      val distSq = dx * dx + dz * dz
      if (distSq > maxDistSq) continue
      // Carro do jogador nunca é cortado; os outros passam pelo frustum.
      if (!v.isOccupiedByPlayer &&
        !cameraFrustum.intersectsSphere(v.position.x, v.position.y + 1f, v.position.z, 4.5f)
      ) {
        continue
      }
      val detail = distSq <= preset.vehicleDetailDistance * preset.vehicleDetailDistance
      renderVehicle(v, preset.useFastShader, detail)
    }

    for (npc in frame.npcs) {
      val dx = npc.position.x - frame.cameraPos.x
      val dz = npc.position.z - frame.cameraPos.z
      val distSq = dx * dx + dz * dz
      if (distSq > maxDistSq) continue
      if (!cameraFrustum.intersectsSphere(npc.position.x, npc.position.y + 0.9f, npc.position.z, 2.2f)) continue
      val simplified = distSq > npcSimplifiedDistSq
      renderNpc(npc, simplified)
    }

    for (rp in frame.remotePlayers) {
      val dx = rp.position.x - frame.cameraPos.x
      val dz = rp.position.z - frame.cameraPos.z
      val distSq = dx * dx + dz * dz
      if (distSq > maxDistSq) continue
      if (!cameraFrustum.intersectsSphere(rp.position.x, rp.position.y + 0.9f, rp.position.z, 4.5f)) continue
      val simplified = distSq > npcSimplifiedDistSq
      renderRemotePlayer(rp, preset.useFastShader, simplified, frame.vehicles)
    }

    // Rastros dos tiros da Sexta Feira
    for (tracer in frame.tracers) {
      val mx = (tracer.from.x + tracer.to.x) * 0.5f
      val my = (tracer.from.y + tracer.to.y) * 0.5f
      val mz2 = (tracer.from.z + tracer.to.z) * 0.5f
      val tdx = tracer.to.x - tracer.from.x
      val tdz = tracer.to.z - tracer.from.z
      val len = sqrt(tdx * tdx + tdz * tdz).coerceAtLeast(0.1f)
      val yaw = atan2(tdx, tdz) * (180f / PI.toFloat())
      drawPart(cubeMesh, mx, my, mz2, 0f, yaw, 0f, 0.045f, 0.045f, len, 1.0f, 0.78f, 0.30f, MaterialKind.EMISSIVE_NEON, 1.2f)
    }

    // 2.6: protagonista aparece sentado no banco (motorista/passageiro)
    val playerSeatPos = frame.player.vehicleId?.let { vid ->
      frame.vehicles.firstOrNull { it.id == vid }?.let { v ->
        VehicleSeats.seatWorldPosition(v, frame.player.vehicleSeat.coerceAtLeast(0))
      }
    }
    renderProtagonist(frame.player, playerSeatPos)

    renderMonumentSign()
  }


  /** Superficie animada do lago e dos rios + anel de espuma ao nadar (2.2). */
  private fun renderWaterSurfaces(frame: GameSimulation.RenderFrame) {
    val t = frame.elapsedTime
    for (zone in world.waterZones) {
      val cx = (zone.minX + zone.maxX) * 0.5f
      val cz = (zone.minZ + zone.maxZ) * 0.5f
      val dx = cx - frame.cameraPos.x
      val dz = cz - frame.cameraPos.z
      if (dx * dx + dz * dz > 260f * 260f) continue
      val w = zone.maxX - zone.minX
      val d = zone.maxZ - zone.minZ
      val zoneRadius = sqrt(w * w + d * d) * 0.5f
      if (!cameraFrustum.intersectsSphere(cx, zone.surfaceY, cz, zoneRadius)) continue
      val shimmer = 0.05f * sin(t * 2.6f + cx * 0.05f)
      drawPart(cubeMesh, cx, zone.surfaceY, cz, 0f, 0f, 0f, w, 0.05f, d,
        0.14f, 0.55f + shimmer, 0.78f + shimmer, MaterialKind.GLASS_STOREFRONT, 0.18f)
      // Linhas de espuma deslizando no sentido do fluxo
      val alongZ = d > w
      for (i in 0 until 5) {
        val flow = ((t * 1.6f + i * 37.0f) % 90f) - 45f
        if (alongZ) {
          val fz = cz + flow * (d / 110f)
          if (fz < zone.minZ + 2f || fz > zone.maxZ - 2f) continue
          drawPart(cubeMesh, cx + sin(i * 2.7f) * w * 0.28f, zone.surfaceY + 0.035f, fz,
            0f, 0f, 0f, w * 0.42f, 0.02f, 0.22f, 0.85f, 0.95f, 1.0f, MaterialKind.EMISSIVE_NEON, 0.22f)
        } else {
          val fx = cx + flow * (w / 110f)
          if (fx < zone.minX + 2f || fx > zone.maxX - 2f) continue
          drawPart(cubeMesh, fx, zone.surfaceY + 0.035f, cz + sin(i * 2.7f) * d * 0.28f,
            0f, 0f, 0f, 0.22f, 0.02f, d * 0.42f, 0.85f, 0.95f, 1.0f, MaterialKind.EMISSIVE_NEON, 0.22f)
        }
      }
    }
    // Espuma/bolhas ao redor de carro afundando (2.3)
    for (v in frame.vehicles) {
      if (v.sinkDepth < 0.08f) continue
      val zone = world.waterZones.firstOrNull { it.contains(v.position.x, v.position.z) } ?: continue
      for (i in 0 until 12) {
        val ang = t * 2.3f + i * (PI.toFloat() * 2f / 12f)
        val radius = 1.55f + 0.35f * sin(t * 3.1f + i * 1.7f)
        drawPart(sphereMesh, v.position.x + cos(ang) * radius, zone.surfaceY + 0.04f,
          v.position.z + sin(ang) * radius * 1.35f,
          0f, 0f, 0f, 0.34f, 0.10f, 0.34f, 0.92f, 0.98f, 1.0f, MaterialKind.EMISSIVE_NEON, 0.32f)
      }
    }
    // Anel de espuma ao redor do jogador nadando
    if (frame.player.posture == PlayerPosture.SWIMMING) {
      val px = frame.player.position.x
      val pz = frame.player.position.z
      val py = frame.player.position.y + 0.32f
      for (i in 0 until 10) {
        val ang = t * 1.8f + i * (PI.toFloat() * 2f / 10f)
        val radius = 0.75f + 0.18f * sin(t * 3.4f + i)
        drawPart(sphereMesh, px + cos(ang) * radius, py, pz + sin(ang) * radius,
          0f, 0f, 0f, 0.30f, 0.10f, 0.30f, 0.92f, 0.98f, 1.0f, MaterialKind.EMISSIVE_NEON, 0.30f)
      }
    }
  }

  /** Elevador fisico (2.2): portas deslizantes nos 3 halls + cabine detalhada. */
  private fun renderElevator(frame: GameSimulation.RenderFrame) {
    val elev = frame.elevator
    val t = frame.elapsedTime
    val steel = floatArrayOf(0.72f, 0.75f, 0.80f)
    val steelDark = floatArrayOf(0.42f, 0.46f, 0.52f)

    fun doorPair(cx: Float, open01: Float, baseY: Float, xOff: Float = -1.56f) {
      // Duas folhas de aco escovado deslizando para os lados
      val slide = open01 * 0.92f
      for (side in -1..1 step 2) {
        val zc = 46f + side * (0.475f + slide)
        drawPart(cubeMesh, cx + xOff, baseY + 1.42f, zc, 0f, 0f, 0f, 0.09f, 2.84f, 0.95f,
          steel[0], steel[1], steel[2], MaterialKind.CAR_METALLIC, 0f)
        drawPart(cubeMesh, cx + xOff - 0.06f, baseY + 1.42f, zc, 0f, 0f, 0f, 0.03f, 2.60f, 0.10f,
          steelDark[0], steelDark[1], steelDark[2], MaterialKind.CAR_METALLIC, 0f)
        drawPart(cubeMesh, cx + xOff - 0.06f, baseY + 2.55f, zc, 0f, 0f, 0f, 0.03f, 0.10f, 0.70f,
          0.95f, 0.78f, 0.35f, MaterialKind.EMISSIVE_NEON, 0.35f)
      }
    }

    // Portas + indicador + botao em cada hall
    for (floor in ElevatorLayout.floors) {
      val dock = ElevatorLayout.dockCenter(floor)
      val dx = dock.x - frame.cameraPos.x
      val dz = dock.z - frame.cameraPos.z
      if (dx * dx + dz * dz > 90f * 90f) continue
      val cabinHere = elev.floor == floor && elev.phase != ElevatorPhase.MOVING
      doorPair(dock.x, if (cabinHere) elev.doorOpen else 0f, 0f)
      // Indicador acima da porta: acende no andar atual / pisca em viagem
      val isCurrent = elev.displayFloor.toInt() == floor
      val blink = if (elev.phase == ElevatorPhase.MOVING) (sin(t * 8f) > 0f) else true
      val lit = isCurrent && blink
      drawPart(cubeMesh, dock.x - 1.66f, 3.42f, 46f, 0f, 0f, 0f, 0.06f, 0.34f, 1.15f,
        if (lit) 1.0f else 0.16f, if (lit) 0.72f else 0.17f, if (lit) 0.22f else 0.20f,
        MaterialKind.EMISSIVE_NEON, if (lit) 0.95f else 0.05f)
      // Setas de direcao
      if (elev.phase == ElevatorPhase.MOVING) {
        val goingUp = elev.targetFloor > elev.floor
        drawPart(cubeMesh, dock.x - 1.66f, 3.42f, 46f + if (goingUp) 0.85f else -0.85f,
          0f, 0f, if (goingUp) 0f else 180f, 0.06f, 0.30f, 0.30f,
          0.30f, 0.95f, 0.45f, MaterialKind.EMISSIVE_NEON, 0.9f)
      }
      // Botao de chamada (acende quando o elevador vem/abre aqui)
      val callLit = cabinHere || (elev.phase == ElevatorPhase.MOVING && elev.targetFloor == floor)
      drawPart(cubeMesh, dock.x - 1.95f, 1.35f, 43.55f, 0f, 0f, 0f, 0.10f, 0.42f, 0.26f,
        steelDark[0], steelDark[1], steelDark[2], MaterialKind.CAR_METALLIC, 0f)
      drawPart(sphereMesh, dock.x - 2.02f, 1.42f, 43.55f, 0f, 0f, 0f, 0.13f, 0.13f, 0.13f,
        if (callLit) 1.0f else 0.35f, if (callLit) 0.75f else 0.36f, 0.20f,
        MaterialKind.EMISSIVE_NEON, if (callLit) 1.0f else 0.10f)
    }

    // Cabine (2.3: na viagem ela sobe/desce fechada dentro do poco e
    // NAO e desenhada para quem esta fora — nada de cabine andando
    // pelos predios; quem esta dentro ve so o interior fechado)
    val cx = elev.cabinCenter.x
    val cy = elev.cabinCenter.y
    val cdx = cx - frame.cameraPos.x
    val cdz = 46f - frame.cameraPos.z
    if (cdx * cdx + cdz * cdz > 90f * 90f) return
    val cameraInsideCabin = frame.cameraPos.x in (cx - 1.7f)..(cx + 1.7f) &&
      frame.cameraPos.z in 44.3f..47.7f &&
      frame.cameraPos.y in (cy - 0.2f)..(cy + 3.2f)
    val playerInsideCabin = frame.player.position.x in (cx - 1.7f)..(cx + 1.7f) &&
      frame.player.position.z in 44.3f..47.7f
    if (elev.phase == ElevatorPhase.MOVING && !cameraInsideCabin && !playerInsideCabin) return
    val wall = floatArrayOf(0.80f, 0.78f, 0.72f)
    val wood = floatArrayOf(0.42f, 0.28f, 0.17f)
    // Piso xadrez da cabine
    drawPart(cubeMesh, cx, cy + 0.10f, 46f, 0f, 0f, 0f, 3.15f, 0.08f, 3.15f,
      0.22f, 0.23f, 0.28f, MaterialKind.MATTE_PLASTER, 0f)
    drawPart(cubeMesh, cx, cy + 0.145f, 46f, 0f, 0f, 0f, 2.2f, 0.02f, 2.2f,
      0.55f, 0.16f, 0.20f, MaterialKind.MATTE_PLASTER, 0f)
    // Teto com luz
    drawPart(cubeMesh, cx, cy + 3.05f, 46f, 0f, 0f, 0f, 3.15f, 0.12f, 3.15f,
      wall[0], wall[1], wall[2], MaterialKind.MATTE_PLASTER, 0f)
    drawPart(cubeMesh, cx, cy + 2.97f, 46f, 0f, 0f, 0f, 1.7f, 0.05f, 1.7f,
      1.0f, 0.96f, 0.86f, MaterialKind.EMISSIVE_NEON, 0.85f)
    // Parede do fundo (leste) com espelho e painel de madeira
    drawPart(cubeMesh, cx + 1.52f, cy + 1.55f, 46f, 0f, 0f, 0f, 0.12f, 3.0f, 3.15f,
      wall[0], wall[1], wall[2], MaterialKind.MATTE_PLASTER, 0f)
    drawPart(cubeMesh, cx + 1.44f, cy + 1.95f, 46f, 0f, 0f, 0f, 0.04f, 1.35f, 2.15f,
      0.62f, 0.78f, 0.88f, MaterialKind.CAR_METALLIC, 0.22f)
    drawPart(cubeMesh, cx + 1.44f, cy + 0.75f, 46f, 0f, 0f, 0f, 0.04f, 0.95f, 2.85f,
      wood[0], wood[1], wood[2], MaterialKind.MATTE_PLASTER, 0f)
    // Paredes laterais norte/sul com corrimão
    for (side in -1..1 step 2) {
      val zc = 46f + side * 1.52f
      drawPart(cubeMesh, cx, cy + 1.55f, zc, 0f, 0f, 0f, 3.15f, 3.0f, 0.12f,
        wall[0], wall[1], wall[2], MaterialKind.MATTE_PLASTER, 0f)
      drawPart(cubeMesh, cx, cy + 0.75f, 46f + side * 1.44f, 0f, 0f, 0f, 2.85f, 0.95f, 0.04f,
        wood[0], wood[1], wood[2], MaterialKind.MATTE_PLASTER, 0f)
      drawPart(cylinderMesh, cx, cy + 1.02f, 46f + side * 1.36f, 0f, 0f, 90f, 0.07f, 2.7f, 0.07f,
        steel[0], steel[1], steel[2], MaterialKind.CAR_METALLIC, 0f)
    }
    // Painel interno de botoes (T / 3 / 5) perto da porta, lado sul
    drawPart(cubeMesh, cx - 1.38f, cy + 1.45f, 44.78f, 0f, 0f, 0f, 0.10f, 1.15f, 0.42f,
      steelDark[0], steelDark[1], steelDark[2], MaterialKind.CAR_METALLIC, 0f)
    val panelFloors = listOf(5, 3, 0)
    for ((i, floor) in panelFloors.withIndex()) {
      val by = cy + 1.78f - i * 0.34f
      val lit = elev.targetFloor == floor || (elev.phase != ElevatorPhase.MOVING && elev.floor == floor)
      drawPart(cylinderMesh, cx - 1.46f, by, 44.78f, 0f, 0f, 90f, 0.16f, 0.06f, 0.16f,
        if (lit) 1.0f else 0.55f, if (lit) 0.72f else 0.57f, if (lit) 0.20f else 0.60f,
        MaterialKind.EMISSIVE_NEON, if (lit) 0.95f else 0.08f)
    }
    // Indicador interno acima da porta
    drawPart(cubeMesh, cx - 1.50f, cy + 2.82f, 46f, 0f, 0f, 0f, 0.06f, 0.30f, 1.0f,
      1.0f, 0.72f, 0.22f, MaterialKind.EMISSIVE_NEON, 0.85f)
    // Parede oeste fechada ao redor das portas (sem frestas para o poco)
    for (side in -1..1 step 2) {
      drawPart(cubeMesh, cx - 1.52f, cy + 1.55f, 46f + side * 1.28f, 0f, 0f, 0f, 0.12f, 3.0f, 0.62f,
        wall[0], wall[1], wall[2], MaterialKind.MATTE_PLASTER, 0f)
    }
    drawPart(cubeMesh, cx - 1.52f, cy + 2.96f, 46f, 0f, 0f, 0f, 0.12f, 0.28f, 3.15f,
      wall[0], wall[1], wall[2], MaterialKind.MATTE_PLASTER, 0f)
    // Luzes do poco passando na viagem (sensacao de subir/descer)
    if (elev.phase == ElevatorPhase.MOVING) {
      for (i in 0 until 4) {
        val ly = cy + 0.35f + ((i * 0.85f - elev.rideOffsetY * 1.6f) % 3.4f + 3.4f) % 3.4f
        if (ly > cy + 2.95f) continue
        for (side in -1..1 step 2) {
          drawPart(cubeMesh, cx - 1.44f, ly, 46f + side * 1.02f, 0f, 0f, 0f, 0.04f, 0.16f, 0.10f,
            1.0f, 0.80f, 0.40f, MaterialKind.EMISSIVE_NEON, 0.8f)
        }
      }
    }
    // Portas internas sincronizadas com as do hall
    doorPair(cx, elev.doorOpen, cy, xOff = -1.44f)
  }

  private fun renderAnimatedFountain(elapsedTime: Float, fastMode: Boolean) {
    val fx = world.fountainCenter.x
    val fz = world.fountainCenter.z
    val shimmer = 0.08f * sin(elapsedTime * 3.2f)

    // Shimmering turquoise pool water & upper bowl water
    drawPart(
      cubeMesh,
      fx, 0.38f, fz,
      0f, 0f, 0f,
      4.92f, 0.06f, 4.92f,
      0.16f, 0.68f + shimmer, 0.88f + shimmer * 0.5f,
      MaterialKind.GLASS_STOREFRONT,
      0.26f,
    )
    drawPart(
      cubeMesh,
      fx, 0.39f, fz,
      0f, 45f, 0f,
      4.45f, 0.05f, 4.45f,
      0.18f, 0.72f + shimmer, 0.90f,
      MaterialKind.GLASS_STOREFRONT,
      0.26f,
    )
    drawPart(
      cubeMesh,
      fx, 1.00f, fz,
      0f, 0f, 0f,
      1.95f, 0.05f, 1.95f,
      0.24f, 0.78f + shimmer, 0.95f,
      MaterialKind.GLASS_STOREFRONT,
      0.30f,
    )

    // Central sparkling vertical water plume
    val plumeCount = if (fastMode) 3 else 5
    for (i in 0 until plumeCount) {
      val phase = (elapsedTime * 1.45f + i.toFloat() / plumeCount) % 1.0f
      val py = 1.32f + sin(phase * PI.toFloat()) * 0.58f
      val dropScale = 0.14f + 0.06f * (1f - phase)
      drawPart(
        sphereMesh,
        fx, py, fz,
        0f, 0f, 0f,
        dropScale, dropScale * 1.5f, dropScale,
        0.84f, 0.96f, 1.00f,
        MaterialKind.EMISSIVE_NEON,
        0.55f,
      )
    }

    // Arcing radial water jets splashing into the main basin
    val jetArms = if (fastMode) 4 else 8
    val dropletsPerArm = if (fastMode) 2 else 3
    for (arm in 0 until jetArms) {
      val angle = (2f * PI.toFloat() * arm) / jetArms
      val dx = cos(angle)
      val dz = sin(angle)
      for (d in 0 until dropletsPerArm) {
        val t = (elapsedTime * 1.15f + arm * 0.17f + d.toFloat() / dropletsPerArm) % 1.0f
        val r = 0.35f + t * 1.55f
        val arcY = 1.18f + 0.42f * sin(t * PI.toFloat()) - t * 0.78f
        val sz = 0.11f * (1.0f - t * 0.35f)
        drawPart(
          sphereMesh,
          fx + dx * r, arcY, fz + dz * r,
          0f, 0f, 0f,
          sz, sz, sz,
          0.78f, 0.94f, 1.00f,
          MaterialKind.EMISSIVE_NEON,
          0.45f,
        )
      }
    }
  }

  private fun renderMonumentSign() {
    if (signProgram == 0 || signTextureId == 0) return
    val mz = world.monumentCenter.z
    GLES32.glDisable(GLES32.GL_CULL_FACE)
    GLES32.glUseProgram(signProgram)
    GLES32.glUniformMatrix4fv(uSignVp, 1, false, viewProjMatrix, 0)
    GLES32.glActiveTexture(GLES32.GL_TEXTURE0)
    GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, signTextureId)
    GLES32.glUniform1i(uSignTex, 0)

    // Large South-facing front marquee right under the glowing Redland heart
    Mat4.trs(0f, 1.02f, mz + 2.07f, 0f, 0f, 0f, 7.30f, 1.02f, 1f, modelMatrix)
    GLES32.glUniformMatrix4fv(uSignModel, 1, false, modelMatrix, 0)
    quadXyMesh.draw()

    // North-facing back marquee
    Mat4.trs(0f, 1.02f, mz - 2.07f, 0f, 180f, 0f, 7.30f, 1.02f, 1f, modelMatrix)
    GLES32.glUniformMatrix4fv(uSignModel, 1, false, modelMatrix, 0)
    quadXyMesh.draw()
    GLES32.glEnable(GLES32.GL_CULL_FACE)
  }

  private fun createMonumentSignTexture(): Int {
    val w = 1024
    val h = 256
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    // Deep burgundy-obsidian sign backdrop matching the monument pedestal
    canvas.drawColor(0xFF180711.toInt())

    // Vibrant pink radial heart glow behind the lettering
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = RadialGradient(
        w * 0.5f, h * 0.44f, w * 0.42f,
        intArrayOf(0x88FF4FA4.toInt(), 0x22FF4FA4, 0x00180711),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glowPaint)

    // Main title: REDLAND (extra bold, bright white with neon pink glow)
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFFFFFFFF.toInt()
      textSize = 124f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      textAlign = Paint.Align.CENTER
      letterSpacing = 0.08f
      setShadowLayer(18f, 0f, 0f, 0xFFFF4DA6.toInt())
    }
    canvas.drawText("REDLAND", w * 0.5f, 142f, titlePaint)

    // Subtitle: A CIDADE DO AMOR - REDGOV
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFFFFD6EC.toInt()
      textSize = 36f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      textAlign = Paint.Align.CENTER
      letterSpacing = 0.16f
    }
    canvas.drawText("A CIDADE DO AMOR - REDGOV", w * 0.5f, 206f, subPaint)

    val texIds = IntArray(1)
    GLES32.glGenTextures(1, texIds, 0)
    GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, texIds[0])
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_MIN_FILTER, GLES32.GL_LINEAR)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_MAG_FILTER, GLES32.GL_LINEAR)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_WRAP_S, GLES32.GL_CLAMP_TO_EDGE)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_WRAP_T, GLES32.GL_CLAMP_TO_EDGE)
    GLUtils.texImage2D(GLES32.GL_TEXTURE_2D, 0, bitmap, 0)
    GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, 0)
    bitmap.recycle()
    return texIds[0]
  }

  private fun drawPart(
    mesh: GpuMesh,
    tx: Float, ty: Float, tz: Float,
    rx: Float, ry: Float, rz: Float,
    sx: Float, sy: Float, sz: Float,
    r: Float, g: Float, b: Float,
    mat: MaterialKind,
    emissive: Float,
  ) {
    Mat4.trs(tx, ty, tz, rx, ry, rz, sx, sy, sz, modelMatrix)
    GLES32.glUniformMatrix4fv(activeUModel, 1, false, modelMatrix, 0)
    GLES32.glUniform3f(activeUBaseColor, r, g, b)
    GLES32.glUniform1f(activeUMatKind, mat.shaderId.toFloat())
    GLES32.glUniform1f(activeUEmissive, emissive)
    mesh.draw()
  }

  /**
   * [detail] = LOD de perto (2.8): longe, só carroceria + rodas; faróis,
   * halos, frisos e enfeites pequenos somem sem remover o veículo.
   * Chama de nitro e fumaça de dano continuam (são leitura de gameplay).
   */
  private fun renderVehicle(v: VehicleState, fastMode: Boolean, detail: Boolean = true) {
    val carKey = when (v.kind) {
      VehicleKind.CITY_SEDAN -> "sedan"
      VehicleKind.TAXI_SEDAN -> "taxi"
      VehicleKind.SPORT_COUPE -> "sedan-sports"
      VehicleKind.HATCHBACK -> "hatchback-sports"
      VehicleKind.SUV -> "suv"
      VehicleKind.POLICE -> "police"
      VehicleKind.AMBULANCE -> "ambulance"
      VehicleKind.VAN -> "van"
      VehicleKind.DELIVERY -> "delivery"
      VehicleKind.TRUCK -> "truck"
      VehicleKind.FIRETRUCK -> "firetruck"
      VehicleKind.LUXURY_SUV -> "suv-luxury"
      VehicleKind.RACE -> "race"
      VehicleKind.RACE_FUTURE -> "race-future"
    }
    val car = carMeshes[carKey]
    if (car != null) {
      val spec = car.spec
      val radW = v.yawDeg * (PI.toFloat() / 180f)
      val sinW = sin(radW)
      val cosW = cos(radW)
      GLES32.glUniform1i(activeUUseVertColor, 1)
      drawPart(car.body, v.position.x, v.position.y + spec.groundClearance, v.position.z,
        v.pitchDeg, v.yawDeg, v.rollDeg, 1f, 1f, 1f, 1f, 1f, 1f, MaterialKind.CAR_METALLIC, 0f)
      // 4 rodas: giram com a velocidade, dianteiras estercam
      for (idx in 0 until 4) {
        val lx = if (idx % 2 == 0) spec.wheelX else -spec.wheelX
        val lz = if (idx < 2) spec.wheelFrontZ else spec.wheelBackZ
        val wx = v.position.x + lx * cosW + lz * sinW
        val wz = v.position.z - lx * sinW + lz * cosW
        val steer = if (idx < 2) v.steerAngleDeg else 0f
        val wheelMesh = if (lx > 0f) car.wheelLeft else car.wheelRight
        drawPart(wheelMesh, wx, v.position.y + spec.wheelY, wz,
          v.wheelSpinDeg, v.yawDeg + steer, 0f, 1f, 1f, 1f, 1f, 1f, 1f, MaterialKind.MATTE_PLASTER, 0f)
      }
      GLES32.glUniform1i(activeUUseVertColor, 0)
      if (!fastMode && detail) {
        fun lightPart(lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, r: Float, g: Float, b: Float, emissive: Float) {
          drawPart(cubeMesh, v.position.x + lx * cosW + lz * sinW, v.position.y + ly,
            v.position.z - lx * sinW + lz * cosW, 0f, v.yawDeg, 0f, sx, sy, 0.07f,
            r, g, b, MaterialKind.EMISSIVE_NEON, emissive)
        }
        val frontZ = spec.length * 0.5f - 0.02f
        lightPart(-0.58f, 0.62f, frontZ, 0.34f, 0.16f, 1.0f, 0.96f, 0.78f, 0.85f)
        lightPart(0.58f, 0.62f, frontZ, 0.34f, 0.16f, 1.0f, 0.96f, 0.78f, 0.85f)
        lightPart(-0.58f, 0.64f, -frontZ, 0.34f, 0.15f, 1.0f, 0.16f, 0.16f, 0.75f)
        lightPart(0.58f, 0.64f, -frontZ, 0.34f, 0.15f, 1.0f, 0.16f, 0.16f, 0.75f)
        // Giroflex piscando: policia/ambulancia/bombeiros
        if (v.kind == VehicleKind.POLICE || v.kind == VehicleKind.AMBULANCE || v.kind == VehicleKind.FIRETRUCK) {
          val phase = sin(frameTimeSec * 9f) > 0f
          val topY = spec.groundClearance + spec.height + 0.07f
          lightPart(-0.34f, topY, 0.1f, 0.55f, 0.14f,
            if (phase) 1.0f else 0.25f, 0.12f, if (phase) 0.12f else 0.45f, if (phase) 1.3f else 0.35f)
          lightPart(0.34f, topY, 0.1f, 0.55f, 0.14f,
            if (phase) 0.20f else 0.25f, 0.35f, if (phase) 0.45f else 1.0f, if (phase) 0.35f else 1.3f)
        }
        if (v.kind == VehicleKind.TAXI_SEDAN) {
          val topY = spec.groundClearance + spec.height + 0.08f
          lightPart(0f, topY, -0.1f, 0.62f, 0.18f, 1.0f, 0.85f, 0.25f, 0.65f)
        }
        // 2.4: halo dos farois + faixa de lanterna nos modelos novos
        val glowR = if (v.kind == VehicleKind.RACE_FUTURE) 0.55f else 1.0f
        val glowG = if (v.kind == VehicleKind.RACE_FUTURE) 0.90f else 0.92f
        for (side in -1..1 step 2) {
          drawPart(sphereMesh,
            v.position.x + side * 0.58f * cosW + (frontZ + 0.62f) * sinW,
            v.position.y + 0.60f,
            v.position.z - side * 0.58f * sinW + (frontZ + 0.62f) * cosW,
            0f, v.yawDeg, 0f, 0.58f, 0.34f, 1.55f,
            glowR, glowG, 0.72f, MaterialKind.EMISSIVE_NEON, 0.16f)
        }
        if (v.kind == VehicleKind.LUXURY_SUV || v.kind == VehicleKind.RACE ||
          v.kind == VehicleKind.RACE_FUTURE
        ) {
          lightPart(0f, 0.66f, -frontZ - 0.01f, 1.25f, 0.09f, 1.0f, 0.14f, 0.14f, 0.95f)
          lightPart(0f, 0.64f, frontZ + 0.01f, 1.15f, 0.07f, glowR, glowG, 0.85f, 0.80f)
        }
        if (v.kind == VehicleKind.RACE_FUTURE) {
          // Underglow neon
          drawPart(cubeMesh, v.position.x, v.position.y + 0.07f, v.position.z,
            0f, v.yawDeg, 0f, spec.width * 0.92f, 0.05f, spec.length * 0.92f,
            0.15f, 0.85f, 1.0f, MaterialKind.EMISSIVE_NEON, 0.55f)
        }
      }
      // 2.4: chama de nitro. O renderer nao sabe se o nitro esta ativo
      // (VehicleState.nitro e o tanque), entao: esportivo rapido com o
      // tanque ja consumido (<99) ou velocidade muito alta = boost.
      val sportsKind = v.kind == VehicleKind.SPORT_COUPE ||
        v.kind == VehicleKind.HATCHBACK || v.kind == VehicleKind.LUXURY_SUV ||
        v.kind == VehicleKind.RACE || v.kind == VehicleKind.RACE_FUTURE
      val speedAbs = abs(v.speed)
      if (sportsKind && speedAbs > 13f && (v.nitro < 99f || speedAbs > 24f) &&
        !v.engineDead && v.sinkDepth < 0.1f
      ) {
        val intensity = ((speedAbs - 13f) / 16f).coerceIn(0.30f, 1.25f)
        val exhaustX = when (v.kind) {
          VehicleKind.RACE -> 0.22f
          VehicleKind.RACE_FUTURE -> 0.30f
          VehicleKind.LUXURY_SUV -> 0.62f
          else -> 0.55f
        }
        val rearZ = -spec.length * 0.5f
        for (side in -1..1 step 2) {
          val flicker = 0.85f + 0.30f * sin(frameTimeSec * 43f + side * 1.7f)
          val flameLen = (0.85f + intensity * 0.9f) * flicker
          val ex = v.position.x + side * exhaustX * cosW + rearZ * sinW
          val ez = v.position.z - side * exhaustX * sinW + rearZ * cosW
          // Cone externo azul + nucleo branco-ciano + particulas atras
          drawPart(cylinderMesh,
            ex - sinW * flameLen * 0.42f, v.position.y + 0.32f,
            ez - cosW * flameLen * 0.42f,
            90f, v.yawDeg, 0f, 0.20f * intensity + 0.08f, flameLen, 0.20f * intensity + 0.08f,
            0.20f, 0.55f, 1.0f, MaterialKind.EMISSIVE_NEON, 1.15f)
          drawPart(cylinderMesh,
            ex - sinW * flameLen * 0.30f, v.position.y + 0.32f,
            ez - cosW * flameLen * 0.30f,
            90f, v.yawDeg, 0f, 0.10f * intensity + 0.04f, flameLen * 0.72f, 0.10f * intensity + 0.04f,
            0.85f, 0.97f, 1.0f, MaterialKind.EMISSIVE_NEON, 1.5f)
          for (i in 0 until 3) {
            val back = flameLen * (0.75f + i * 0.38f) +
              0.22f * ((frameTimeSec * 3.1f + i * 0.37f) % 1f)
            val puff = (0.16f + i * 0.09f) * intensity
            drawPart(sphereMesh, ex - sinW * back, v.position.y + 0.32f + i * 0.05f,
              ez - cosW * back, 0f, v.yawDeg, 0f, puff, puff * 0.8f, puff * 1.7f,
              0.35f, 0.65f, 1.0f, MaterialKind.EMISSIVE_NEON, 0.65f - i * 0.16f)
          }
        }
      }
      // 2.4: fumaca de dano alto saindo do capo
      if (v.damage > 55f && !v.engineDead) {
        val hoodZ = spec.length * 0.30f
        for (i in 0 until 3) {
          val rise = (frameTimeSec * 0.55f + i * 0.34f) % 1f
          val puff = 0.28f + rise * 0.55f
          drawPart(sphereMesh,
            v.position.x + hoodZ * sinW + sin(frameTimeSec * 2f + i * 2.1f) * 0.12f,
            v.position.y + spec.groundClearance + spec.height * 0.72f + rise * 1.15f,
            v.position.z + hoodZ * cosW,
            0f, v.yawDeg, 0f, puff, puff * 0.85f, puff,
            0.32f, 0.32f, 0.34f, MaterialKind.MATTE_PLASTER, 0f)
        }
      }
      return
    }
    if (customCarGlb != null) {
      val glb = customCarGlb!!
      drawPart(glb.mesh, v.position.x, v.position.y, v.position.z, v.pitchDeg, v.yawDeg, v.rollDeg, 1f, 1f, 1f, v.colorRgb[0], v.colorRgb[1], v.colorRgb[2], MaterialKind.CAR_METALLIC, 0f)
      return
    }

    val rad = v.yawDeg * (PI.toFloat() / 180f)
    val sinY = sin(rad)
    val cosY = cos(rad)
    val px = v.position.x
    val py = v.position.y
    val pz = v.position.z

    drawPart(cubeMesh, px, py + 0.56f, pz, v.pitchDeg, v.yawDeg, v.rollDeg, 1.92f, 0.58f, 4.15f, v.colorRgb[0], v.colorRgb[1], v.colorRgb[2], MaterialKind.CAR_METALLIC, 0f)
    drawPart(cubeMesh, px - 0.15f * sinY, py + 1.06f, pz - 0.15f * cosY, v.pitchDeg, v.yawDeg, v.rollDeg, 1.68f, 0.52f, 2.10f, 0.16f, 0.22f, 0.28f, MaterialKind.GLASS_STOREFRONT, 0f)
    drawPart(cubeMesh, px - 0.15f * sinY, py + 1.34f, pz - 0.15f * cosY, v.pitchDeg, v.yawDeg, v.rollDeg, 1.62f, 0.08f, 1.90f, v.colorRgb[0], v.colorRgb[1], v.colorRgb[2], MaterialKind.CAR_METALLIC, 0f)

    // Detalhes que tiram o aspecto de caixa: capo inclinado, para-choques,
    // grade, espelhos, frisos de porta, placa, escapamento e aerofolio
    fun carPart(lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float, mat: MaterialKind, emissive: Float = 0f) {
      drawPart(
        cubeMesh,
        px + lx * cosY + lz * sinY, py + ly, pz - lx * sinY + lz * cosY,
        v.pitchDeg, v.yawDeg, v.rollDeg, sx, sy, sz, r, g, b, mat, emissive,
      )
    }
    val darkTrim = floatArrayOf(0.10f, 0.11f, 0.14f)
    if (detail) {
    carPart(0f, 0.78f, 1.72f, 1.80f, 0.20f, 0.85f, v.colorRgb[0] * 0.92f, v.colorRgb[1] * 0.92f, v.colorRgb[2] * 0.92f, MaterialKind.CAR_METALLIC) // capo
    carPart(0f, 0.38f, 2.12f, 1.94f, 0.30f, 0.16f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.MATTE_PLASTER) // para-choque dianteiro
    carPart(0f, 0.38f, -2.12f, 1.94f, 0.30f, 0.16f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.MATTE_PLASTER) // traseiro
    carPart(0f, 0.62f, 2.10f, 1.05f, 0.20f, 0.08f, 0.16f, 0.18f, 0.22f, MaterialKind.CAR_METALLIC) // grade
    carPart(0f, 0.44f, -2.21f, 0.52f, 0.16f, 0.04f, 0.94f, 0.94f, 0.96f, MaterialKind.MATTE_PLASTER) // placa
    carPart(-0.62f, 0.24f, -2.18f, 0.14f, 0.12f, 0.22f, 0.55f, 0.58f, 0.62f, MaterialKind.CAR_METALLIC) // escapamento
    carPart(-1.02f, 1.08f, 0.72f, 0.12f, 0.18f, 0.28f, v.colorRgb[0], v.colorRgb[1], v.colorRgb[2], MaterialKind.CAR_METALLIC) // espelho esq
    carPart(1.02f, 1.08f, 0.72f, 0.12f, 0.18f, 0.28f, v.colorRgb[0], v.colorRgb[1], v.colorRgb[2], MaterialKind.CAR_METALLIC) // espelho dir
    carPart(-0.97f, 0.72f, 0.1f, 0.04f, 0.06f, 2.5f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.MATTE_PLASTER) // friso esq
    carPart(0.97f, 0.72f, 0.1f, 0.04f, 0.06f, 2.5f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.MATTE_PLASTER) // friso dir
    carPart(-0.97f, 0.30f, 0f, 0.05f, 0.18f, 2.7f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.MATTE_PLASTER) // saia lateral
    carPart(0.97f, 0.30f, 0f, 0.05f, 0.18f, 2.7f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.MATTE_PLASTER)
    if (v.kind == com.example.game.model.VehicleKind.SPORT_COUPE ||
      v.kind == com.example.game.model.VehicleKind.RACE ||
      v.kind == com.example.game.model.VehicleKind.RACE_FUTURE
    ) {
      carPart(0f, 1.02f, -1.95f, 1.70f, 0.08f, 0.42f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.CAR_METALLIC) // aerofolio
      carPart(-0.65f, 0.88f, -1.95f, 0.10f, 0.24f, 0.30f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.MATTE_PLASTER)
      carPart(0.65f, 0.88f, -1.95f, 0.10f, 0.24f, 0.30f, darkTrim[0], darkTrim[1], darkTrim[2], MaterialKind.MATTE_PLASTER)
    }
    if (v.kind == com.example.game.model.VehicleKind.TAXI_SEDAN) {
      carPart(0f, 1.48f, -0.15f, 0.62f, 0.20f, 0.30f, 1.0f, 0.85f, 0.25f, MaterialKind.EMISSIVE_NEON, 0.65f) // luminoso taxi
    }
    }

    if (!fastMode && detail) {
      val hOffZ = 2.08f
      drawPart(cubeMesh, px - 0.62f * cosY + hOffZ * sinY, py + 0.58f, pz + 0.62f * sinY + hOffZ * cosY, 0f, v.yawDeg, 0f, 0.36f, 0.18f, 0.08f, 1.0f, 0.96f, 0.78f, MaterialKind.EMISSIVE_NEON, 0.85f)
      drawPart(cubeMesh, px + 0.62f * cosY + hOffZ * sinY, py + 0.58f, pz - 0.62f * sinY + hOffZ * cosY, 0f, v.yawDeg, 0f, 0.36f, 0.18f, 0.08f, 1.0f, 0.96f, 0.78f, MaterialKind.EMISSIVE_NEON, 0.85f)
      drawPart(cubeMesh, px - 0.62f * cosY - hOffZ * sinY, py + 0.60f, pz + 0.62f * sinY - hOffZ * cosY, 0f, v.yawDeg, 0f, 0.36f, 0.16f, 0.08f, 1.0f, 0.18f, 0.18f, MaterialKind.EMISSIVE_NEON, 0.75f)
      drawPart(cubeMesh, px + 0.62f * cosY - hOffZ * sinY, py + 0.60f, pz - 0.62f * sinY - hOffZ * cosY, 0f, v.yawDeg, 0f, 0.36f, 0.16f, 0.08f, 1.0f, 0.18f, 0.18f, MaterialKind.EMISSIVE_NEON, 0.75f)
    }

    for (idx in 0 until 4) {
      val lx = if (idx % 2 == 0) -0.92f else 0.92f
      val lz = if (idx < 2) 1.32f else -1.32f
      val wx = px + lx * cosY + lz * sinY
      val wz = pz - lx * sinY + lz * cosY
      val steer = if (idx < 2) v.steerAngleDeg else 0f
      drawPart(cylinderMesh, wx, py + 0.34f, wz, v.wheelSpinDeg, v.yawDeg + steer, 90f, 0.64f, 0.26f, 0.64f, 0.12f, 0.13f, 0.15f, MaterialKind.MATTE_PLASTER, 0f)
      if (!fastMode && detail) {
        drawPart(cylinderMesh, wx, py + 0.34f, wz, v.wheelSpinDeg, v.yawDeg + steer, 90f, 0.36f, 0.28f, 0.36f, 0.78f, 0.80f, 0.84f, MaterialKind.CAR_METALLIC, 0f)
      }
    }
  }

  /** Pose skinned resolvida de uma postura (2.4). Reusado, sem alocacao. */
  private class CharPose {
    var clip = "idle"
    var clipTime = 0f
    var loop = true
    var blendClip: String? = null
    var blendTime = 0f
    var blendWeight = 0f
    var pitchDeg = 0f
    var rollDeg = 0f
    var yOffset = 0f
    var forwardOffset = 0f
  }

  private val poseTmp = CharPose()
  private val npcBodies = arrayOf("medium", "feminine", "small", "large")
  private val npcSkins = arrayOf(
    "adventurer", "criminal-masculine", "skater-masculine",
    "skater-feminine", "cyborg-feminine",
  )
  private val clerkUniforms = arrayOf(
    floatArrayOf(1.05f, 1.05f, 1.08f), // branco
    floatArrayOf(0.55f, 0.72f, 1.10f), // azul
    floatArrayOf(0.60f, 1.02f, 0.72f), // verde
    floatArrayOf(1.08f, 0.72f, 0.55f), // laranja
    floatArrayOf(0.72f, 0.60f, 1.05f), // roxo
  )
  private val basisTmp = FloatArray(9)
  private val gunBasisTmp = FloatArray(9)

  /**
   * Clipes/transform de cada postura (2.4) — NENHUMA postura usa o boneco
   * procedural quando o asset skinned carrega. Medido no asset medium
   * (altura 1.75, quadril idle 0.54, crouch final quadril 0.32/topo 1.36,
   * death cai para tras com cabeca em z=-1.26):
   * - PRONE: corpo pitch 80 (cabeca a frente, +Z), walk+punch = engatinhar;
   *   raiz recuada -0.72 p/ o corpo centrar na posicao, y+0.26 (barriga no chao).
   * - SWIMMING: pitch 76, walk (pernada) + attack (bracada); position.y ja e
   *   surfaceY-0.30, y+0.18 deixa cabeca/ombros fora e tronco na superficie.
   * - SITTING: idle->crouch 0.75 (quadril 0.37) + y+0.14 = quadril 0.51 sobre
   *   o assento do banco (topo 0.52); comendo troca p/ crouch+punch.
   * - EATING: idle+attack, comida na mao (holdFood no chamador).
   */
  private fun fillPosturePose(
    posture: PlayerPosture,
    animTime: Float,
    eating: Boolean,
  ): CharPose {
    val p = poseTmp
    p.clip = "idle"; p.clipTime = animTime; p.loop = true
    p.blendClip = null; p.blendTime = 0f; p.blendWeight = 0f
    p.pitchDeg = 0f; p.rollDeg = 0f; p.yOffset = 0f; p.forwardOffset = 0f
    when (posture) {
      PlayerPosture.RUN -> { p.clip = "run"; p.clipTime = animTime * 1.9f }
      PlayerPosture.WALK -> { p.clip = "walk"; p.clipTime = animTime * 1.6f }
      PlayerPosture.CROUCH -> { p.clip = "crouch"; p.clipTime = 10f; p.loop = false }
      PlayerPosture.JUMP -> { p.clip = "jump"; p.clipTime = 0.25f; p.loop = false }
      PlayerPosture.EATING -> {
        p.blendClip = "attack"; p.blendTime = animTime * 1.15f
        p.blendWeight = 0.48f; p.pitchDeg = 3f
      }
      PlayerPosture.SITTING -> {
        p.pitchDeg = 4f; p.forwardOffset = -0.08f
        if (eating) {
          p.clip = "crouch"; p.clipTime = 0.40f
          p.blendClip = "punch"; p.blendTime = animTime * 1.25f
          p.blendWeight = 0.42f; p.yOffset = 0.12f
        } else {
          p.blendClip = "crouch"; p.blendTime = 0.42f
          p.blendWeight = 0.75f; p.loop = false; p.yOffset = 0.14f
        }
      }
      PlayerPosture.PRONE -> {
        p.clip = "walk"; p.clipTime = animTime * 1.15f
        p.blendClip = "punch"; p.blendTime = animTime * 1.15f + 0.2f
        p.blendWeight = 0.38f
        p.pitchDeg = 80f; p.rollDeg = sin(animTime * 7f) * 5f
        p.yOffset = 0.26f; p.forwardOffset = -0.72f
      }
      PlayerPosture.SWIMMING -> {
        p.clip = "walk"; p.clipTime = animTime * 1.5f
        p.blendClip = "attack"; p.blendTime = animTime * 1.5f
        p.blendWeight = 0.50f
        p.pitchDeg = 76f + sin(animTime * 3.2f) * 3f
        p.rollDeg = sin(animTime * 2.6f) * 7f
        p.yOffset = 0.18f; p.forwardOffset = -0.68f
      }
      PlayerPosture.DRIVING, PlayerPosture.PASSENGER -> {
        // 2.7.1: pose sentada no carro (SkinnedCharacter.poseSeated via
        // seatedDriver no renderSkinned); estes valores sao o fallback
        // de blend se o caminho sentado nao for usado (crouch 1.0 igual
        // ao poseSeated p/ o topo da cabeca nao subir).
        p.pitchDeg = 3f; p.forwardOffset = -0.02f
        p.blendClip = "crouch"; p.blendTime = 0.42f
        p.blendWeight = 1.0f; p.loop = false; p.yOffset = 0f
      }
      else -> Unit // IDLE
    }
    return p
  }

  /** Base ortonormal (colunas X/Y/Z) da rotacao Y*X*Z do Mat4.trs. */
  private fun fillBasis(yawDeg: Float, pitchDeg: Float, rollDeg: Float, out: FloatArray) {
    val ry = yawDeg * (PI.toFloat() / 180f)
    val rx = pitchDeg * (PI.toFloat() / 180f)
    val rz = rollDeg * (PI.toFloat() / 180f)
    val cy = cos(ry); val sy = sin(ry)
    val cx = cos(rx); val sx = sin(rx)
    val cz = cos(rz); val sz = sin(rz)
    out[0] = cy * cz + sy * sx * sz; out[1] = cx * sz; out[2] = -sy * cz + cy * sx * sz
    out[3] = -cy * sz + sy * sx * cz; out[4] = cx * cz; out[5] = sy * sz + cy * sx * cz
    out[6] = sy * cx; out[7] = -sx; out[8] = cy * cx
  }

  /**
   * Desenha personagem com esqueleto (2.3/2.4). Retorna false se o asset nao
   * carregou ou estourou o teto por frame — chamador usa o procedural.
   * pitch/roll/yOffset/forwardOffset inclinam o corpo inteiro (deitado,
   * nadando); a arma acompanha a mao direita com base propria
   * (weaponPitchDeg permite arma horizontal com o corpo deitado).
   */
  private fun renderSkinned(
    id: String,
    body: String,
    skin: String,
    tintR: Float, tintG: Float, tintB: Float,
    x: Float, y: Float, z: Float,
    yawDeg: Float,
    scale: Float,
    clip: String,
    clipTime: Float,
    loop: Boolean = true,
    blendClip: String? = null,
    blendTime: Float = 0f,
    blendWeight: Float = 0f,
    weapon: WeaponKind = WeaponKind.NONE,
    always: Boolean = false,
    pitchDeg: Float = 0f,
    rollDeg: Float = 0f,
    yOffset: Float = 0f,
    forwardOffset: Float = 0f,
    weaponSkin: WeaponSkinDef? = null,
    weaponKick: Float = 0f,
    weaponPitchDeg: Float? = null,
    holdFood: Boolean = false,
    seatedDriver: Boolean? = null,
  ): Boolean {
    val character = charBodies[body] ?: return false
    if (!always && skinnedThisFrame >= currentPreset.maxSkinnedCharacters) return false
    var slot = charSlots[id]
    if (slot == null || slot.body != body) {
      slot?.mesh?.dispose()
      slot = CharSlot(body, character.createInstance(), character.createDynamicMesh())
      charSlots[id] = slot
    }
    val inst = slot.instance
    inst.skinIndex = character.skinIndex(skin).coerceAtLeast(0)
    inst.setTint(tintR, tintG, tintB)
    val clipIdx = character.clipIndex(clip)
    if (clipIdx < 0) return false
    if (seatedDriver != null) {
      inst.poseSeated(seatedDriver, clipTime)
    } else if (blendClip != null && blendWeight > 0f) {
      val blendIdx = character.clipIndex(blendClip)
      if (blendIdx >= 0) {
        inst.poseBlend(clipIdx, clipTime, blendIdx, blendTime, blendWeight, loop)
      } else {
        inst.pose(clipIdx, clipTime, loop)
      }
    } else {
      inst.pose(clipIdx, clipTime, loop)
    }
    slot.mesh.update(inst.vertices)
    skinnedThisFrame++
    val radYaw = yawDeg * (PI.toFloat() / 180f)
    val ox = x + sin(radYaw) * forwardOffset
    val oy = y + yOffset
    val oz = z + cos(radYaw) * forwardOffset
    GLES32.glUniform1i(activeUUseVertColor, 1)
    GLES32.glDisable(GLES32.GL_CULL_FACE) // fonte doubleSided (cabelo/rosto)
    drawPart(slot.mesh.gpuMesh, ox, oy, oz, pitchDeg, yawDeg, rollDeg, scale, scale, scale,
      1f, 1f, 1f, MaterialKind.MATTE_PLASTER, 0f)
    GLES32.glEnable(GLES32.GL_CULL_FACE)
    GLES32.glUniform1i(activeUUseVertColor, 0)
    if (weapon == WeaponKind.NONE && !holdFood) return true

    // Mao direita no mundo: osso (espaco do personagem) * base do corpo
    inst.rightHandPosition(handPosTmp, 0)
    fillBasis(yawDeg, pitchDeg, rollDeg, basisTmp)
    val hx = ox + (basisTmp[0] * handPosTmp[0] + basisTmp[3] * handPosTmp[1] +
      basisTmp[6] * handPosTmp[2]) * scale
    val hy = oy + (basisTmp[1] * handPosTmp[0] + basisTmp[4] * handPosTmp[1] +
      basisTmp[7] * handPosTmp[2]) * scale
    val hz = oz + (basisTmp[2] * handPosTmp[0] + basisTmp[5] * handPosTmp[1] +
      basisTmp[8] * handPosTmp[2]) * scale

    if (holdFood) {
      // Lanche na mao: pao, recheio e pao (esferas achatadas + caixa)
      fun foodPart(ly: Float, sy: Float, r: Float, g: Float, b: Float) {
        drawPart(sphereMesh,
          hx + (basisTmp[3] * ly + basisTmp[6] * 0.05f) * scale,
          hy + (basisTmp[4] * ly + basisTmp[7] * 0.05f) * scale,
          hz + (basisTmp[5] * ly + basisTmp[8] * 0.05f) * scale,
          pitchDeg, yawDeg, rollDeg, 0.17f, sy, 0.17f,
          r, g, b, MaterialKind.MATTE_PLASTER, 0f)
      }
      foodPart(0.035f, 0.07f, 0.92f, 0.72f, 0.42f)
      foodPart(0.075f, 0.045f, 0.42f, 0.24f, 0.14f)
      foodPart(0.115f, 0.08f, 0.96f, 0.78f, 0.48f)
    }
    if (weapon == WeaponKind.NONE) return true

    // ---- Arma detalhada na mao (2.4): receptor, cano, carregador, mira,
    // coronha nas longas, cores da skin, recuo + clarão no tiro.
    val skinDef = weaponSkin ?: WeaponSkinCatalog.byId("padrao")
    val kick = weaponKick.coerceIn(0f, 1f)
    val gunPitch = weaponPitchDeg ?: pitchDeg
    fillBasis(yawDeg, gunPitch, rollDeg, gunBasisTmp)
    val mr = skinDef.r; val mg = skinDef.g; val mb = skinDef.b
    val emissive = skinDef.emissive
    val darkR = mr * 0.42f; val darkG = mg * 0.42f; val darkB = mb * 0.42f
    // Peca no espaco da arma: origem na empunhadura, +Z cano, +Y cima.
    // Recuo desloca p/ tras/cima e levanta a boca do cano.
    fun gunPart(
      lx: Float, ly: Float, lz: Float,
      sx: Float, sy: Float, sz: Float,
      r: Float, g: Float, b: Float,
      mat: MaterialKind = MaterialKind.CAR_METALLIC,
      glow: Float = 0f,
      pitchExtra: Float = 0f,
    ) {
      val px = lx
      val py = ly + 0.035f * kick
      val pz = lz - 0.07f * kick
      drawPart(cubeMesh,
        hx + (gunBasisTmp[0] * px + gunBasisTmp[3] * py + gunBasisTmp[6] * pz) * scale,
        hy + (gunBasisTmp[1] * px + gunBasisTmp[4] * py + gunBasisTmp[7] * pz) * scale,
        hz + (gunBasisTmp[2] * px + gunBasisTmp[5] * py + gunBasisTmp[8] * pz) * scale,
        gunPitch + pitchExtra - 13f * kick, yawDeg, rollDeg, sx, sy, sz,
        r, g, b, mat, glow)
    }
    val gripR = 0.16f; val gripG = 0.11f; val gripB = 0.08f
    val woodR = 0.42f; val woodG = 0.27f; val woodB = 0.15f
    val muzzleZ: Float
    val muzzleY: Float
    when (weapon) {
      WeaponKind.PISTOL -> {
        muzzleZ = 0.34f; muzzleY = 0.045f
        gunPart(0f, 0.045f, 0.13f, 0.055f, 0.075f, 0.30f, mr, mg, mb, glow = emissive * 0.5f) // ferrolho
        gunPart(0f, -0.005f, 0.10f, 0.050f, 0.050f, 0.24f, darkR, darkG, darkB) // armacao
        gunPart(0f, 0.045f, 0.295f, 0.040f, 0.050f, 0.06f, darkR, darkG, darkB) // boca
        gunPart(0f, -0.10f, -0.015f, 0.055f, 0.17f, 0.075f, gripR, gripG, gripB,
          MaterialKind.MATTE_PLASTER, pitchExtra = 16f) // empunhadura
        gunPart(0f, -0.195f, -0.040f, 0.060f, 0.030f, 0.085f, darkR, darkG, darkB,
          pitchExtra = 16f) // base do carregador
        gunPart(0f, -0.055f, 0.07f, 0.020f, 0.050f, 0.09f, darkR, darkG, darkB) // guarda-mato
        gunPart(0f, 0.095f, -0.01f, 0.040f, 0.030f, 0.03f, darkR, darkG, darkB) // alcinha
        gunPart(0f, 0.095f, 0.26f, 0.015f, 0.035f, 0.02f, darkR, darkG, darkB) // massa
        for (side in -1..1 step 2) {
          gunPart(side * 0.030f, 0.045f, 0.13f, 0.008f, 0.020f, 0.22f, mr, mg, mb,
            MaterialKind.EMISSIVE_NEON, glow = emissive) // filete da skin
        }
      }
      WeaponKind.SMG -> {
        muzzleZ = 0.68f; muzzleY = 0.045f
        gunPart(0f, 0.03f, 0.16f, 0.070f, 0.11f, 0.42f, mr, mg, mb, glow = emissive * 0.5f) // receptor
        gunPart(0f, 0.03f, 0.43f, 0.065f, 0.09f, 0.18f, darkR, darkG, darkB) // guarda-mao
        gunPart(0f, 0.045f, 0.57f, 0.035f, 0.035f, 0.14f, darkR, darkG, darkB) // cano
        gunPart(0f, 0.045f, 0.65f, 0.055f, 0.055f, 0.06f, mr, mg, mb, glow = emissive * 0.5f) // freio de boca
        gunPart(0f, -0.11f, 0.20f, 0.055f, 0.20f, 0.08f, darkR, darkG, darkB, pitchExtra = 10f) // carregador
        gunPart(0f, -0.205f, 0.245f, 0.050f, 0.12f, 0.07f, darkR, darkG, darkB, pitchExtra = 22f)
        gunPart(0f, -0.09f, 0.02f, 0.055f, 0.16f, 0.07f, gripR, gripG, gripB,
          MaterialKind.MATTE_PLASTER, pitchExtra = 18f)
        gunPart(0f, 0.02f, -0.14f, 0.050f, 0.09f, 0.20f, darkR, darkG, darkB) // coronha
        gunPart(0f, 0.0f, -0.26f, 0.055f, 0.15f, 0.04f, gripR, gripG, gripB, MaterialKind.MATTE_PLASTER)
        gunPart(0f, 0.115f, 0.18f, 0.040f, 0.05f, 0.10f, darkR, darkG, darkB) // mira
        gunPart(0f, 0.115f, 0.235f, 0.030f, 0.035f, 0.01f, 0.4f, 0.9f, 1.0f,
          MaterialKind.EMISSIVE_NEON, glow = 0.8f) // lente
        for (side in -1..1 step 2) {
          gunPart(side * 0.038f, 0.03f, 0.16f, 0.008f, 0.025f, 0.34f, mr, mg, mb,
            MaterialKind.EMISSIVE_NEON, glow = emissive)
        }
      }
      WeaponKind.SHOTGUN -> {
        muzzleZ = 0.86f; muzzleY = 0.065f
        gunPart(0f, 0.03f, 0.14f, 0.075f, 0.12f, 0.34f, mr, mg, mb, glow = emissive * 0.5f) // receptor
        gunPart(0f, 0.065f, 0.54f, 0.045f, 0.045f, 0.52f, darkR, darkG, darkB) // cano
        gunPart(0f, 0.005f, 0.50f, 0.040f, 0.040f, 0.44f, darkR, darkG, darkB) // tubo
        gunPart(0f, 0.0f, 0.42f, 0.070f, 0.075f, 0.20f, woodR, woodG, woodB,
          MaterialKind.MATTE_PLASTER) // telha (pump)
        gunPart(0f, 0.065f, 0.815f, 0.055f, 0.055f, 0.07f, mr, mg, mb, glow = emissive * 0.5f) // boca
        gunPart(0f, -0.01f, -0.17f, 0.060f, 0.13f, 0.30f, woodR, woodG, woodB,
          MaterialKind.MATTE_PLASTER, pitchExtra = -5f) // coronha
        gunPart(0f, -0.035f, -0.34f, 0.065f, 0.18f, 0.04f, gripR, gripG, gripB,
          MaterialKind.MATTE_PLASTER) // soleira
        gunPart(0f, -0.085f, 0.0f, 0.055f, 0.15f, 0.07f, gripR, gripG, gripB,
          MaterialKind.MATTE_PLASTER, pitchExtra = 20f)
        gunPart(0f, 0.10f, 0.76f, 0.015f, 0.03f, 0.02f, 1.0f, 0.8f, 0.3f,
          MaterialKind.EMISSIVE_NEON, glow = 0.4f) // grao de mira
        gunPart(0f, -0.055f, 0.16f, 0.045f, 0.05f, 0.09f, 0.75f, 0.18f, 0.14f,
          MaterialKind.MATTE_PLASTER) // janela de ejecao/cartucho
      }
      else -> { // RIFLE
        muzzleZ = 0.92f; muzzleY = 0.05f
        gunPart(0f, 0.035f, 0.18f, 0.070f, 0.115f, 0.44f, mr, mg, mb, glow = emissive * 0.5f) // receptor
        gunPart(0f, 0.04f, 0.52f, 0.065f, 0.085f, 0.30f, darkR, darkG, darkB) // guarda-mao
        gunPart(0f, 0.05f, 0.74f, 0.035f, 0.035f, 0.22f, darkR, darkG, darkB) // cano
        gunPart(0f, 0.05f, 0.87f, 0.055f, 0.055f, 0.09f, mr, mg, mb, glow = emissive * 0.5f) // freio de boca
        gunPart(0f, -0.12f, 0.24f, 0.055f, 0.22f, 0.085f, darkR, darkG, darkB, pitchExtra = 12f) // carregador
        gunPart(0f, -0.235f, 0.275f, 0.060f, 0.035f, 0.095f, mr, mg, mb,
          glow = emissive * 0.5f, pitchExtra = 12f) // base do carregador
        gunPart(0f, -0.09f, 0.02f, 0.055f, 0.16f, 0.07f, gripR, gripG, gripB,
          MaterialKind.MATTE_PLASTER, pitchExtra = 18f)
        gunPart(0f, 0.015f, -0.17f, 0.055f, 0.10f, 0.26f, darkR, darkG, darkB) // coronha
        gunPart(0f, -0.01f, -0.32f, 0.060f, 0.17f, 0.045f, gripR, gripG, gripB, MaterialKind.MATTE_PLASTER)
        gunPart(0f, 0.125f, 0.22f, 0.045f, 0.06f, 0.14f, darkR, darkG, darkB) // luneta
        gunPart(0f, 0.125f, 0.295f, 0.032f, 0.038f, 0.01f, 0.4f, 0.9f, 1.0f,
          MaterialKind.EMISSIVE_NEON, glow = 0.9f) // lente
        gunPart(0f, 0.105f, 0.64f, 0.015f, 0.045f, 0.02f, darkR, darkG, darkB) // massa
        for (side in -1..1 step 2) {
          gunPart(side * 0.036f, 0.04f, 0.52f, 0.008f, 0.022f, 0.24f, mr, mg, mb,
            MaterialKind.EMISSIVE_NEON, glow = emissive)
        }
      }
    }
    if (kick > 0.22f) {
      // Clarão do disparo: nucleo + lingua de fogo + espinhos laterais
      val fz = muzzleZ + 0.10f * kick
      fun flashPart(lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float, glow: Float, rollExtra: Float = 0f) {
        drawPart(sphereMesh,
          hx + (gunBasisTmp[0] * lx + gunBasisTmp[3] * ly + gunBasisTmp[6] * lz) * scale,
          hy + (gunBasisTmp[1] * lx + gunBasisTmp[4] * ly + gunBasisTmp[7] * lz) * scale,
          hz + (gunBasisTmp[2] * lx + gunBasisTmp[5] * ly + gunBasisTmp[8] * lz) * scale,
          gunPitch - 13f * kick, yawDeg, rollDeg + rollExtra, sx, sy, sz,
          r, g, b, MaterialKind.EMISSIVE_NEON, glow)
      }
      flashPart(0f, muzzleY + 0.03f * kick, fz, 0.15f * kick, 0.15f * kick, 0.20f * kick,
        1.0f, 0.95f, 0.75f, 1.7f)
      flashPart(0f, muzzleY + 0.03f * kick, fz + 0.16f * kick,
        0.10f * kick, 0.10f * kick, 0.36f * kick, 1.0f, 0.55f, 0.15f, 1.35f)
      flashPart(0f, muzzleY + 0.03f * kick, fz + 0.05f * kick,
        0.34f * kick, 0.06f * kick, 0.16f * kick, 1.0f, 0.70f, 0.25f, 1.2f, rollExtra = 32f)
      flashPart(0f, muzzleY + 0.03f * kick, fz + 0.05f * kick,
        0.06f * kick, 0.34f * kick, 0.16f * kick, 1.0f, 0.70f, 0.25f, 1.2f, rollExtra = -32f)
    }
    return true
  }

  private fun renderProtagonist(p: PlayerState, seatPos: Vec3? = null) {
    val px = seatPos?.x ?: p.position.x
    val py = seatPos?.y ?: p.position.y
    val pz = seatPos?.z ?: p.position.z
    val inVehicle = p.vehicleId != null
    // 2.4: skinned em TODA postura (deitado/nadando/sentado/comendo
    // inclusos); procedural so se o asset falhar.
    if (customPlayerGlb == null) {
      val eating = p.posture == PlayerPosture.EATING ||
        (p.posture == PlayerPosture.SITTING && p.eatingTimer > 0f)
      val pose = fillPosturePose(p.posture, p.animTime, eating)
      val outfit = OutfitCatalog.byId(p.outfitId)
      val weaponVisible = p.weapon != WeaponKind.NONE && !inVehicle &&
        p.posture != PlayerPosture.SWIMMING && p.posture != PlayerPosture.SITTING &&
        p.posture != PlayerPosture.EATING
      val aiming = weaponVisible && p.posture != PlayerPosture.PRONE &&
        (p.shootTimer > 0f || p.posture == PlayerPosture.IDLE)
      // shootTimer = cooldown que decresce de fireIntervalSec: o tiro foi
      // ha (intervalo - shootTimer); recuo/clarão so nos primeiros 90ms.
      // Tiro seco poe 0.3 > intervalo de algumas armas -> sem clarão.
      val sinceShot = p.weapon.fireIntervalSec - p.shootTimer
      val kick = if (weaponVisible && p.shootTimer > 0f && sinceShot >= 0f) {
        (1f - sinceShot / 0.09f).coerceIn(0f, 1f)
      } else 0f
      if (renderSkinned(
          id = "player",
          body = if (outfit.skin.contains("feminine")) "feminine" else "medium",
          skin = outfit.skin,
          tintR = outfit.tintR, tintG = outfit.tintG, tintB = outfit.tintB,
          x = px, y = py, z = pz,
          yawDeg = p.yawDeg, scale = if (inVehicle) 0.85f else 1.0f, // 2.7.1: topo <=1.14 acima da raiz
          clip = pose.clip, clipTime = pose.clipTime, loop = pose.loop,
          blendClip = if (aiming) "shoot" else pose.blendClip,
          blendTime = if (aiming) 0.53f else pose.blendTime,
          blendWeight = if (aiming) 0.72f else pose.blendWeight,
          weapon = if (weaponVisible) p.weapon else WeaponKind.NONE,
          always = true,
          pitchDeg = pose.pitchDeg, rollDeg = pose.rollDeg,
          yOffset = pose.yOffset, forwardOffset = pose.forwardOffset,
          weaponSkin = WeaponSkinCatalog.byId(p.weaponSkinId),
          weaponKick = kick,
          // Deitado: arma horizontal mesmo com o corpo a 80 graus
          weaponPitchDeg = if (p.posture == PlayerPosture.PRONE) 6f else null,
          holdFood = eating,
          seatedDriver = if (inVehicle) p.vehicleSeat == 0 else null,
        )
      ) return
    }
    if (customPlayerGlb != null) {
      val glb = customPlayerGlb!!
      drawPart(glb.mesh, px, py, pz, 0f, p.yawDeg, 0f, 1f, 1f, 1f, glb.baseColor[0], glb.baseColor[1], glb.baseColor[2], MaterialKind.MATTE_PLASTER, 0f)
      return
    }

    val speedFactor = when (p.posture) {
      PlayerPosture.RUN -> 11f
      PlayerPosture.WALK -> 6.5f
      PlayerPosture.CROUCH -> 4.5f
      PlayerPosture.SWIMMING -> 7.5f
      else -> 0f
    }
    val swingAmp = when (p.posture) {
      PlayerPosture.RUN -> 38f
      PlayerPosture.WALK -> 24f
      PlayerPosture.CROUCH -> 16f
      PlayerPosture.SWIMMING -> 30f
      else -> 0f
    }
    val legSwing = if (speedFactor > 0f) sin(p.animTime * speedFactor) * swingAmp else 0f
    val isSitting = p.posture == PlayerPosture.SITTING || inVehicle
    val armSwing = when {
      p.posture == PlayerPosture.EATING -> -55f + sin(p.animTime * 9f) * 18f
      isSitting && p.eatingTimer > 0f -> -40f + sin(p.animTime * 9f) * 16f
      p.posture == PlayerPosture.SWIMMING -> sin(p.animTime * 7.5f) * 95f
      p.posture == PlayerPosture.JUMP -> -35f
      else -> -legSwing * 0.85f
    }
    val heightScale = when (p.posture) {
      PlayerPosture.CROUCH -> 0.72f
      PlayerPosture.PRONE -> 0.30f
      else -> 1.0f
    }
    val bodyPitch = when (p.posture) {
      PlayerPosture.PRONE -> 86f
      PlayerPosture.CROUCH -> 16f
      PlayerPosture.SWIMMING -> 74f
      PlayerPosture.RUN -> 10f
      else -> 0f
    }
    val rootY = when (p.posture) {
      PlayerPosture.PRONE -> py + 0.24f
      // 2.3: raiz ABAIXO da superficie (position.y = surfaceY-0.30):
      // so cabeca/ombros/braco da bracada ficam fora da agua
      PlayerPosture.SWIMMING -> py - 0.22f
      else -> py
    }

    renderArticulatedHumanoid(
      px = px,
      py = rootY,
      pz = pz,
      yawDeg = p.yawDeg,
      bodyPitchDeg = bodyPitch,
      bodyRollDeg = 0f,
      heightScale = heightScale,
      legSwingDeg = legSwing,
      armSwingDeg = armSwing,
      idleBob = if (p.posture == PlayerPosture.IDLE || isSitting) sin(p.animTime * 2.2f) * 0.02f else 0f,
      skinR = 0.82f, skinG = 0.62f, skinB = 0.50f,
      hairR = 0.04f, hairG = 0.04f, hairB = 0.05f,
      shirtR = 0.05f, shirtG = 0.05f, shirtB = 0.06f,
      pantsR = 0.07f, pantsG = 0.07f, pantsB = 0.08f,
      shoesR = 0.92f, shoesG = 0.92f, shoesB = 0.94f,
      isHandsomeProtagonist = true,
      simplifiedLod = false,
      isSitting = isSitting,
      weapon = if (inVehicle || p.posture == PlayerPosture.SITTING || p.posture == PlayerPosture.PRONE || p.posture == PlayerPosture.SWIMMING) WeaponKind.NONE else p.weapon,
      sittingScale = if (inVehicle) 0.80f else 1.0f,
    )
  }

  private fun renderNpc(npc: NpcState, simplifiedLod: Boolean) {
    val seatedInCar = npc.vehicleId != null
    val speedSq = npc.velocity.x * npc.velocity.x + npc.velocity.z * npc.velocity.z
    if (!simplifiedLod) {
      val speed = sqrt(speedSq)
      val (clip, clipTime, loop) = when {
        seatedInCar -> Triple("idle", npc.animTime, true)
        npc.mood == NpcMood.RAGDOLL -> Triple("death", (4.5f - npc.ragdollTimer).coerceAtLeast(0f), false)
        npc.mood == NpcMood.SCARED -> Triple("run", npc.animTime * 1.9f, true)
        speed > 3.2f -> Triple("run", npc.animTime * 1.9f, true)
        speed > 0.25f -> Triple("walk", npc.animTime * 1.6f, true)
        else -> Triple("idle", npc.animTime, true)
      }
      // Corpo/skin/tint por personagem: Crisalidas e Sexta com identidade propria
      val (body, skin, tint) = when (npc.id) {
        "npc_crisalida_max" -> Triple("feminine", "adventurer", floatArrayOf(1.12f, 0.95f, 0.55f))
        "npc_crisalida_onix" -> Triple("feminine", "criminal-masculine", floatArrayOf(0.62f, 0.55f, 0.85f))
        "npc_crisalida_safira" -> Triple("feminine", "skater-feminine", floatArrayOf(0.55f, 0.75f, 1.15f))
        "npc_crisalida_rubi" -> Triple("feminine", "cyborg-feminine", floatArrayOf(1.10f, 0.50f, 0.55f))
        "npc_crisalida_coral" -> Triple("feminine", "skater-feminine", floatArrayOf(1.10f, 0.72f, 0.62f))
        "npc_sexta_feira" -> Triple("feminine", "criminal-masculine", floatArrayOf(0.58f, 0.36f, 0.42f))
        else -> {
          // 2.4: variedade por hash estavel — corpo, skin e tint proprios;
          // atendentes com uniforme (tint claro/azulado por loja)
          val h = npc.id.hashCode() and 0x7fffffff
          if (npc.role == NpcRole.CLERK) {
            val shopH = (npc.shopId?.hashCode() ?: h) and 0x7fffffff
            Triple(npcBodies[h % npcBodies.size], npcSkins[shopH % npcSkins.size],
              clerkUniforms[shopH % clerkUniforms.size])
          } else {
            Triple(
              npcBodies[h % npcBodies.size],
              npcSkins[(h / 7) % npcSkins.size],
              floatArrayOf(
                (npc.shirtColor[0] * 1.5f).coerceIn(0.40f, 1.12f),
                (npc.shirtColor[1] * 1.5f).coerceIn(0.40f, 1.12f),
                (npc.shirtColor[2] * 1.5f).coerceIn(0.40f, 1.12f),
              ),
            )
          }
        }
      }
      // 2.7: arma na mao SO revidando (aggro); passeando vai desarmada
      val hostileAiming = !seatedInCar && npc.aggroTimer > 0f &&
        npc.mood != NpcMood.RAGDOLL &&
        (npc.role == NpcRole.HOSTILE || npc.role == NpcRole.PEDESTRIAN)
      // Ragdoll: o clipe death termina com o corpo p/ tras (cabeca z=-1.26);
      // avanca a raiz conforme a queda p/ o corpo centrar na posicao.
      val fallProgress = if (npc.mood == NpcMood.RAGDOLL) {
        (clipTime / 0.73f).coerceIn(0f, 1f)
      } else 0f
      // Sexta: attackCooldown e posto em 0.70/0.85 ao atirar e decresce;
      // clarão/recuo enquanto ele esta no topo da faixa.
      val npcKick = if (hostileAiming) {
        ((npc.attackCooldown - 0.64f) / 0.12f).coerceIn(0f, 1f)
      } else 0f
      if (renderSkinned(
          id = npc.id, body = body, skin = skin,
          tintR = tint[0], tintG = tint[1], tintB = tint[2],
          x = npc.position.x, y = npc.position.y, z = npc.position.z,
          yawDeg = npc.yawDeg,
          // 2.7.1: 0.82 compensa a base ate 1.04 (max 0.85 efetivo)
          scale = (0.94f + ((npc.id.hashCode() and 0x7fffffff) % 5) * 0.025f) *
            if (seatedInCar) 0.82f else 1.0f,
          clip = clip, clipTime = clipTime, loop = loop,
          blendClip = when {
            seatedInCar -> "crouch"
            hostileAiming -> "shoot"
            else -> null
          },
          blendTime = if (seatedInCar) 0.42f else 0.53f,
          blendWeight = when {
            seatedInCar -> 1.0f
            hostileAiming -> 0.78f
            else -> 0f
          },
          weapon = if (hostileAiming) WeaponKind.PISTOL else WeaponKind.NONE,
          yOffset = if (seatedInCar) 0f else 0.05f * fallProgress,
          pitchDeg = if (seatedInCar) 3f else 0f,
          seatedDriver = if (seatedInCar) false else null,
          forwardOffset = 0.60f * fallProgress,
          weaponSkin = WeaponSkinDef("sexta", "Sexta", 0, 0.30f, 0.10f, 0.14f, 0.35f),
          weaponKick = npcKick,
        )
      ) return
    }
    val legSwing = when {
      seatedInCar -> 0f
      npc.mood == NpcMood.RAGDOLL -> sin(npc.animTime * 14f) * 40f
      speedSq > 0.04f -> sin(npc.animTime * (if (npc.mood == NpcMood.SCARED) 11f else 6.2f)) * 26f
      else -> 0f
    }
    val armSwing = when {
      npc.aggroTimer > 0f && npc.mood != NpcMood.RAGDOLL -> -78f
      npc.mood == NpcMood.SCARED -> -120f + sin(npc.animTime * 12f) * 20f
      else -> -legSwing * 0.8f
    }
    val pitch = if (npc.mood == NpcMood.RAGDOLL) 88f + npc.ragdollSpinX else 0f
    val roll = if (npc.mood == NpcMood.RAGDOLL) npc.ragdollSpinZ else 0f
    val rootY = if (npc.mood == NpcMood.RAGDOLL && npc.position.y <= 0.05f) npc.position.y + 0.24f else npc.position.y

    renderArticulatedHumanoid(
      px = npc.position.x,
      py = rootY,
      pz = npc.position.z,
      yawDeg = npc.yawDeg,
      bodyPitchDeg = pitch,
      bodyRollDeg = roll,
      heightScale = 1.0f,
      legSwingDeg = legSwing,
      armSwingDeg = armSwing,
      idleBob = 0f,
      skinR = 0.86f, skinG = 0.68f, skinB = 0.56f,
      hairR = npc.hairColor[0], hairG = npc.hairColor[1], hairB = npc.hairColor[2],
      shirtR = npc.shirtColor[0], shirtG = npc.shirtColor[1], shirtB = npc.shirtColor[2],
      pantsR = npc.pantsColor[0], pantsG = npc.pantsColor[1], pantsB = npc.pantsColor[2],
      shoesR = 0.22f, shoesG = 0.22f, shoesB = 0.25f,
      isHandsomeProtagonist = false,
      simplifiedLod = simplifiedLod,
      isSitting = seatedInCar,
      weapon = if (!seatedInCar && npc.aggroTimer > 0f && npc.mood != NpcMood.RAGDOLL) WeaponKind.PISTOL else WeaponKind.NONE,
      sittingScale = if (seatedInCar) 0.80f else 1.0f,
    )
  }

  private fun renderRemotePlayer(
    rp: RemotePlayerState,
    fastMode: Boolean,
    simplifiedLod: Boolean,
    vehicles: List<VehicleState> = emptyList(),
  ) {
    // 2.6: com veh/seat o carro real (local ou replica) ja e desenhado;
    // aqui so o ocupante sentado no banco. Sem veh = cliente antigo,
    // mantem o carro fantasma generico abaixo.
    val seatedPos: Vec3? = if (rp.isInVehicle && rp.vehicleId != null && rp.vehicleSeat >= 0) {
      val syncId = rp.vehicleId
      val v = vehicles.firstOrNull { it.id == syncId }
        ?: vehicles.firstOrNull { syncId.startsWith(it.id + "@") }
      if (v != null) VehicleSeats.seatWorldPosition(v, rp.vehicleSeat) else rp.position
    } else {
      null
    }
    if (rp.isInVehicle && seatedPos == null) {
      val rad = rp.yawDeg * (PI.toFloat() / 180f)
      val sinY = sin(rad)
      val cosY = cos(rad)
      val px = rp.position.x
      val py = rp.position.y
      val pz = rp.position.z
      val c = rp.vehicleColorRgb

      drawPart(cubeMesh, px, py + 0.56f, pz, 0f, rp.yawDeg, 0f, 1.92f, 0.58f, 4.15f, c[0], c[1], c[2], MaterialKind.CAR_METALLIC, 0f)
      drawPart(cubeMesh, px - 0.15f * sinY, py + 1.06f, pz - 0.15f * cosY, 0f, rp.yawDeg, 0f, 1.68f, 0.52f, 2.10f, 0.16f, 0.22f, 0.28f, MaterialKind.GLASS_STOREFRONT, 0f)
      drawPart(cubeMesh, px - 0.15f * sinY, py + 1.34f, pz - 0.15f * cosY, 0f, rp.yawDeg, 0f, 1.62f, 0.08f, 1.90f, c[0], c[1], c[2], MaterialKind.CAR_METALLIC, 0f)

      if (!fastMode) {
        val hOffZ = 2.08f
        drawPart(cubeMesh, px - 0.62f * cosY + hOffZ * sinY, py + 0.58f, pz + 0.62f * sinY + hOffZ * cosY, 0f, rp.yawDeg, 0f, 0.36f, 0.18f, 0.08f, 1.0f, 0.96f, 0.78f, MaterialKind.EMISSIVE_NEON, 0.85f)
        drawPart(cubeMesh, px + 0.62f * cosY + hOffZ * sinY, py + 0.58f, pz - 0.62f * sinY + hOffZ * cosY, 0f, rp.yawDeg, 0f, 0.36f, 0.18f, 0.08f, 1.0f, 0.96f, 0.78f, MaterialKind.EMISSIVE_NEON, 0.85f)
      }
      for (idx in 0 until 4) {
        val lx = if (idx % 2 == 0) -0.92f else 0.92f
        val lz = if (idx < 2) 1.32f else -1.32f
        val wx = px + lx * cosY + lz * sinY
        val wz = pz - lx * sinY + lz * cosY
        drawPart(cylinderMesh, wx, py + 0.34f, wz, 0f, rp.yawDeg, 90f, 0.64f, 0.26f, 0.64f, 0.12f, 0.13f, 0.15f, MaterialKind.MATTE_PLASTER, 0f)
      }
      return
    }

    // 2.4: skinned em toda postura (deitado/nadando/sentado/comendo);
    // procedural so no LOD simplificado longe ou se o asset falhar.
    if (!simplifiedLod) {
      val eating = rp.posture == PlayerPosture.EATING
      val pose = fillPosturePose(
        if (seatedPos != null) {
          if (rp.vehicleSeat == 0) PlayerPosture.DRIVING else PlayerPosture.PASSENGER
        } else {
          rp.posture
        },
        rp.animTime, eating,
      )
      val h = rp.id.hashCode() and 0x7fffffff
      if (renderSkinned(
          id = "remote_${rp.id}",
          body = npcBodies[h % npcBodies.size],
          skin = npcSkins[(h / 7) % npcSkins.size],
          tintR = (rp.shirtColorRgb[0] * 1.5f).coerceIn(0.40f, 1.12f),
          tintG = (rp.shirtColorRgb[1] * 1.5f).coerceIn(0.40f, 1.12f),
          tintB = (rp.shirtColorRgb[2] * 1.5f).coerceIn(0.40f, 1.12f),
          x = seatedPos?.x ?: rp.position.x,
          y = seatedPos?.y ?: rp.position.y,
          z = seatedPos?.z ?: rp.position.z,
          yawDeg = rp.yawDeg, scale = if (seatedPos != null) 0.85f else 1.0f,
          clip = pose.clip, clipTime = pose.clipTime, loop = pose.loop,
          blendClip = pose.blendClip, blendTime = pose.blendTime,
          blendWeight = pose.blendWeight,
          pitchDeg = pose.pitchDeg, rollDeg = pose.rollDeg,
          yOffset = pose.yOffset, forwardOffset = pose.forwardOffset,
          holdFood = eating,
          seatedDriver = if (seatedPos != null) rp.vehicleSeat == 0 else null,
        )
      ) return
    }
    val speedFactor = when (rp.posture) {
      PlayerPosture.RUN -> 11f
      PlayerPosture.WALK -> 6.5f
      PlayerPosture.CROUCH -> 4.5f
      PlayerPosture.SWIMMING -> 7.5f
      else -> 0f
    }
    val swingAmp = when (rp.posture) {
      PlayerPosture.RUN -> 38f
      PlayerPosture.WALK -> 24f
      PlayerPosture.CROUCH -> 16f
      PlayerPosture.SWIMMING -> 30f
      else -> 0f
    }
    val legSwing = if (speedFactor > 0f) sin(rp.animTime * speedFactor) * swingAmp else 0f
    val armSwing = when (rp.posture) {
      PlayerPosture.EATING -> -55f + sin(rp.animTime * 9f) * 18f
      PlayerPosture.JUMP -> -35f
      else -> -legSwing * 0.85f
    }
    val heightScale = when (rp.posture) {
      PlayerPosture.CROUCH -> 0.72f
      PlayerPosture.PRONE -> 0.30f
      else -> 1.0f
    }
    val bodyPitch = when (rp.posture) {
      PlayerPosture.PRONE -> 86f
      PlayerPosture.CROUCH -> 16f
      PlayerPosture.SWIMMING -> 74f
      PlayerPosture.RUN -> 10f
      else -> 0f
    }
    val rootY = when (rp.posture) {
      PlayerPosture.PRONE -> rp.position.y + 0.24f
      PlayerPosture.SWIMMING -> rp.position.y - 0.22f
      else -> rp.position.y
    }

    val isSitting = rp.posture == PlayerPosture.SITTING || seatedPos != null
    renderArticulatedHumanoid(
      px = seatedPos?.x ?: rp.position.x,
      py = if (seatedPos != null) seatedPos.y else rootY,
      pz = seatedPos?.z ?: rp.position.z,
      yawDeg = rp.yawDeg,
      bodyPitchDeg = bodyPitch,
      bodyRollDeg = 0f,
      heightScale = heightScale,
      legSwingDeg = legSwing,
      armSwingDeg = armSwing,
      idleBob = if (rp.posture == PlayerPosture.IDLE || isSitting) sin(rp.animTime * 2.2f) * 0.02f else 0f,
      skinR = 0.89f, skinG = 0.71f, skinB = 0.58f,
      hairR = 0.18f, hairG = 0.14f, hairB = 0.10f,
      shirtR = rp.shirtColorRgb[0], shirtG = rp.shirtColorRgb[1], shirtB = rp.shirtColorRgb[2],
      pantsR = 0.14f, pantsG = 0.18f, pantsB = 0.28f,
      shoesR = 0.92f, shoesG = 0.92f, shoesB = 0.94f,
      isHandsomeProtagonist = true,
      simplifiedLod = simplifiedLod,
      isSitting = isSitting,
      sittingScale = if (seatedPos != null) 0.80f else 1.0f,
    )
  }

  private fun updateProjectedNametags(frame: GameSimulation.RenderFrame, viewDist: Float) {
    val maxDistSq = viewDist * viewDist
    val out = ArrayList<ProjectedNametag>(frame.remotePlayers.size + frame.npcs.size)
    for (npc in frame.npcs) {
      if (npc.role == NpcRole.CLERK) continue
      val dx = npc.position.x - frame.cameraPos.x
      val dz = npc.position.z - frame.cameraPos.z
      if (dx * dx + dz * dz > maxDistSq) continue
      val headY = npc.position.y + when {
        npc.vehicleId != null -> 1.32f // 2.7.1: raiz = banco, topo ~1.14
        npc.mood == NpcMood.RAGDOLL -> 1.05f
        else -> 2.08f
      }
      val clipX = viewProjMatrix[0] * npc.position.x + viewProjMatrix[4] * headY + viewProjMatrix[8] * npc.position.z + viewProjMatrix[12]
      val clipY = viewProjMatrix[1] * npc.position.x + viewProjMatrix[5] * headY + viewProjMatrix[9] * npc.position.z + viewProjMatrix[13]
      val clipW = viewProjMatrix[3] * npc.position.x + viewProjMatrix[7] * headY + viewProjMatrix[11] * npc.position.z + viewProjMatrix[15]
      if (clipW <= 0.15f) continue
      val ndcX = clipX / clipW
      val ndcY = clipY / clipW
      if (ndcX < -1.1f || ndcX > 1.1f || ndcY < -1.1f || ndcY > 1.1f) continue
      out += ProjectedNametag(
        playerId = npc.id,
        username = npc.name,
        normX = ndcX * 0.5f + 0.5f,
        normY = 0.5f - ndcY * 0.5f,
        isHostile = npc.aggroTimer > 0f, // 2.7: vermelho so revidando
      )
    }
    for (rp in frame.remotePlayers) {
      val dx = rp.position.x - frame.cameraPos.x
      val dz = rp.position.z - frame.cameraPos.z
      if (dx * dx + dz * dz > maxDistSq) continue

      val headY = rp.position.y + when {
        rp.isInVehicle -> 1.62f
        rp.posture == PlayerPosture.PRONE -> 1.05f
        rp.posture == PlayerPosture.CROUCH -> 1.62f
        rp.posture == PlayerPosture.SITTING -> 1.80f
        else -> 2.08f
      }
      val wx = rp.position.x
      val wz = rp.position.z
      val clipX = viewProjMatrix[0] * wx + viewProjMatrix[4] * headY + viewProjMatrix[8] * wz + viewProjMatrix[12]
      val clipY = viewProjMatrix[1] * wx + viewProjMatrix[5] * headY + viewProjMatrix[9] * wz + viewProjMatrix[13]
      val clipW = viewProjMatrix[3] * wx + viewProjMatrix[7] * headY + viewProjMatrix[11] * wz + viewProjMatrix[15]
      if (clipW <= 0.15f) continue

      val ndcX = clipX / clipW
      val ndcY = clipY / clipW
      if (ndcX < -1.1f || ndcX > 1.1f || ndcY < -1.1f || ndcY > 1.1f) continue

      out += ProjectedNametag(
        playerId = rp.id,
        username = rp.username,
        chatMessage = rp.lastChatMessage,
        normX = ndcX * 0.5f + 0.5f,
        normY = 0.5f - ndcY * 0.5f,
        isSpeaking = rp.isSpeaking,
      )
    }
    simulation.updateProjectedNametags(out)
  }

  private fun renderArticulatedHumanoid(
    px: Float, py: Float, pz: Float,
    yawDeg: Float,
    bodyPitchDeg: Float,
    bodyRollDeg: Float,
    heightScale: Float,
    legSwingDeg: Float,
    armSwingDeg: Float,
    idleBob: Float,
    skinR: Float, skinG: Float, skinB: Float,
    hairR: Float, hairG: Float, hairB: Float,
    shirtR: Float, shirtG: Float, shirtB: Float,
    pantsR: Float, pantsG: Float, pantsB: Float,
    shoesR: Float, shoesG: Float, shoesB: Float,
    isHandsomeProtagonist: Boolean,
    simplifiedLod: Boolean,
    isSitting: Boolean = false,
    weapon: WeaponKind = WeaponKind.NONE,
    // 2.7.1: encolhe o procedural sentado NO CARRO (topo 1.38*0.80 +
    // idleBob 0.02 = 1.12 acima da raiz); banco de praca usa 1.0.
    sittingScale: Float = 1.0f,
  ) {
    val rad = yawDeg * (PI.toFloat() / 180f)
    val sinY = sin(rad)
    val cosY = cos(rad)
    val pitchRad = bodyPitchDeg * (PI.toFloat() / 180f)
    val sinP = sin(pitchRad)
    val cosP = cos(pitchRad)
    val pivot = if (bodyPitchDeg > 45f) 0.25f else 0.75f

    fun drawPartLocal(
      mesh: GpuMesh,
      lx0: Float, ly0: Float, lz0: Float,
      rx: Float, rz: Float,
      sx0: Float, sy0: Float, sz0: Float,
      r: Float, g: Float, b: Float,
    ) {
      val ss = if (isSitting) sittingScale else 1.0f
      val lx = lx0 * ss; val ly = ly0 * ss; val lz = lz0 * ss
      val sx = sx0 * ss; val sy = sy0 * ss; val sz = sz0 * ss
      val syVal = ly * heightScale + idleBob
      val dy = syVal - pivot
      val pzLocal = lz * cosP + dy * sinP
      val pyLocal = pivot + dy * cosP - lz * sinP
      val wx = px + lx * cosY + pzLocal * sinY
      // Sem clamp acima da raiz quando o corpo esta deitado/nadando:
      // o clamp antigo levantava o corpo inteiro sobre a agua (2.2)
      val wy = py + if (bodyPitchDeg > 45f) pyLocal else max(0.05f, pyLocal)
      val wz = pz - lx * sinY + pzLocal * cosY
      drawPart(mesh, wx, wy, wz, rx, yawDeg, rz, sx, sy, sz, r, g, b, MaterialKind.MATTE_PLASTER, 0f)
    }

    if (isSitting) {
      // Bent thighs resting comfortably on the wooden bench seat (seat top = 0.52m, py = 0.14m)
      drawPartLocal(cubeMesh, -0.12f, 0.44f, 0.18f, 0f, 0f, 0.18f, 0.17f, 0.44f, pantsR, pantsG, pantsB)
      drawPartLocal(cubeMesh,  0.12f, 0.44f, 0.18f, 0f, 0f, 0.18f, 0.17f, 0.44f, pantsR, pantsG, pantsB)
      // Lower legs dropping vertically in front of the bench
      drawPartLocal(cubeMesh, -0.12f, 0.24f, 0.38f, 0f, 0f, 0.16f, 0.36f, 0.16f, pantsR, pantsG, pantsB)
      drawPartLocal(cubeMesh,  0.12f, 0.24f, 0.38f, 0f, 0f, 0.16f, 0.36f, 0.16f, pantsR, pantsG, pantsB)
      // Upright torso & head resting against backrest
      drawPartLocal(cubeMesh, 0f, 0.78f, -0.04f, -4f, 0f, 0.44f, 0.60f, 0.24f, shirtR, shirtG, shirtB)
      drawPartLocal(sphereMesh, 0f, 1.22f, -0.02f, 0f, 0f, 0.23f, 0.25f, 0.23f, skinR, skinG, skinB)

      if (simplifiedLod) return

      drawPartLocal(sphereMesh, 0f, 1.30f, -0.04f, 0f, 0f, 0.25f, 0.16f, 0.25f, hairR, hairG, hairB)
      // Relaxed arms resting forward near lap (or animated when eating/drinking)
      drawPartLocal(cubeMesh, -0.30f, 0.78f, 0.10f, -46f, 0f, 0.14f, 0.52f, 0.14f, skinR, skinG, skinB)
      drawPartLocal(cubeMesh,  0.30f, 0.78f, 0.10f, -46f + armSwingDeg, 0f, 0.14f, 0.52f, 0.14f, skinR, skinG, skinB)

      if (isHandsomeProtagonist) {
        drawPartLocal(cubeMesh, -0.12f, 0.07f, 0.42f, 0f, 0f, 0.18f, 0.13f, 0.26f, shoesR, shoesG, shoesB)
        drawPartLocal(cubeMesh,  0.12f, 0.07f, 0.42f, 0f, 0f, 0.18f, 0.13f, 0.26f, shoesR, shoesG, shoesB)
        drawPartLocal(cubeMesh, 0f, 1.07f, -0.02f, 0f, 0f, 0.24f, 0.08f, 0.22f, 0.93f, 0.94f, 0.96f)
        drawPartLocal(cubeMesh, -0.30f, 0.93f, 0.01f, -28f, 0f, 0.17f, 0.20f, 0.17f, shirtR, shirtG, shirtB)
        drawPartLocal(cubeMesh,  0.30f, 0.93f, 0.01f, -28f + armSwingDeg * 0.4f, 0f, 0.17f, 0.20f, 0.17f, shirtR, shirtG, shirtB)
        drawPartLocal(sphereMesh, 0.02f, 1.33f, 0.05f, 0f, 0f, 0.19f, 0.10f, 0.15f, hairR, hairG, hairB)
      }
      return
    }

    // ===== Personagem estilo referencia RPG: proporcoes humanas, membros
    // cilindricos articulados, camiseta oversized, calca baggy, tenis. =====
    fun limb(
      x: Float, y1: Float, z1: Float, y2: Float, z2: Float,
      thickness: Float, r: Float, g: Float, b: Float,
    ) {
      val dy = y2 - y1
      val dz = z2 - z1
      val len = sqrt(dy * dy + dz * dz).coerceAtLeast(0.05f)
      val rx = atan2(dz, dy) * (180f / PI.toFloat())
      drawPartLocal(
        cylinderMesh, x, (y1 + y2) * 0.5f, (z1 + z2) * 0.5f,
        bodyPitchDeg + rx, bodyRollDeg,
        thickness, len, thickness, r, g, b,
      )
    }
    fun joint(x: Float, y: Float, z: Float, size: Float, r: Float, g: Float, b: Float) {
      drawPartLocal(sphereMesh, x, y, z, bodyPitchDeg, bodyRollDeg, size, size, size, r, g, b)
    }

    val swingRad = legSwingDeg * (PI.toFloat() / 180f)
    val footFwd = sin(swingRad) * 0.34f
    val kneeFwd = sin(swingRad) * 0.20f
    // Pernas baggy: coxa + canela cilindricas com joelho
    for (side in floatArrayOf(-1f, 1f)) {
      val fwd = if (side < 0f) footFwd else -footFwd
      val knee = if (side < 0f) kneeFwd else -kneeFwd
      val hipX = side * 0.13f
      limb(hipX, 0.92f, 0f, 0.52f, knee, 0.21f, pantsR, pantsG, pantsB)
      joint(hipX, 0.52f, knee, 0.20f, pantsR, pantsG, pantsB)
      limb(hipX, 0.52f, knee, 0.14f, fwd, 0.19f, pantsR * 1.08f, pantsG * 1.08f, pantsB * 1.08f)
      // Tenis branco com sola e biqueira arredondada
      drawPartLocal(cubeMesh, hipX, 0.055f, fwd + 0.05f, bodyPitchDeg, bodyRollDeg, 0.17f, 0.07f, 0.32f, 0.96f, 0.96f, 0.97f)
      drawPartLocal(sphereMesh, hipX, 0.10f, fwd + 0.10f, bodyPitchDeg, bodyRollDeg, 0.16f, 0.11f, 0.26f, shoesR, shoesG, shoesB)
      drawPartLocal(cubeMesh, hipX, 0.13f, fwd - 0.02f, bodyPitchDeg, bodyRollDeg, 0.15f, 0.08f, 0.16f, shoesR * 0.94f, shoesG * 0.94f, shoesB * 0.94f)
    }
    // Quadril da calca
    drawPartLocal(sphereMesh, 0f, 0.94f, 0f, bodyPitchDeg, bodyRollDeg, 0.42f, 0.26f, 0.28f, pantsR, pantsG, pantsB)
    // Camiseta oversized: barra larga, tronco afunilando, ombros arredondados
    drawPartLocal(cubeMesh, 0f, 1.02f, 0f, bodyPitchDeg, bodyRollDeg, 0.50f, 0.30f, 0.30f, shirtR, shirtG, shirtB)
    drawPartLocal(cubeMesh, 0f, 1.28f, 0f, bodyPitchDeg, bodyRollDeg, 0.54f, 0.34f, 0.31f, shirtR * 1.06f, shirtG * 1.06f, shirtB * 1.06f)
    joint(-0.27f, 1.42f, 0f, 0.20f, shirtR, shirtG, shirtB)
    joint(0.27f, 1.42f, 0f, 0.20f, shirtR, shirtG, shirtB)
    // Gola da camiseta
    drawPartLocal(cylinderMesh, 0f, 1.47f, 0.01f, bodyPitchDeg, bodyRollDeg, 0.20f, 0.07f, 0.20f, shirtR * 0.8f, shirtG * 0.8f, shirtB * 0.8f)
    // Pescoco com tatuagem (referencia) + cabeca
    limb(0f, 1.42f, 0f, 1.58f, 0.01f, 0.13f, skinR, skinG, skinB)
    drawPartLocal(cylinderMesh, 0f, 1.50f, 0.045f, bodyPitchDeg, bodyRollDeg, 0.135f, 0.10f, 0.135f, 0.16f, 0.15f, 0.17f)
    drawPartLocal(sphereMesh, 0f, 1.65f, 0.01f, bodyPitchDeg, bodyRollDeg, 0.20f, 0.26f, 0.22f, skinR, skinG, skinB)
    // Mandibula
    drawPartLocal(sphereMesh, 0f, 1.57f, 0.04f, bodyPitchDeg, bodyRollDeg, 0.15f, 0.13f, 0.16f, skinR * 0.97f, skinG * 0.97f, skinB * 0.97f)

    if (simplifiedLod) {
      drawPartLocal(sphereMesh, 0f, 1.72f, -0.02f, bodyPitchDeg, bodyRollDeg, 0.22f, 0.16f, 0.24f, hairR, hairG, hairB)
      val aOff = sin(armSwingDeg * (PI.toFloat() / 180f)) * 0.26f
      limb(-0.32f, 1.40f, 0f, 0.86f, aOff, 0.13f, skinR, skinG, skinB)
      limb(0.32f, 1.40f, 0f, 0.86f, -aOff, 0.13f, skinR, skinG, skinB)
      return
    }

    // Cabelo preto com franja (referencia): topo, franja frontal e laterais curtas
    drawPartLocal(sphereMesh, 0f, 1.74f, -0.03f, bodyPitchDeg, bodyRollDeg, 0.23f, 0.16f, 0.25f, hairR, hairG, hairB)
    drawPartLocal(sphereMesh, 0f, 1.72f, 0.07f, bodyPitchDeg, bodyRollDeg, 0.22f, 0.12f, 0.13f, hairR, hairG, hairB)
    drawPartLocal(cubeMesh, -0.125f, 1.70f, 0.02f, bodyPitchDeg, bodyRollDeg, 0.05f, 0.16f, 0.20f, hairR, hairG, hairB)
    drawPartLocal(cubeMesh, 0.125f, 1.70f, 0.02f, bodyPitchDeg, bodyRollDeg, 0.05f, 0.16f, 0.20f, hairR, hairG, hairB)
    // Orelhas com brinco, nariz, olhos, sobrancelhas, boca
    joint(-0.135f, 1.67f, 0.01f, 0.07f, skinR, skinG, skinB)
    joint(0.135f, 1.67f, 0.01f, 0.07f, skinR, skinG, skinB)
    joint(-0.145f, 1.62f, 0.02f, 0.028f, 0.85f, 0.87f, 0.90f)
    joint(0.145f, 1.62f, 0.02f, 0.028f, 0.85f, 0.87f, 0.90f)
    drawPartLocal(sphereMesh, 0f, 1.65f, 0.145f, bodyPitchDeg, bodyRollDeg, 0.05f, 0.08f, 0.05f, skinR * 0.94f, skinG * 0.94f, skinB * 0.94f)
    for (side in floatArrayOf(-1f, 1f)) {
      drawPartLocal(sphereMesh, side * 0.062f, 1.70f, 0.125f, bodyPitchDeg, bodyRollDeg, 0.055f, 0.04f, 0.03f, 0.96f, 0.95f, 0.94f)
      drawPartLocal(sphereMesh, side * 0.062f, 1.70f, 0.142f, bodyPitchDeg, bodyRollDeg, 0.028f, 0.03f, 0.02f, 0.10f, 0.07f, 0.05f)
      drawPartLocal(cubeMesh, side * 0.065f, 1.745f, 0.13f, bodyPitchDeg, bodyRollDeg, 0.075f, 0.018f, 0.02f, hairR, hairG, hairB)
    }
    drawPartLocal(cubeMesh, 0f, 1.585f, 0.135f, bodyPitchDeg, bodyRollDeg, 0.07f, 0.016f, 0.02f, 0.45f, 0.26f, 0.24f)

    // Bracos articulados: manga da camiseta, braco, antebraco, mao
    val armFwd = sin(armSwingDeg * (PI.toFloat() / 180f)) * 0.30f
    fun arm(side: Float, handY: Float, handZ: Float, tattoo: Boolean) {
      val shoulderX = side * 0.30f
      val elbowY = (1.40f + handY) * 0.5f + 0.03f
      val elbowZ = handZ * 0.45f
      // Manga oversized ate o cotovelo
      limb(shoulderX, 1.42f, 0f, elbowY, elbowZ, 0.19f, shirtR, shirtG, shirtB)
      joint(shoulderX, elbowY, elbowZ, 0.14f, skinR, skinG, skinB)
      limb(shoulderX, elbowY, elbowZ, handY, handZ, 0.115f, skinR, skinG, skinB)
      if (tattoo) {
        // Tatuagem no antebraco (referencia)
        val ty = (elbowY + handY) * 0.5f
        val tz = (elbowZ + handZ) * 0.5f
        limb(shoulderX, ty + 0.09f, tz - 0.02f, ty - 0.09f, tz + 0.02f, 0.122f, 0.18f, 0.17f, 0.19f)
      }
      // Mao alongada
      drawPartLocal(sphereMesh, shoulderX, handY - 0.05f, handZ, bodyPitchDeg, bodyRollDeg, 0.09f, 0.16f, 0.10f, skinR, skinG, skinB)
    }

    if (weapon != WeaponKind.NONE) {
      // Braco direito estendido segurando a arma; esquerdo apoia armas longas
      arm(-1f, 0.92f, armFwd, tattoo = true)
      val longGun = weapon == WeaponKind.RIFLE || weapon == WeaponKind.SHOTGUN || weapon == WeaponKind.SMG
      if (longGun) {
        arm(1f, 1.30f, 0.42f, tattoo = false)
      }
      // Mao direita no cabo, arma apontando para frente a partir da mao
      val handX = 0.30f
      val handY = 1.36f
      val handZ = 0.48f
      limb(handX, 1.42f, 0f, 1.38f, 0.24f, 0.19f, shirtR, shirtG, shirtB)
      limb(handX, 1.38f, 0.24f, handY, handZ, 0.115f, skinR, skinG, skinB)
      drawPartLocal(sphereMesh, handX, handY, handZ, bodyPitchDeg, bodyRollDeg, 0.10f, 0.13f, 0.12f, skinR, skinG, skinB)
      val barrelLen = when (weapon) {
        WeaponKind.PISTOL -> 0.34f
        WeaponKind.SMG -> 0.55f
        WeaponKind.SHOTGUN -> 0.82f
        WeaponKind.RIFLE -> 0.92f
        WeaponKind.NONE -> 0f
      }
      // Corpo/cano a partir da mao
      drawPartLocal(cubeMesh, handX, handY + 0.07f, handZ + barrelLen * 0.5f, bodyPitchDeg, bodyRollDeg, 0.07f, 0.11f, barrelLen, 0.09f, 0.09f, 0.11f)
      // Cabo na mao
      drawPartLocal(cubeMesh, handX, handY - 0.06f, handZ + 0.02f, bodyPitchDeg + 18f, bodyRollDeg, 0.07f, 0.22f, 0.10f, 0.14f, 0.10f, 0.08f)
      if (longGun) {
        // Coronha no ombro + carregador
        drawPartLocal(cubeMesh, handX, handY + 0.03f, handZ - 0.22f, bodyPitchDeg, bodyRollDeg, 0.08f, 0.16f, 0.34f, 0.12f, 0.09f, 0.07f)
        drawPartLocal(cubeMesh, handX, handY - 0.10f, handZ + 0.28f, bodyPitchDeg + 12f, bodyRollDeg, 0.06f, 0.26f, 0.09f, 0.10f, 0.10f, 0.12f)
        drawPartLocal(cubeMesh, handX, handY + 0.16f, handZ + 0.18f, bodyPitchDeg, bodyRollDeg, 0.05f, 0.07f, 0.16f, 0.08f, 0.08f, 0.10f)
      } else {
        drawPartLocal(cubeMesh, handX, handY + 0.14f, handZ + barrelLen * 0.55f, bodyPitchDeg, bodyRollDeg, 0.04f, 0.05f, 0.10f, 0.08f, 0.08f, 0.10f)
      }
    } else {
      arm(-1f, 0.92f, armFwd, tattoo = true)
      arm(1f, 0.92f, -armFwd, tattoo = false)
    }
  }

  /**
   * Blob shadows com GPU instancing (2.8): coleta todas (frustum culling
   * antes), sobe p/ um buffer dinâmico reutilizado e desenha em 1 draw call.
   * Alpha acompanha o ciclo: forte de dia, só contato à noite.
   */
  private fun renderBlobShadows(frame: GameSimulation.RenderFrame) {
    if (blobProgram == 0 || blobVao == 0) return
    var count = 0
    val alphaScale = environment.blobAlphaScale

    fun addBlob(
      cx: Float, cy: Float, cz: Float,
      yawDeg: Float, scaleX: Float, scaleZ: Float, alpha: Float,
    ) {
      if (count >= MAX_BLOB_INSTANCES) return
      val radius = maxOf(scaleX, scaleZ) * 0.75f
      if (!cameraFrustum.intersectsSphere(cx, cy, cz, radius)) return
      val rad = yawDeg * (PI.toFloat() / 180f)
      val o = count * 8
      blobInstanceData[o] = cx
      blobInstanceData[o + 1] = cy
      blobInstanceData[o + 2] = cz
      blobInstanceData[o + 3] = alpha * alphaScale
      blobInstanceData[o + 4] = cos(rad)
      blobInstanceData[o + 5] = sin(rad)
      blobInstanceData[o + 6] = scaleX
      blobInstanceData[o + 7] = scaleZ
      count++
    }

    if (frame.player.vehicleId == null) {
      val shadowScale = (1.1f - frame.player.position.y * 0.15f).coerceIn(0.45f, 1.25f)
      addBlob(frame.player.position.x, 0.17f, frame.player.position.z, 0f, shadowScale, shadowScale, 0.38f)
    }
    for (npc in frame.npcs) {
      if (npc.vehicleId != null) continue
      addBlob(npc.position.x, 0.17f, npc.position.z, 0f, 0.95f, 0.95f, 0.30f)
    }
    for (v in frame.vehicles) {
      addBlob(v.position.x, 0.05f, v.position.z, v.yawDeg, 2.5f, 4.7f, 0.42f)
    }
    for (rp in frame.remotePlayers) {
      if (rp.isInVehicle && rp.vehicleId != null) {
        continue // blob do carro real ja desenhado
      } else if (rp.isInVehicle) {
        addBlob(rp.position.x, 0.05f, rp.position.z, rp.yawDeg, 2.5f, 4.7f, 0.40f)
      } else {
        addBlob(rp.position.x, 0.17f, rp.position.z, 0f, 1.0f, 1.0f, 0.34f)
      }
    }
    if (count == 0) return

    GLES32.glEnable(GLES32.GL_BLEND)
    GLES32.glBlendFunc(GLES32.GL_SRC_ALPHA, GLES32.GL_ONE_MINUS_SRC_ALPHA)
    GLES32.glDepthMask(false)
    GLES32.glUseProgram(blobProgram)
    if (uBlobVp >= 0) GLES32.glUniformMatrix4fv(uBlobVp, 1, false, viewProjMatrix, 0)

    blobInstanceBuffer.clear()
    blobInstanceBuffer.put(blobInstanceData, 0, count * 8)
    blobInstanceBuffer.position(0)
    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, blobInstanceVbo)
    // Orfana o buffer p/ não travar esperando o frame anterior
    GLES32.glBufferData(
      GLES32.GL_ARRAY_BUFFER, MAX_BLOB_INSTANCES * 8 * 4, null, GLES32.GL_DYNAMIC_DRAW,
    )
    GLES32.glBufferSubData(GLES32.GL_ARRAY_BUFFER, 0, count * 8 * 4, blobInstanceBuffer)
    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, 0)

    GLES32.glBindVertexArray(blobVao)
    GLES32.glDrawElementsInstanced(
      GLES32.GL_TRIANGLES, 6, GLES32.GL_UNSIGNED_INT, 0, count,
    )
    GLES32.glBindVertexArray(0)
    DrawStats.record(6, count)

    GLES32.glDepthMask(true)
    GLES32.glDisable(GLES32.GL_BLEND)
  }

  /** VAO do quad XZ + atributos instanciados das blob shadows. */
  private fun createBlobInstancedMesh() {
    val vaos = IntArray(1)
    val vbos = IntArray(2)
    val ebos = IntArray(1)
    GLES32.glGenVertexArrays(1, vaos, 0)
    GLES32.glGenBuffers(2, vbos, 0)
    GLES32.glGenBuffers(1, ebos, 0)
    blobVao = vaos[0]
    blobQuadVbo = vbos[0]
    blobInstanceVbo = vbos[1]
    blobQuadEbo = ebos[0]

    // Quad XZ unitário: pos3 + uv2 (mesma geometria do quadXzMesh antigo)
    val quadVerts = floatArrayOf(
      -0.5f, 0f, -0.5f, 0f, 0f,
       0.5f, 0f, -0.5f, 1f, 0f,
       0.5f, 0f,  0.5f, 1f, 1f,
      -0.5f, 0f,  0.5f, 0f, 1f,
    )
    val quadIndices = intArrayOf(0, 2, 1, 0, 3, 2)
    val vBuf = ByteBuffer.allocateDirect(quadVerts.size * 4)
      .order(ByteOrder.nativeOrder()).asFloatBuffer()
      .apply { put(quadVerts); position(0) }
    val iBuf = ByteBuffer.allocateDirect(quadIndices.size * 4)
      .order(ByteOrder.nativeOrder()).asIntBuffer()
      .apply { put(quadIndices); position(0) }

    GLES32.glBindVertexArray(blobVao)
    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, blobQuadVbo)
    GLES32.glBufferData(GLES32.GL_ARRAY_BUFFER, quadVerts.size * 4, vBuf, GLES32.GL_STATIC_DRAW)
    GLES32.glBindBuffer(GLES32.GL_ELEMENT_ARRAY_BUFFER, blobQuadEbo)
    GLES32.glBufferData(GLES32.GL_ELEMENT_ARRAY_BUFFER, quadIndices.size * 4, iBuf, GLES32.GL_STATIC_DRAW)
    GLES32.glEnableVertexAttribArray(0)
    GLES32.glVertexAttribPointer(0, 3, GLES32.GL_FLOAT, false, 5 * 4, 0)
    GLES32.glEnableVertexAttribArray(2)
    GLES32.glVertexAttribPointer(2, 2, GLES32.GL_FLOAT, false, 5 * 4, 3 * 4)

    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, blobInstanceVbo)
    GLES32.glBufferData(
      GLES32.GL_ARRAY_BUFFER, MAX_BLOB_INSTANCES * 8 * 4, null, GLES32.GL_DYNAMIC_DRAW,
    )
    GLES32.glEnableVertexAttribArray(5)
    GLES32.glVertexAttribPointer(5, 4, GLES32.GL_FLOAT, false, 8 * 4, 0)
    GLES32.glVertexAttribDivisor(5, 1)
    GLES32.glEnableVertexAttribArray(6)
    GLES32.glVertexAttribPointer(6, 4, GLES32.GL_FLOAT, false, 8 * 4, 4 * 4)
    GLES32.glVertexAttribDivisor(6, 1)

    GLES32.glBindVertexArray(0)
    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, 0)
  }

  private fun renderPostProcessPass(preset: GraphicsPreset, cameraPos: Vec3) {
    GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, 0)
    GLES32.glViewport(0, 0, surfaceWidth, surfaceHeight)
    GLES32.glDisable(GLES32.GL_DEPTH_TEST)
    GLES32.glDisable(GLES32.GL_CULL_FACE)

    GLES32.glUseProgram(postProgram)

    GLES32.glActiveTexture(GLES32.GL_TEXTURE0)
    GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, sceneColorTex)
    GLES32.glUniform1i(uPostScene, 0)

    GLES32.glActiveTexture(GLES32.GL_TEXTURE1)
    GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, sceneDepthTex)
    GLES32.glUniform1i(uPostDepth, 1)

    GLES32.glUniform2f(uPostTexel, 1f / sceneWidth, 1f / sceneHeight)
    GLES32.glUniform1i(uPostFxaa, if (preset.useFxaa) 1 else 0)
    GLES32.glUniform1i(uPostSsao, if (preset.useSsao) 1 else 0)
    GLES32.glUniform1i(uPostBloom, if (preset.useBloom) 1 else 0)
    GLES32.glUniform1i(uPostVol, if (preset.useVolumetricLight) 1 else 0)

    val swx = cameraPos.x + sunDir.x * 120f
    val swy = cameraPos.y + sunDir.y * 120f
    val swz = cameraPos.z + sunDir.z * 120f
    val clipX = viewProjMatrix[0] * swx + viewProjMatrix[4] * swy + viewProjMatrix[8] * swz + viewProjMatrix[12]
    val clipY = viewProjMatrix[1] * swx + viewProjMatrix[5] * swy + viewProjMatrix[9] * swz + viewProjMatrix[13]
    val clipW = viewProjMatrix[3] * swx + viewProjMatrix[7] * swy + viewProjMatrix[11] * swz + viewProjMatrix[15]
    val sunVisible = if (clipW > 0.1f && abs(clipX / clipW) < 1.4f && abs(clipY / clipW) < 1.4f) 1f else 0f
    val sunU = if (clipW > 0.1f) (clipX / clipW) * 0.5f + 0.5f else 0.5f
    val sunV = if (clipW > 0.1f) (clipY / clipW) * 0.5f + 0.5f else 0.8f

    GLES32.glUniform2f(uPostSunPos, sunU, sunV)
    // Volumétrico só com sol de verdade (à noite a lua não gera shaft)
    GLES32.glUniform1f(uPostSunVis, sunVisible * (1f - environment.nightFactor))
    if (uPostSunColor >= 0) {
      GLES32.glUniform3f(uPostSunColor, environment.sunColor[0], environment.sunColor[1], environment.sunColor[2])
    }
    if (uPostFar >= 0) GLES32.glUniform1f(uPostFar, preset.viewDistance)
    if (uPostExposure >= 0) GLES32.glUniform1f(uPostExposure, environment.exposure)
    if (uPostMotionBlur >= 0) GLES32.glUniform2f(uPostMotionBlur, motionBlurUvX, motionBlurUvY)

    GLES32.glBindVertexArray(screenQuadVao)
    GLES32.glDrawArrays(GLES32.GL_TRIANGLES, 0, 6)
    GLES32.glBindVertexArray(0)
    DrawStats.record(6)

    GLES32.glEnable(GLES32.GL_DEPTH_TEST)
    GLES32.glEnable(GLES32.GL_CULL_FACE)
  }

  private fun rebuildShadowFbo(size: Int) {
    if (shadowFbo != 0) {
      GLES32.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
      GLES32.glDeleteTextures(1, intArrayOf(shadowDepthTex), 0)
    }
    val fbos = IntArray(1)
    val texs = IntArray(1)
    GLES32.glGenFramebuffers(1, fbos, 0)
    GLES32.glGenTextures(1, texs, 0)

    GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, texs[0])
    GLES32.glTexImage2D(GLES32.GL_TEXTURE_2D, 0, GLES32.GL_DEPTH_COMPONENT16, size, size, 0, GLES32.GL_DEPTH_COMPONENT, GLES32.GL_UNSIGNED_SHORT, null)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_MIN_FILTER, GLES32.GL_NEAREST)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_MAG_FILTER, GLES32.GL_NEAREST)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_WRAP_S, GLES32.GL_CLAMP_TO_EDGE)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_WRAP_T, GLES32.GL_CLAMP_TO_EDGE)

    GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, fbos[0])
    GLES32.glFramebufferTexture2D(GLES32.GL_FRAMEBUFFER, GLES32.GL_DEPTH_ATTACHMENT, GLES32.GL_TEXTURE_2D, texs[0], 0)
    GLES32.glDrawBuffers(1, intArrayOf(GLES32.GL_NONE), 0)
    GLES32.glReadBuffer(GLES32.GL_NONE)
    val status = GLES32.glCheckFramebufferStatus(GLES32.GL_FRAMEBUFFER)
    GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, 0)

    if (status != GLES32.GL_FRAMEBUFFER_COMPLETE) {
      GLES32.glDeleteFramebuffers(1, fbos, 0)
      GLES32.glDeleteTextures(1, texs, 0)
      shadowFbo = 0
      shadowDepthTex = 0
      currentShadowSize = size
      return
    }

    shadowFbo = fbos[0]
    shadowDepthTex = texs[0]
    currentShadowSize = size
  }

  private fun rebuildSceneFbo(width: Int, height: Int) {
    if (sceneFbo != 0) {
      GLES32.glDeleteFramebuffers(1, intArrayOf(sceneFbo), 0)
      GLES32.glDeleteTextures(2, intArrayOf(sceneColorTex, sceneDepthTex), 0)
    }
    val fbos = IntArray(1)
    val texs = IntArray(2)
    GLES32.glGenFramebuffers(1, fbos, 0)
    GLES32.glGenTextures(2, texs, 0)

    GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, texs[0])
    GLES32.glTexImage2D(GLES32.GL_TEXTURE_2D, 0, GLES32.GL_RGBA8, width, height, 0, GLES32.GL_RGBA, GLES32.GL_UNSIGNED_BYTE, null)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_MIN_FILTER, GLES32.GL_LINEAR)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_MAG_FILTER, GLES32.GL_LINEAR)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_WRAP_S, GLES32.GL_CLAMP_TO_EDGE)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_WRAP_T, GLES32.GL_CLAMP_TO_EDGE)

    GLES32.glBindTexture(GLES32.GL_TEXTURE_2D, texs[1])
    GLES32.glTexImage2D(GLES32.GL_TEXTURE_2D, 0, GLES32.GL_DEPTH_COMPONENT24, width, height, 0, GLES32.GL_DEPTH_COMPONENT, GLES32.GL_UNSIGNED_INT, null)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_MIN_FILTER, GLES32.GL_NEAREST)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_MAG_FILTER, GLES32.GL_NEAREST)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_WRAP_S, GLES32.GL_CLAMP_TO_EDGE)
    GLES32.glTexParameteri(GLES32.GL_TEXTURE_2D, GLES32.GL_TEXTURE_WRAP_T, GLES32.GL_CLAMP_TO_EDGE)

    GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, fbos[0])
    GLES32.glFramebufferTexture2D(GLES32.GL_FRAMEBUFFER, GLES32.GL_COLOR_ATTACHMENT0, GLES32.GL_TEXTURE_2D, texs[0], 0)
    GLES32.glFramebufferTexture2D(GLES32.GL_FRAMEBUFFER, GLES32.GL_DEPTH_ATTACHMENT, GLES32.GL_TEXTURE_2D, texs[1], 0)
    val status = GLES32.glCheckFramebufferStatus(GLES32.GL_FRAMEBUFFER)
    GLES32.glBindFramebuffer(GLES32.GL_FRAMEBUFFER, 0)

    if (status != GLES32.GL_FRAMEBUFFER_COMPLETE) {
      GLES32.glDeleteFramebuffers(1, fbos, 0)
      GLES32.glDeleteTextures(2, texs, 0)
      sceneFbo = 0
      sceneColorTex = 0
      sceneDepthTex = 0
      sceneWidth = width
      sceneHeight = height
      return
    }

    sceneFbo = fbos[0]
    sceneColorTex = texs[0]
    sceneDepthTex = texs[1]
    sceneWidth = width
    sceneHeight = height
  }

  private fun createFullscreenQuadVao(): Int {
    val verts = floatArrayOf(
      -1f, -1f, 0f, 0f,
       1f, -1f, 1f, 0f,
       1f,  1f, 1f, 1f,
      -1f, -1f, 0f, 0f,
       1f,  1f, 1f, 1f,
      -1f,  1f, 0f, 1f,
    )
    val vaos = IntArray(1)
    val vbos = IntArray(1)
    GLES32.glGenVertexArrays(1, vaos, 0)
    GLES32.glGenBuffers(1, vbos, 0)

    val buf = ByteBuffer.allocateDirect(verts.size * 4)
      .order(ByteOrder.nativeOrder())
      .asFloatBuffer()
      .apply { put(verts); position(0) }

    GLES32.glBindVertexArray(vaos[0])
    GLES32.glBindBuffer(GLES32.GL_ARRAY_BUFFER, vbos[0])
    GLES32.glBufferData(GLES32.GL_ARRAY_BUFFER, verts.size * 4, buf, GLES32.GL_STATIC_DRAW)

    GLES32.glEnableVertexAttribArray(0)
    GLES32.glVertexAttribPointer(0, 2, GLES32.GL_FLOAT, false, 4 * 4, 0)
    GLES32.glEnableVertexAttribArray(1)
    GLES32.glVertexAttribPointer(1, 2, GLES32.GL_FLOAT, false, 4 * 4, 2 * 4)

    GLES32.glBindVertexArray(0)
    return vaos[0]
  }

  companion object {
    private const val MAX_BLOB_INSTANCES = 256
  }
}
