package com.example.engine.graphics

/**
 * Perfis gráficos do REDGOV (2.8). A ordem do enum é a ordem de qualidade:
 * LEVE < MÉDIO < ALTO < ULTRA. O governador adaptativo usa [ordinal] para
 * subir/descer um degrau por vez, sempre abaixo do teto escolhido/RAM.
 */
enum class GraphicsPreset(
  val title: String,
  val subtitle: String,
  val surfaceScale: Float,
  val useFastShader: Boolean,
  val useDynamicShadows: Boolean,
  val shadowMapSize: Int,
  val useBlobShadows: Boolean,
  val useReflections: Boolean,
  val useFxaa: Boolean,
  val useSsao: Boolean,
  val useBloom: Boolean,
  val useVolumetricLight: Boolean,
  val viewDistance: Float,
  val fogStart: Float,
  val fogEnd: Float,
  val useOffscreenPostProcess: Boolean,
  /** Distância (m) a partir da qual NPC/remoto usa o corpo procedural simplificado. */
  val npcSimplifiedDistance: Float,
  /** Teto de personagens skinned animados por frame (protagonista sempre entra). */
  val maxSkinnedCharacters: Int,
  /** Distância (m) a partir da qual detalhes pequenos de veículo são cortados. */
  val vehicleDetailDistance: Float,
  /** Motion blur de câmera no post só existe nos perfis com folga de GPU. */
  val motionBlurAllowed: Boolean,
) {
  LEVE(
    title = "LEVE",
    subtitle = "Celulares de entrada (2–4GB RAM) • Escala 72% • Shader leve • Sombras blob instanciadas",
    surfaceScale = 0.72f,
    useFastShader = true,
    useDynamicShadows = false,
    shadowMapSize = 512,
    useBlobShadows = true,
    useReflections = false,
    useFxaa = false,
    useSsao = false,
    useBloom = false,
    useVolumetricLight = false,
    viewDistance = 150f,
    fogStart = 78f,
    fogEnd = 145f,
    useOffscreenPostProcess = false,
    npcSimplifiedDistance = 22f,
    maxSkinnedCharacters = 6,
    vehicleDetailDistance = 38f,
    motionBlurAllowed = false,
  ),
  MEDIO(
    title = "MÉDIO",
    subtitle = "Equilibrado • Escala 90% • Sombras 1024px • FXAA • Ciclo dia/noite completo",
    surfaceScale = 0.90f,
    useFastShader = false,
    useDynamicShadows = true,
    shadowMapSize = 1024,
    useBlobShadows = false,
    useReflections = false,
    useFxaa = true,
    useSsao = false,
    useBloom = false,
    useVolumetricLight = false,
    viewDistance = 210f,
    fogStart = 110f,
    fogEnd = 205f,
    useOffscreenPostProcess = true,
    npcSimplifiedDistance = 34f,
    maxSkinnedCharacters = 10,
    vehicleDetailDistance = 58f,
    motionBlurAllowed = false,
  ),
  ALTO(
    title = "ALTO",
    subtitle = "Intermediário forte • Escala 97% • Sombras 1536px • Reflexos • Bloom • Motion blur opcional",
    surfaceScale = 0.97f,
    useFastShader = false,
    useDynamicShadows = true,
    shadowMapSize = 1536,
    useBlobShadows = false,
    useReflections = true,
    useFxaa = true,
    useSsao = false,
    useBloom = true,
    useVolumetricLight = false,
    viewDistance = 260f,
    fogStart = 132f,
    fogEnd = 250f,
    useOffscreenPostProcess = true,
    npcSimplifiedDistance = 48f,
    maxSkinnedCharacters = 14,
    vehicleDetailDistance = 82f,
    motionBlurAllowed = true,
  ),
  ULTRA(
    title = "ULTRA",
    subtitle = "Qualidade máxima • 100% nativo • Sombras 2048px • Reflexos • SSAO • Bloom • Volumétrico",
    surfaceScale = 1.0f,
    useFastShader = false,
    useDynamicShadows = true,
    shadowMapSize = 2048,
    useBlobShadows = false,
    useReflections = true,
    useFxaa = true,
    useSsao = true,
    useBloom = true,
    useVolumetricLight = true,
    viewDistance = 300f,
    fogStart = 150f,
    fogEnd = 290f,
    useOffscreenPostProcess = true,
    npcSimplifiedDistance = 65f,
    maxSkinnedCharacters = 18,
    vehicleDetailDistance = 115f,
    motionBlurAllowed = true,
  ),
  ;

  /** Um degrau acima, sem passar de [ceiling]. */
  fun steppedUp(ceiling: GraphicsPreset): GraphicsPreset =
    entries[minOf(ordinal + 1, ceiling.ordinal)]

  /** Um degrau abaixo, sem passar de LEVE. */
  fun steppedDown(): GraphicsPreset = entries[maxOf(ordinal - 1, 0)]

  companion object {
    /**
     * Teto do modo Automático pela RAM total do aparelho. O preset efetivo
     * inicial continua conservador (ver [initialAutoPreset]): um Galaxy A14
     * de 4GB abre em LEVE, como antes, e só sobe se sustentar FPS.
     */
    fun autoCeilingForRam(totalRamMb: Long): GraphicsPreset = when {
      totalRamMb <= 0L -> MEDIO
      totalRamMb <= 2800L -> LEVE
      totalRamMb <= 4600L -> MEDIO
      totalRamMb <= 8000L -> ALTO
      else -> ULTRA
    }

    /** Preset efetivo ao ligar o Automático: um degrau abaixo do teto, no máximo MÉDIO. */
    fun initialAutoPreset(ceiling: GraphicsPreset): GraphicsPreset =
      entries[minOf(maxOf(ceiling.ordinal - 1, 0), MEDIO.ordinal)]

    /** Nome salvo antigo ("MAXIMO", pré-2.8) continua restaurando como ULTRA. */
    fun fromSavedName(name: String?): GraphicsPreset? = when (name) {
      null -> null
      "MAXIMO" -> ULTRA
      else -> entries.firstOrNull { it.name == name }
    }
  }
}

/**
 * Diagnóstico real do renderer, atualizado ~2x/s (nunca por frame).
 * Todos os contadores vêm dos draws de verdade do último frame amostrado.
 */
data class GraphicsDiagnostics(
  val fps: Int = 0,
  val frameMsAvg: Float = 0f,
  val frameMsP95: Float = 0f,
  val drawCalls: Int = 0,
  val triangles: Int = 0,
  val modelChunksDrawn: Int = 0,
  val modelChunksTotal: Int = 0,
  val staticChunksDrawn: Int = 0,
  val staticChunksTotal: Int = 0,
  val effectivePreset: GraphicsPreset = GraphicsPreset.LEVE,
  val autoQuality: Boolean = true,
  /** Escala real de renderização (preset × resolução dinâmica), 0..1. */
  val resolutionScale: Float = 1f,
  val javaHeapMb: Int = 0,
  val nativeHeapMb: Int = 0,
  /** Hora do ciclo dia/noite, 0..24. */
  val timeOfDayHours: Float = EnvironmentCycle.START_HOUR,
)
