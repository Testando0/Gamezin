package com.example.game.simulation

import com.example.engine.graphics.EnvironmentCycle
import com.example.engine.graphics.GraphicsDiagnostics
import com.example.engine.graphics.GraphicsPreset
import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.math.clamp
import com.example.engine.math.lerp
import com.example.engine.math.lerpAngleDeg
import com.example.engine.math.lerpVec3
import com.example.engine.math.wrapAngleDeg
import com.example.game.audio.AmbienceRegion
import com.example.game.audio.SoundEffectsEngine
import com.example.game.model.CarCatalog
import com.example.game.model.ContextualAction
import com.example.game.model.ElevatorLayout
import com.example.game.model.ElevatorPhase
import com.example.game.model.ElevatorState
import com.example.game.model.HudSnapshot
import com.example.game.model.InteractKind
import com.example.game.model.InventoryItem
import com.example.game.model.MarkerKind
import com.example.game.model.MinimapMarker
import com.example.game.model.HouseDef
import com.example.game.model.NpcMood
import com.example.game.model.NpcRole
import com.example.game.model.NpcState
import com.example.game.model.PlayerPosture
import com.example.game.model.PlayerState
import com.example.game.model.ProjectedNametag
import com.example.game.model.OutfitCatalog
import com.example.game.model.RemotePlayerState
import com.example.game.model.ShopAction
import com.example.game.model.ShopCategory
import com.example.game.model.ShopDefinition
import com.example.game.model.TracerEffect
import com.example.game.model.ShopItem
import com.example.game.model.VehicleKind
import com.example.game.model.VehicleSeats
import com.example.game.model.VehicleState
import com.example.game.model.WeaponKind
import com.example.game.model.WeaponSkinCatalog
import com.example.game.multiplayer.ChatMessage
import com.example.game.multiplayer.GhostCityWebSocketClient
import com.example.game.multiplayer.MultiplayerStatus
import com.example.game.multiplayer.VoiceChatManager
import com.example.game.world.GhostCityWorld
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class GameSimulation(
  private val world: GhostCityWorld,
  private val sfx: SoundEffectsEngine,
) {
  companion object {
    /** Limite do pais (REDGOV 2.0): Redland + Vila Aurora + Porto Alto. */
    const val WORLD_BOUND = 620f
  }
  data class RenderFrame(
    val player: PlayerState,
    val vehicles: List<VehicleState>,
    val npcs: List<NpcState>,
    val remotePlayers: List<RemotePlayerState>,
    val tracers: List<TracerEffect>,
    val cameraPos: Vec3,
    val cameraTarget: Vec3,
    /** Preset escolhido/teto do Automático; o efetivo quem decide é o renderer. */
    val graphicsPreset: GraphicsPreset,
    val graphicsAuto: Boolean = true,
    val motionBlurEnabled: Boolean = true,
    val motionBlurIntensity: Float = 0.5f,
    val elapsedTime: Float,
    val elevator: ElevatorState = ElevatorState(),
  )

  private val stateLock = Any()

  private var player = PlayerState()
  private var playerUsername = "RedPlayer"
  private val localPlayerId = UUID.randomUUID().toString().take(8)
  private var localShirtColor = shirtColorFromName("RedPlayer")

  private val vehicles = world.createInitialVehicles().toMutableList()
  private val npcs = world.createInitialNpcs().toMutableList()
  private val inventory = ArrayList<InventoryItem>()
  private val remotePlayers = LinkedHashMap<String, RemotePlayerState>()
  private val chatMessages = ArrayList<ChatMessage>()

  private var graphicsPreset = GraphicsPreset.MEDIO
  private var graphicsAuto = true
  private var motionBlurEnabled = true
  private var motionBlurIntensity = 0.5f
  private var measuredFps = 60
  private var ambienceAccum = 10f // força a 1ª atualização do ambiente já no início
  private var elapsedTime = 0f
  private var isPaused = false

  // Camera orbital spring-arm state
  private var cameraYawDeg = 0f
  private var cameraPitchDeg = 9f
  private var smoothCamPos = Vec3(0f, 3.0f, 20.5f)
  private var smoothCamTarget = Vec3(0f, 1.45f, 15.5f)

  // Live player touch inputs
  @Volatile private var joyX = 0f
  @Volatile private var joyY = 0f
  @Volatile private var sprintHeld = false
  @Volatile private var gasHeld = false
  @Volatile private var brakeHeld = false
  @Volatile private var handbrakeHeld = false
  @Volatile private var steerInput = 0f // -1 (left) .. +1 (right)
  @Volatile private var jumpQueued = false
  @Volatile private var hornQueued = false

  // Notifications
  // Emprego RedCorp: 0 sem tarefa, 1..3 entrega ativa
  private var jobStage = 0
  private var jobTarget = Vec3.ZERO
  private var jobReward = 0
  private var jobLabel = ""

  // Elevador do Residencial Redland (2.2): cabine, portas e andares
  private var elevator = ElevatorState()
  private var elevatorPendingFloor = 0
  private var elevatorOpenWait = 0f
  private var elevatorMoveTimer = 0f
  private var elevatorMoveDuration = 1f
  private var elevatorFromFloor = 0
  private var elevatorFromCenter = ElevatorLayout.dockCenter(0)
  private var elevatorRiding = false
  private var elevatorPlayerOffset = Vec3.ZERO
  private var elevatorPanelOpen = false
  // Natacao (2.2)
  private var isSwimmingState = false
  private var waterToastCooldown = 0f

  // 2.4: economia/posse. onPersist e ligado pelo ViewModel (SharedPreferences)
  // e chamado apos toda mudanca economica, sono e pagamento de trabalho.
  @Volatile var onPersist: (() -> Unit)? = null
  private val ownedCarCatalogIds = LinkedHashSet<String>()
  private var wantedLevel = 0 // multas pendentes (batidas fortes); FINE zera
  private val openDoorIds = HashSet<String>()
  private var nitroActive = false
  private var fuelToastCooldown = 0f
  private var damageToastCooldown = 0f

  private var toastText: String? = null
  private var toastTimer = 0f
  private var hudPushAccum = 0f

  // Multiplayer WebSocket state
  private var multiplayerStatus = MultiplayerStatus.DISCONNECTED
  private var multiplayerStatusDetail: String? = null
  private var multiplayerPingMs = 0
  private var onlineCount = 1
  private var currentRoom = ""
  private var roomCode: String? = null
  private val netExecutor = Executors.newSingleThreadExecutor()

  private var lastSkidTime = -10f
  private var stateSendAccum = 0f
  private var heartbeatAccum = 0f
  private var pingAccum = 0f
  private var lastSentPos = Vec3(0f, 0f, 15.5f)
  private var lastSentYaw = 180f
  private var lastSentPosture = PlayerPosture.IDLE
  private var lastSentInVehicle = false
  private var lastSentVehicleKey = "" // "vehId:seat" (2.6)

  // Chat de voz por proximidade (2.5): P2P WebRTC, sinalizacao pela sala.
  private var voiceSyncAccum = 0f
  private val voiceManager: VoiceChatManager = VoiceChatManager(
    sendSignal = { type, toPeerId, payload ->
      netExecutor.execute { wsClient.sendVoiceSignal(type, toPeerId, payload) }
    },
    onStateChanged = { pushHudNow() },
  )

  private val wsClient: GhostCityWebSocketClient = GhostCityWebSocketClient(
    object : GhostCityWebSocketClient.Listener {
      override fun onStatusChanged(status: MultiplayerStatus, detail: String?) {
        synchronized(stateLock) {
          multiplayerStatus = status
          multiplayerStatusDetail = detail
          if (status == MultiplayerStatus.DISCONNECTED || status == MultiplayerStatus.ERROR) {
            voiceManager.shutdown()
            remotePlayers.clear()
            releaseAllRemoteDriversLocked()
            multiplayerPingMs = 0
            onlineCount = 1
            roomCode = null
          }
          if (status == MultiplayerStatus.CONNECTED) {
            appendChatLocked(
              ChatMessage(
                id = "sys_${System.nanoTime()}",
                senderName = "Redland",
                text = "Conectado como $playerUsername na sala $currentRoom",
                isSystem = true,
              )
            )
            stateSendAccum = 1f
          }
        }
        pushHudNow()
      }

      override fun onRemoteState(
        playerId: String,
        username: String,
        pos: Vec3,
        yawDeg: Float,
        posture: PlayerPosture,
        isInVehicle: Boolean,
        vehicleColorRgb: FloatArray,
        shirtColorRgb: FloatArray,
        vehicleId: String?,
        vehicleSeat: Int,
        vehicleKind: VehicleKind?,
        vehicleSpeed: Float,
      ) {
        synchronized(stateLock) {
          val existing = remotePlayers[playerId]
          // Motorista remoto: garante o carro local (replica se for carro
          // comprado que so existe no aparelho dele) e marca quem dirige.
          var localVehicleId: String? = null
          if (isInVehicle && vehicleId != null && vehicleSeat >= 0) {
            localVehicleId = ensureRemoteVehicleLocked(
              vehicleId, vehicleKind, vehicleColorRgb, pos, yawDeg,
            )
          }
          if (existing?.vehicleSeat == 0 && existing.vehicleId != null &&
            (vehicleSeat != 0 || vehicleId != existing.vehicleId)
          ) {
            releaseRemoteDriverLocked(playerId)
          }
          if (localVehicleId != null && vehicleSeat == 0) {
            val idx = vehicles.indexOfFirst { it.id == localVehicleId }
            if (idx >= 0) {
              val v = vehicles[idx]
              val snapCar = v.position.xzDistanceTo(pos) > 16f
              vehicles[idx] = v.copy(
                remoteDriverId = playerId,
                isTraffic = false,
                position = if (snapCar) pos else v.position,
                yawDeg = if (snapCar) yawDeg else v.yawDeg,
                speed = vehicleSpeed,
              )
            }
          }
          if (existing == null) {
            remotePlayers[playerId] = RemotePlayerState(
              id = playerId,
              username = username,
              position = pos,
              targetPosition = pos,
              yawDeg = yawDeg,
              targetYawDeg = yawDeg,
              posture = posture,
              isInVehicle = isInVehicle,
              vehicleId = if (isInVehicle) vehicleId else null,
              vehicleSeat = if (isInVehicle) vehicleSeat else -1,
              vehicleKind = vehicleKind,
              vehicleSpeed = vehicleSpeed,
              vehicleColorRgb = vehicleColorRgb,
              shirtColorRgb = shirtColorRgb,
            )
          } else {
            val snap = existing.position.xzDistanceTo(pos) > 16f
            remotePlayers[playerId] = existing.copy(
              username = username,
              position = if (snap) pos else existing.position,
              targetPosition = pos,
              yawDeg = if (snap) yawDeg else existing.yawDeg,
              targetYawDeg = yawDeg,
              posture = posture,
              isInVehicle = isInVehicle,
              vehicleId = if (isInVehicle) vehicleId else null,
              vehicleSeat = if (isInVehicle) vehicleSeat else -1,
              vehicleKind = vehicleKind,
              vehicleSpeed = vehicleSpeed,
              vehicleColorRgb = vehicleColorRgb,
              shirtColorRgb = shirtColorRgb,
            )
          }
          onlineCount = max(onlineCount, remotePlayers.size + 1)
          resolveSeatConflictsLocked()
        }
      }

      override fun onSeatDenied(vehicleId: String, seat: Int) {
        synchronized(stateLock) {
          // Servidor: outro jogador ja estava neste banco. Troca de banco
          // (ou desce) em vez de ficar sobreposto.
          val v = player.vehicleId?.let { vid -> vehicles.firstOrNull { it.id == vid } }
          if (v != null && player.vehicleSeat == seat && syncVehicleId(v) == vehicleId) {
            moveLocalToFreeSeatOrExitLocked(v, "Esse banco já estava ocupado!")
          }
        }
        pushHudNow()
      }

      override fun onRemoteLeave(playerId: String) {
        synchronized(stateLock) {
          releaseRemoteDriverLocked(playerId)
          val removed = remotePlayers.remove(playerId)
          onlineCount = max(1, remotePlayers.size + 1)
          if (removed != null) {
            appendChatLocked(
              ChatMessage(
                id = "leave_${System.nanoTime()}",
                senderName = "Redland",
                text = "${removed.username} saiu da sala",
                isSystem = true,
              )
            )
          }
        }
        pushHudNow()
      }

      override fun onRemoteHorn(pos: Vec3) {
        var listener: Vec3? = null
        var listenerYaw = 0f
        synchronized(stateLock) {
          if (player.position.xzDistanceTo(pos) < 60f) {
            listener = player.position
            listenerYaw = player.yawDeg
            scareNpcsAround(pos, 15f)
          }
        }
        listener?.let { sfx.playCarHornAt(it, pos, listenerYaw) }
      }

      override fun onChatMessage(senderId: String, username: String, message: String) {
        synchronized(stateLock) {
          val isSys = senderId == "system"
          appendChatLocked(
            ChatMessage(
              id = "msg_${System.nanoTime()}_${senderId}",
              senderName = username,
              text = message,
              isSystem = isSys,
            )
          )
          if (!isSys) {
            val remote = remotePlayers[senderId]
            if (remote != null) {
              remotePlayers[senderId] = remote.copy(
                lastChatMessage = message.take(48),
                chatTimer = 5.5f,
              )
            }
          }
        }
        pushHudNow()
      }

      override fun onRoomReady(roomCode: String, created: Boolean) {
        synchronized(stateLock) {
          currentRoom = roomCode
          this@GameSimulation.roomCode = roomCode
          multiplayerStatus = MultiplayerStatus.CONNECTED
          multiplayerStatusDetail = "Sala $roomCode"
          appendChatLocked(
            ChatMessage(
              id = "sys_${System.nanoTime()}",
              senderName = "Redland",
              text = if (created) "Sala criada! Codigo: $roomCode" else "Voce entrou na sala $roomCode",
              isSystem = true,
            )
          )
          if (created) showToast("Sala criada! Codigo: $roomCode")
          stateSendAccum = 1f
          voiceManager.onRoomJoined(localPlayerId)
        }
        pushHudNow()
      }

      override fun onVoiceSignal(
        fromPeerId: String,
        type: String,
        payload: org.json.JSONObject,
      ) {
        voiceManager.onSignal(fromPeerId, type, payload)
      }

      override fun onMetricsUpdated(pingMs: Int, onlineCount: Int) {
        synchronized(stateLock) {
          if (pingMs > 0) multiplayerPingMs = pingMs
          this@GameSimulation.onlineCount = max(onlineCount, remotePlayers.size + 1)
        }
      }
    }
  )

  private val _hudState = MutableStateFlow(buildHudSnapshot())
  val hudState: StateFlow<HudSnapshot> = _hudState.asStateFlow()

  private val _activeShop = MutableStateFlow<ShopDefinition?>(null)
  val activeShop: StateFlow<ShopDefinition?> = _activeShop.asStateFlow()

  private val _projectedNametags = MutableStateFlow<List<ProjectedNametag>>(emptyList())
  val projectedNametags: StateFlow<List<ProjectedNametag>> = _projectedNametags.asStateFlow()

  /** Diagnóstico do renderer (~2x/s), fora do HUD p/ não empurrar snapshot à toa. */
  private val _graphicsDiagnostics = MutableStateFlow(GraphicsDiagnostics())
  val graphicsDiagnostics: StateFlow<GraphicsDiagnostics> = _graphicsDiagnostics.asStateFlow()

  /** Ligado pelo ViewModel: persiste preset/automático/motion blur (2.8). */
  @Volatile var onGraphicsSettingsChanged: ((GraphicsPreset, Boolean, Boolean, Float) -> Unit)? = null

  private val frameVehiclesBuffer = ArrayList<VehicleState>(8)
  private val frameNpcsBuffer = ArrayList<NpcState>(16)
  private val frameRemotePlayersBuffer = ArrayList<RemotePlayerState>(16)
  private val tracers = ArrayList<TracerEffect>()
  private var hasInitializedPreset = false

  private fun shirtColorFromName(name: String): FloatArray {
    val hash = abs(name.hashCode())
    val palette = arrayOf(
      floatArrayOf(0.14f, 0.22f, 0.42f),
      floatArrayOf(0.84f, 0.24f, 0.48f),
      floatArrayOf(0.16f, 0.62f, 0.56f),
      floatArrayOf(0.76f, 0.36f, 0.18f),
      floatArrayOf(0.42f, 0.28f, 0.78f),
      floatArrayOf(0.20f, 0.52f, 0.88f),
    )
    return palette[hash % palette.size]
  }

  private fun appendChatLocked(msg: ChatMessage) {
    chatMessages.add(msg)
    if (chatMessages.size > 40) {
      chatMessages.removeAt(0)
    }
  }

  fun updateProjectedNametags(tags: List<ProjectedNametag>) {
    if (tags.isEmpty() && _projectedNametags.value.isEmpty()) return
    _projectedNametags.value = tags
  }

  fun setUsername(rawName: String): String {
    val sanitized = rawName
      .trim()
      .replace(Regex("[^A-Za-z0-9_.-]"), "")
      .take(16)
    val finalName = if (sanitized.length >= 3) sanitized else "RedPlayer"

    val shouldBroadcast: Boolean
    val pSnapshot: PlayerState
    val shirtSnapshot: FloatArray
    val carColor: FloatArray
    var activeCarSnapshot: VehicleState? = null
    synchronized(stateLock) {
      playerUsername = finalName
      localShirtColor = shirtColorFromName(finalName)
      showToast("Username definido: $finalName")
      shouldBroadcast = multiplayerStatus == MultiplayerStatus.CONNECTED
      if (shouldBroadcast) {
        stateSendAccum = 1f
      }
      pSnapshot = player
      shirtSnapshot = localShirtColor
      val activeCar = player.vehicleId?.let { vid -> vehicles.firstOrNull { it.id == vid } }
      carColor = activeCar?.colorRgb ?: floatArrayOf(0.95f, 0.78f, 0.18f)
      activeCarSnapshot = activeCar
    }
    wsClient.updateUsername(finalName)
    if (shouldBroadcast) {
      netExecutor.execute {
        wsClient.sendPlayerState(
          pos = pSnapshot.position,
          yawDeg = pSnapshot.yawDeg,
          posture = pSnapshot.posture,
          isInVehicle = pSnapshot.vehicleId != null,
          vehicleColor = carColor,
          shirtColor = shirtSnapshot,
          vehicleId = activeCarSnapshot?.let { syncVehicleId(it) },
          vehicleSeat = pSnapshot.vehicleSeat,
          vehicleKind = activeCarSnapshot?.kind,
          vehicleSpeed = activeCarSnapshot?.speed ?: 0f,
        )
      }
    }
    pushHudNow()
    return finalName
  }

  fun createOnlineRoom() {
    val uname: String
    val shirt: FloatArray
    synchronized(stateLock) {
      roomCode = null
      currentRoom = ""
      uname = playerUsername
      shirt = localShirtColor
    }
    netExecutor.execute {
      wsClient.connectOnline(create = true, code = "", localPlayerId, uname, shirt)
      pushHudNow()
    }
  }

  fun joinOnlineRoom(code: String) {
    val cleanCode = code.filter { it.isDigit() }.take(6)
    if (cleanCode.length != 6) {
      synchronized(stateLock) {
        multiplayerStatus = MultiplayerStatus.ERROR
        multiplayerStatusDetail = "Digite o codigo de 6 digitos da sala."
      }
      pushHudNow()
      return
    }
    val uname: String
    val shirt: FloatArray
    synchronized(stateLock) {
      roomCode = null
      currentRoom = cleanCode
      uname = playerUsername
      shirt = localShirtColor
    }
    netExecutor.execute {
      wsClient.connectOnline(create = false, code = cleanCode, localPlayerId, uname, shirt)
      pushHudNow()
    }
  }

  fun disconnectMultiplayer() {
    voiceManager.shutdown()
    netExecutor.execute {
      wsClient.disconnect()
      synchronized(stateLock) {
        roomCode = null
        currentRoom = ""
        remotePlayers.clear()
        releaseAllRemoteDriversLocked()
        multiplayerStatus = MultiplayerStatus.DISCONNECTED
        multiplayerStatusDetail = null
        multiplayerPingMs = 0
        onlineCount = 1
      }
      pushHudNow()
    }
  }

  /** Contexto p/ WebRTC (ligado pela MainActivity). */
  fun attachVoiceContext(context: android.content.Context) {
    voiceManager.attachContext(context)
  }

  fun isVoiceMicOn(): Boolean = voiceManager.isMicOn()

  /** Liga/desliga o microfone (ligar exige permissao ja concedida). */
  fun setVoiceMic(on: Boolean) {
    if (on && multiplayerStatus != MultiplayerStatus.CONNECTED) {
      synchronized(stateLock) {
        showToast("Entre numa sala online para usar o chat de voz.")
      }
      pushHudNow()
      return
    }
    voiceManager.setMicOn(on)
    synchronized(stateLock) {
      showToast(
        if (on) "Microfone ligado! So quem esta perto ouve voce."
        else "Microfone desligado."
      )
    }
    pushHudNow()
  }

  fun onVoicePermissionDenied() {
    synchronized(stateLock) {
      showToast("Sem permissao do microfone: voce ouve quem esta perto, mas nao fala.")
    }
    pushHudNow()
  }

  /** App em background: fecha voz e libera o microfone. */
  fun shutdownVoice() {
    voiceManager.shutdown()
  }

  fun sendChatMessage(rawText: String) {
    val text = rawText.trim().take(120)
    if (text.isBlank()) return
    val isConnected = wsClient.isConnected()
    if (isConnected) {
      netExecutor.execute {
        wsClient.sendChat(text)
      }
    } else {
      synchronized(stateLock) {
        appendChatLocked(
          ChatMessage(
            id = "local_${System.nanoTime()}",
            senderName = playerUsername,
            text = text,
            isSystem = false,
          )
        )
      }
      pushHudNow()
    }
  }

  /**
   * Primeira abertura (sem nada salvo): teto do Automático pela RAM total.
   * O preset efetivo inicial é conservador (A14 4GB abre em LEVE, como
   * antes) e o governador só sobe se o aparelho sustentar FPS.
   */
  fun initDefaultPresetIfNeeded(totalRamMb: Long) {
    if (hasInitializedPreset) return
    hasInitializedPreset = true
    synchronized(stateLock) {
      graphicsPreset = GraphicsPreset.autoCeilingForRam(totalRamMb)
      graphicsAuto = true
    }
    pushHudNow()
  }

  /** Restaura o que o jogador escolheu (SharedPreferences), sem tocar no save. */
  fun restoreGraphicsSettings(
    preset: GraphicsPreset,
    auto: Boolean,
    motionBlur: Boolean,
    motionBlurIntensityValue: Float,
  ) {
    synchronized(stateLock) {
      graphicsPreset = preset
      graphicsAuto = auto
      motionBlurEnabled = motionBlur
      motionBlurIntensity = motionBlurIntensityValue.coerceIn(0f, 1f)
      hasInitializedPreset = true
    }
    pushHudNow()
  }

  private fun notifyGraphicsSettingsChanged() {
    val snapshot = synchronized(stateLock) {
      listOf<Any>(graphicsPreset, graphicsAuto, motionBlurEnabled, motionBlurIntensity)
    }
    onGraphicsSettingsChanged?.invoke(
      snapshot[0] as GraphicsPreset,
      snapshot[1] as Boolean,
      snapshot[2] as Boolean,
      snapshot[3] as Float,
    )
  }

  fun setPaused(paused: Boolean) {
    isPaused = paused
  }

  fun setJoystick(x: Float, y: Float) {
    joyX = clamp(x, -1f, 1f)
    joyY = clamp(y, -1f, 1f)
  }

  fun setSprint(active: Boolean) {
    sprintHeld = active
  }

  fun toggleCrouch() {
    synchronized(stateLock) {
      if (player.vehicleId != null) return
      if (player.benchId != null) {
        standUpFromBenchLocked()
        return
      }
      val next = !player.isCrouching
      player = player.copy(isCrouching = next, isProne = if (next) false else player.isProne, isSprinting = false)
    }
  }

  fun toggleProne() {
    synchronized(stateLock) {
      if (player.vehicleId != null) return
      if (player.benchId != null) {
        standUpFromBenchLocked()
        return
      }
      val next = !player.isProne
      player = player.copy(isProne = next, isCrouching = if (next) false else player.isCrouching, isSprinting = false)
    }
  }

  fun queueJump() {
    jumpQueued = true
  }

  fun setVehicleControls(gas: Boolean, brake: Boolean, handbrake: Boolean, steer: Float) {
    gasHeld = gas
    brakeHeld = brake
    handbrakeHeld = handbrake
    steerInput = clamp(steer, -1f, 1f)
  }

  fun triggerHorn() {
    hornQueued = true
  }

  /**
   * Jogador atira com a arma comprada. Mira assistida: alvo e o NPC
   * (menos atendentes) mais perto dentro do alcance e do cone da camera.
   * 2.7: ninguem comeca briga. Quem leva tiro (ou desvia dele) revida
   * SO contra o atirador, por tempo limitado; atendente foge.
   */
  fun shootWeapon() {
    synchronized(stateLock) {
      if (player.vehicleId != null || player.benchId != null) return
      if (isSwimmingState) {
        showToast("Não dá para atirar nadando!")
        return
      }
      val weapon = player.weapon
      if (weapon == WeaponKind.NONE) {
        showToast("Sem arma! Compre na Loja de Armas Redland (Zona Sul).")
        return
      }
      if (player.shootTimer > 0f) return
      if (player.ammo <= 0) {
        sfx.playDryFire()
        showToast("Sem municao! Compre caixa de municao na Loja de Armas.")
        player = player.copy(shootTimer = 0.3f)
        return
      }
      player = player.copy(ammo = player.ammo - 1, shootTimer = weapon.fireIntervalSec)
      sfx.playGunshot(weapon)

      // Direcao da camera (para onde o jogador esta olhando)
      val camRad = cameraYawDeg * (PI.toFloat() / 180f)
      val aimX = -sin(camRad)
      val aimZ = -cos(camRad)

      var bestIdx = -1
      var bestScore = Float.MAX_VALUE
      for (i in npcs.indices) {
        val npc = npcs[i]
        if (npc.role == NpcRole.CLERK || npc.mood == NpcMood.RAGDOLL) continue
        if (npc.vehicleId != null) continue // acompanhante dentro do carro
        val dx = npc.position.x - player.position.x
        val dz = npc.position.z - player.position.z
        val dist = sqrt(dx * dx + dz * dz)
        if (dist > weapon.rangeM || dist < 0.5f) continue
        val dot = (dx * aimX + dz * aimZ) / dist
        if (dot < 0.55f) continue // cone de mira ~56 graus
        val score = dist - dot * 8f
        if (score < bestScore) {
          bestScore = score
          bestIdx = i
        }
      }

      val from = Vec3(
        player.position.x + aimX * 0.55f,
        player.position.y + 1.38f,
        player.position.z + aimZ * 0.55f,
      )
      if (bestIdx < 0) {
        tracers.add(
          TracerEffect(
            from = from,
            to = Vec3(
              player.position.x + aimX * weapon.rangeM,
              player.position.y + 1.25f,
              player.position.z + aimZ * weapon.rangeM,
            ),
            timer = 0.10f,
          )
        )
        scareNpcsAround(player.position, 18f)
        return
      }

      val target = npcs[bestIdx]
      val dist = target.position.xzDistanceTo(player.position)
      // Sexta Feira esperta: chance de desviar cresce com a distancia
      val dodgeChance = if (target.role == NpcRole.HOSTILE) {
        (0.22f + dist / weapon.rangeM * 0.38f).coerceAtMost(0.62f)
      } else {
        0.05f
      }
      val dodged = kotlin.random.Random.nextFloat() < dodgeChance && target.dodgeCooldown <= 0f
      val hitPos = if (dodged) {
        Vec3(target.position.x + target.dodgeDirX * 1.6f, target.position.y + 1.1f, target.position.z + target.dodgeDirZ * 1.6f)
      } else {
        Vec3(target.position.x, target.position.y + 1.15f, target.position.z)
      }
      tracers.add(TracerEffect(from = from, to = hitPos, timer = 0.12f))
      scareNpcsAround(player.position, 18f)

      if (dodged) {
        // Ela pula para o lado e ja revida: agora voce e o alvo dela
        val side = if (kotlin.random.Random.nextBoolean()) 1f else -1f
        val perpX = -aimZ * side
        val perpZ = aimX * side
        npcs[bestIdx] = target.copy(
          dodgeTimer = 0.42f,
          dodgeCooldown = 1.1f,
          dodgeDirX = perpX,
          dodgeDirZ = perpZ,
          aggroTimer = if (target.role == NpcRole.HOSTILE) 18f else 10f,
          aggroTargetId = "player",
          sinceHitTimer = 0f,
          strafeDir = side,
        )
        showToast("${target.name} desviou do tiro e vai revidar!")
        return
      }

      val falloff = (1f - (dist / weapon.rangeM) * 0.35f).coerceAtLeast(0.55f)
      val damage = weapon.damage * weapon.pellets * falloff
      val newHealth = target.health - damage
      val dirX = (target.position.x - player.position.x) / dist.coerceAtLeast(0.1f)
      val dirZ = (target.position.z - player.position.z) / dist.coerceAtLeast(0.1f)
      npcs[bestIdx] = if (newHealth <= 0f) {
        showToast("Voce derrubou ${target.name}!")
        target.copy(
          health = 0f,
          mood = NpcMood.RAGDOLL,
          ragdollTimer = 5f,
          velocity = Vec3(dirX * 4.5f, 3.5f, dirZ * 4.5f),
          ragdollSpinX = 30f,
          ragdollSpinZ = 40f,
          aggroTimer = 0f,
          aggroTargetId = null,
          sinceHitTimer = 0f,
        )
      } else {
        showToast("Acertou ${target.name}! Ela vai revidar...")
        target.copy(
          health = newHealth,
          mood = NpcMood.CALM,
          scareTimer = 0f,
          velocity = Vec3(dirX * 3.5f, 1.2f, dirZ * 3.5f),
          aggroTimer = if (target.role == NpcRole.HOSTILE) 18f else 10f,
          aggroTargetId = "player",
          sinceHitTimer = 0f,
          dodgeTimer = if (target.role == NpcRole.HOSTILE) 0.35f else target.dodgeTimer,
          dodgeDirX = -dirZ,
          dodgeDirZ = dirX,
        )
      }
    }
    pushHudNow()
  }

  fun orbitCamera(deltaX: Float, deltaY: Float) {
    synchronized(stateLock) {
      cameraYawDeg = wrapAngleDeg(cameraYawDeg - deltaX * 0.24f)
      // 2.7: arrastar p/ cima abaixa a camera e olha p/ o ceu (-38);
      // arrastar p/ baixo sobe a camera (65, vista de cima).
      cameraPitchDeg = clamp(cameraPitchDeg + deltaY * 0.18f, -38f, 65f)
    }
  }

  /** Seleção manual desliga o Automático (o jogador manda no preset). */
  fun setGraphicsPreset(preset: GraphicsPreset) {
    synchronized(stateLock) {
      graphicsPreset = preset
      graphicsAuto = false
      hasInitializedPreset = true
      showToast("Perfil gráfico: ${preset.title} (manual)")
    }
    notifyGraphicsSettingsChanged()
    pushHudNow()
  }

  fun setGraphicsAuto(auto: Boolean) {
    synchronized(stateLock) {
      graphicsAuto = auto
      hasInitializedPreset = true
      showToast(
        if (auto) "Qualidade automática ligada (teto: ${graphicsPreset.title})"
        else "Qualidade automática desligada (${graphicsPreset.title})",
      )
    }
    notifyGraphicsSettingsChanged()
    pushHudNow()
  }

  fun setMotionBlur(enabled: Boolean, intensity: Float) {
    synchronized(stateLock) {
      motionBlurEnabled = enabled
      motionBlurIntensity = intensity.coerceIn(0f, 1f)
    }
    notifyGraphicsSettingsChanged()
    pushHudNow()
  }

  fun updateMeasuredFps(fps: Int) {
    measuredFps = fps
  }

  /** Chamado pelo renderer ~2x/s; não empurra HUD, só o flow do diagnóstico. */
  fun updateGraphicsDiagnostics(diagnostics: GraphicsDiagnostics) {
    _graphicsDiagnostics.value = diagnostics
    measuredFps = diagnostics.fps
  }

  /** Background: para ambiente/motor; o próximo step religa o ambiente. */
  fun stopAmbientAudio() {
    sfx.stopAmbience()
    sfx.stopEngine()
    synchronized(stateLock) { ambienceAccum = 10f }
  }

  fun closeShop() {
    _activeShop.value = null
  }

  fun triggerContextualAction() {
    synchronized(stateLock) {
      val action = computeContextualAction()
      when (action) {
        is ContextualAction.ExitVehicle -> exitVehicleLocked()
        is ContextualAction.EnterVehicle -> enterVehicleLocked(action.vehicleId, action.seat)
        is ContextualAction.StandUpFromBench -> standUpFromBenchLocked()
        is ContextualAction.SitOnBench -> sitOnBenchLocked(action.benchId)
        is ContextualAction.TalkShopClerk -> {
          val shop = world.shops.firstOrNull { it.id == action.shopId }
          if (shop != null) {
            _activeShop.value = shop
          }
        }
        is ContextualAction.UseInteractPoint -> useInteractPointLocked(action.pointId)
        ContextualAction.None -> Unit
      }
    }
    pushHudNow()
  }


  // ================= ELEVADOR (2.2) =================

  private fun playerInsideCabin(margin: Float = 0f): Boolean {
    val c = elevator.cabinCenter
    return player.vehicleId == null &&
      player.position.x >= c.x - ElevatorLayout.CABIN_HALF_X - margin &&
      player.position.x <= c.x + ElevatorLayout.CABIN_HALF_X + margin &&
      player.position.z >= 46f - ElevatorLayout.CABIN_HALF_Z - margin &&
      player.position.z <= 46f + ElevatorLayout.CABIN_HALF_Z + margin
  }

  private fun playerInDoorway(): Boolean {
    val entranceX = elevator.cabinCenter.x - ElevatorLayout.CABIN_HALF_X
    return player.vehicleId == null &&
      abs(player.position.x - entranceX) < 0.85f &&
      player.position.z in 44.4f..47.6f
  }

  private fun callElevatorLocked(floor: Int) {
    if (playerInsideCabin()) {
      showToast("Você já está na cabine. Use o painel para escolher o andar.")
      return
    }
    when (elevator.phase) {
      ElevatorPhase.MOVING -> showToast("Elevador a caminho do ${ElevatorLayout.floorLabel(elevator.targetFloor)}...")
      ElevatorPhase.OPENING, ElevatorPhase.OPEN -> {
        if (elevator.floor == floor) {
          elevatorOpenWait = 0f
          showToast("Elevador aberto — entre na cabine!")
        } else {
          elevatorPendingFloor = floor
          elevator = elevator.copy(phase = ElevatorPhase.CLOSING, targetFloor = floor)
          sfx.playElevatorDoor()
          showToast("Elevador vindo para o ${ElevatorLayout.floorLabel(floor)}...")
        }
      }
      ElevatorPhase.CLOSING -> {
        elevatorPendingFloor = floor
        elevator = elevator.copy(targetFloor = floor)
        showToast("Elevador vindo para o ${ElevatorLayout.floorLabel(floor)}...")
      }
      ElevatorPhase.IDLE_CLOSED -> {
        if (elevator.floor == floor) {
          elevator = elevator.copy(phase = ElevatorPhase.OPENING)
          sfx.playElevatorDing()
          sfx.playElevatorDoor()
        } else {
          elevatorPendingFloor = floor
          startElevatorMoveLocked(floor)
          showToast("Elevador vindo para o ${ElevatorLayout.floorLabel(floor)}...")
        }
      }
    }
  }

  fun chooseElevatorFloor(floor: Int) {
    synchronized(stateLock) {
      elevatorPanelOpen = false
      if (!playerInsideCabin()) {
        showToast("Entre na cabine para escolher o andar.")
      } else if (elevator.phase == ElevatorPhase.MOVING || elevator.phase == ElevatorPhase.CLOSING) {
        showToast("Aguarde o elevador parar.")
      } else if (floor == elevator.floor) {
        showToast("Você já está no ${ElevatorLayout.floorLabel(floor)}.")
      } else {
        elevatorPendingFloor = floor
        elevator = elevator.copy(phase = ElevatorPhase.CLOSING, targetFloor = floor)
        sfx.playElevatorDoor()
        val dir = if (floor > elevator.floor) "Subindo" else "Descendo"
        showToast("$dir para o ${ElevatorLayout.floorLabel(floor)}...")
      }
    }
    pushHudNow()
  }

  fun closeElevatorPanel() {
    synchronized(stateLock) { elevatorPanelOpen = false }
    pushHudNow()
  }

  private fun startElevatorMoveLocked(targetFloor: Int) {
    elevatorFromFloor = elevator.floor
    elevatorFromCenter = elevator.cabinCenter
    elevatorMoveTimer = 0f
    elevatorMoveDuration = 2.4f + 1.15f * abs(targetFloor - elevator.floor)
    elevatorRiding = playerInsideCabin()
    if (elevatorRiding) {
      elevatorPlayerOffset = player.position - elevator.cabinCenter
    }
    elevator = elevator.copy(
      phase = ElevatorPhase.MOVING,
      targetFloor = targetFloor,
      doorOpen = 0f,
    )
  }

  private fun updateElevator(dt: Float) {
    when (elevator.phase) {
      ElevatorPhase.IDLE_CLOSED -> Unit
      ElevatorPhase.OPENING -> {
        val open = (elevator.doorOpen + dt / 1.15f).coerceAtMost(1f)
        elevator = elevator.copy(
          doorOpen = open,
          phase = if (open >= 1f) ElevatorPhase.OPEN else ElevatorPhase.OPENING,
        )
        if (open >= 1f) elevatorOpenWait = 0f
      }
      ElevatorPhase.OPEN -> {
        elevatorOpenWait += dt
        val waitingPickup = elevatorPendingFloor != elevator.floor && !playerInsideCabin()
        if (waitingPickup && elevatorOpenWait > 1.0f) {
          elevator = elevator.copy(phase = ElevatorPhase.CLOSING, targetFloor = elevatorPendingFloor)
          sfx.playElevatorDoor()
        } else if (!playerInsideCabin() && !playerInDoorway() && elevatorOpenWait > 8f) {
          elevator = elevator.copy(phase = ElevatorPhase.CLOSING, targetFloor = elevator.floor)
          sfx.playElevatorDoor()
        }
      }
      ElevatorPhase.CLOSING -> {
        if (playerInDoorway()) {
          // Sensor de porta: reabre se alguem estiver na entrada
          elevator = elevator.copy(phase = ElevatorPhase.OPENING)
          sfx.playElevatorDoor()
        } else {
          val open = (elevator.doorOpen - dt / 1.15f).coerceAtLeast(0f)
          elevator = elevator.copy(doorOpen = open)
          if (open <= 0f) {
            if (elevatorPendingFloor != elevator.floor) {
              startElevatorMoveLocked(elevatorPendingFloor)
            } else {
              elevator = elevator.copy(phase = ElevatorPhase.IDLE_CLOSED)
            }
          }
        }
      }
      ElevatorPhase.MOVING -> {
        // 2.3: viagem SO vertical dentro do poco fechado. A cabine fica
        // no XZ do hall de origem subindo/descendo (invisivel de fora,
        // portas dos halls fechadas) e reaparece no destino ainda fechada.
        elevatorMoveTimer += dt
        val t = clamp(elevatorMoveTimer / elevatorMoveDuration, 0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        val dest = ElevatorLayout.dockCenter(elevator.targetFloor)
        val dirSign = if (elevator.targetFloor > elevatorFromFloor) 1f else -1f
        val travelY = dirSign * smooth * (1.7f + 0.55f * abs(elevator.targetFloor - elevatorFromFloor))
        val shakeY = sin(elapsedTime * 31f) * 0.012f * sin(t * PI.toFloat())
        val center = Vec3(elevatorFromCenter.x, travelY + shakeY, elevatorFromCenter.z)
        elevator = elevator.copy(
          cabinCenter = center,
          rideOffsetY = travelY,
          displayFloor = lerp(elevatorFromFloor.toFloat(), elevator.targetFloor.toFloat(), smooth),
        )
        if (elevatorRiding) {
          player = player.copy(
            position = Vec3(
              center.x + elevatorPlayerOffset.x,
              center.y,
              center.z + elevatorPlayerOffset.z,
            ),
            velocity = Vec3.ZERO,
            posture = PlayerPosture.IDLE,
            isGrounded = true,
          )
        }
        if (t >= 1f) {
          val arrived = elevator.targetFloor
          if (elevatorRiding) {
            // Reposiciona em silencio (portas ainda fechadas) no destino
            player = player.copy(
              position = Vec3(
                dest.x + elevatorPlayerOffset.x,
                0f,
                dest.z + elevatorPlayerOffset.z,
              ),
              velocity = Vec3.ZERO,
              isGrounded = true,
            )
          }
          elevator = elevator.copy(
            floor = arrived,
            phase = ElevatorPhase.OPENING,
            cabinCenter = dest,
            displayFloor = arrived.toFloat(),
            rideOffsetY = 0f,
          )
          elevatorPendingFloor = arrived
          elevatorRiding = false
          sfx.playElevatorDing()
          sfx.playElevatorDoor()
          showToast("Elevador: ${ElevatorLayout.floorLabel(arrived)}")
        }
      }
    }
  }

  /** Colisores dinamicos da cabine/portas do elevador. */
  private fun elevatorColliders(): List<AABB> {
    val out = ArrayList<AABB>()
    val c = elevator.cabinCenter
    // Paredes da cabine (fundo leste + laterais norte/sul), seguindo o Y da viagem
    out += AABB(c.x + 1.32f, c.y, 44.35f, c.x + 1.78f, c.y + 3.1f, 47.65f)
    out += AABB(c.x - 1.65f, c.y, 44.12f, c.x + 1.65f, c.y + 3.1f, 44.52f)
    out += AABB(c.x - 1.65f, c.y, 47.48f, c.x + 1.65f, c.y + 3.1f, 47.88f)
    // Portas deslizantes da cabine (fecham a entrada oeste)
    val entranceX = c.x - ElevatorLayout.CABIN_HALF_X
    val openHalf = ElevatorLayout.DOOR_HALF_Z * elevator.doorOpen
    if (elevator.doorOpen < 0.98f) {
      out += AABB(entranceX - 0.20f, c.y, 44.45f, entranceX + 0.20f, c.y + 3.0f, 46f - openHalf)
      out += AABB(entranceX - 0.20f, c.y, 46f + openHalf, entranceX + 0.20f, c.y + 3.0f, 47.55f)
    }
    // Poco vazio nos halls onde a cabine nao esta: bloqueia a abertura
    for (floor in ElevatorLayout.floors) {
      val dock = ElevatorLayout.dockCenter(floor)
      val cabinHere = elevator.phase != ElevatorPhase.MOVING && elevator.floor == floor
      if (!cabinHere) {
        val ex = dock.x - ElevatorLayout.CABIN_HALF_X
        out += AABB(ex - 0.28f, 0f, 44.45f, ex + 0.28f, 3.1f, 47.55f)
      }
    }
    return out
  }

  private fun useInteractPointLocked(pointId: String) {
    if (pointId == "elevador_painel") {
      if (playerInsideCabin() && elevator.phase != ElevatorPhase.MOVING) {
        elevatorPanelOpen = true
      } else {
        showToast("Entre na cabine do elevador primeiro.")
      }
      return
    }
    val point = world.interactPoints.firstOrNull { it.id == pointId } ?: return
    when (point.kind) {
      InteractKind.ELEVATOR_CALL -> {
        val floor = when (point.id) {
          "elevador_chamar_3" -> 3
          "elevador_chamar_5" -> 5
          else -> 0
        }
        callElevatorLocked(floor)
      }
      InteractKind.SLEEP_BED -> {
        val houseId = point.targetId
        if (houseId.isBlank()) {
          // Cama do apartamento do Residencial Redland (como antes)
          sleepLocked("apartamento")
        } else if (player.ownedHouseId == houseId) {
          val house = world.houses.firstOrNull { it.id == houseId }
          sleepLocked(house?.name ?: "sua casa")
        } else {
          val house = world.houses.firstOrNull { it.id == houseId }
          showToast(
            "Esta cama é de ${house?.name ?: "outra casa"}. Compre a casa na placa " +
              "para dormir e salvar aqui."
          )
        }
      }
      InteractKind.DOOR -> {
        val nowOpen = if (openDoorIds.contains(point.id)) {
          openDoorIds.remove(point.id)
          false
        } else {
          openDoorIds.add(point.id)
          true
        }
        sfx.playElevatorDoor()
        showToast(if (nowOpen) "Porta aberta. Pode entrar!" else "Porta fechada.")
      }
      InteractKind.HOUSE_SIGN -> {
        val house = world.houses.firstOrNull { it.id == point.targetId }
          ?: world.houses.minByOrNull { it.door.xzDistanceTo(point.position) }
        if (house == null) {
          showToast("Placa de venda: nenhuma casa anunciada aqui ainda.")
        } else {
          _activeShop.value = houseShopDefinition(house)
        }
      }
      InteractKind.GARAGE -> {
        val nearOwned = vehicles
          .filter { it.ownedByPlayer && !it.isOccupiedByPlayer }
          .minByOrNull { it.position.xzDistanceTo(point.position) }
        when {
          nearOwned != null && nearOwned.position.xzDistanceTo(point.position) <= 8f -> {
            val idx = vehicles.indexOfFirst { it.id == nearOwned.id }
            vehicles[idx] = nearOwned.copy(
              homePosition = point.position,
              homeYawDeg = nearOwned.yawDeg,
              speed = 0f,
            )
            showToast("${nearOwned.displayName} guardado na garagem.")
            notifyPersist()
          }
          ownedCarCatalogIds.isNotEmpty() -> {
            val catalogId = ownedCarCatalogIds.first()
            val catalog = CarCatalog.byId(catalogId)
            val existing = vehicles.firstOrNull { it.ownedByPlayer && it.catalogId == catalogId }
            if (existing != null && catalog != null) {
              val spot = findClearSpawnLocked(point.position)
              val idx = vehicles.indexOfFirst { it.id == existing.id }
              vehicles[idx] = existing.copy(
                position = spot,
                homePosition = spot,
                speed = 0f,
                sinkDepth = 0f,
                engineDead = false,
                sunkTimer = 0f,
              )
              showToast("${catalog.name} trazido para a garagem.")
            } else if (catalog != null) {
              spawnOwnedCarLocked(catalog, point.position)
              showToast("${catalog.name} entregue na garagem.")
            }
          }
          else -> showToast("Garagem vazia. Compre um carro na concessionária RedMotors.")
        }
      }
      InteractKind.EAT_TABLE -> {
        val idx = inventory.indexOfFirst { it.item.weapon == WeaponKind.NONE && it.item.ammoPack == 0 }
        if (idx < 0) {
          showToast("Peça um prato com a Dona Cida e coma aqui na mesa.")
        } else {
          val entry = inventory[idx]
          applyConsumptionLocked(entry.item)
          if (entry.quantity <= 1) inventory.removeAt(idx)
          else inventory[idx] = entry.copy(quantity = entry.quantity - 1)
          showToast("Comendo ${entry.item.name} na mesa. (+${entry.item.hungerRestore.toInt()}% Fome)")
        }
      }
      InteractKind.JOB_DESK -> {
        if (jobStage != 0) {
          showToast("Beatriz: termine a entrega atual — $jobLabel (R$ $jobReward).")
        } else {
          val tasks = listOf(
            Triple(Vec3(14f, 0f, -33f), 220, "entregar documentos no Mercado Central"),
            Triple(Vec3(408f, 0f, 6f), 500, "entregar encomenda em Vila Aurora (BR-430 leste)"),
            Triple(Vec3(6f, 0f, -408f), 500, "entregar encomenda em Porto Alto (BR-430 norte)"),
            Triple(Vec3(430f, 0f, -6f), 600, "entregar contrato na Prefeitura de Vila Aurora"),
          )
          val task = tasks[(elapsedTime.toInt() / 7) % tasks.size]
          jobStage = 1
          jobTarget = task.first
          jobReward = task.second
          jobLabel = task.third
          val total = jobPayoutLocked(task.second)
          val bonusNote = if (player.skillLevel > 0) {
            " (base R$ ${task.second} + bônus de curso nível ${player.skillLevel})"
          } else {
            ""
          }
          showToast("Beatriz: novo trabalho! Vá ${task.third}. Pagamento R$ $total$bonusNote.")
        }
      }
    }
  }

  /** Salario com bonus de curso: +25% por nivel de habilidade (2.4). */
  private fun jobPayoutLocked(base: Int): Int =
    (base * (1f + 0.25f * player.skillLevel)).toInt()

  private fun updateJobLocked() {
    if (jobStage == 0) return
    if (player.position.xzDistanceTo(jobTarget) <= 5f) {
      val payout = jobPayoutLocked(jobReward)
      player = player.copy(cash = player.cash + payout)
      sfx.playCashPurchase()
      showToast("Entrega concluída! Salário RedCorp: +R$ $payout. Volte à empresa para outro trabalho.")
      jobStage = 0
      jobReward = 0
      jobLabel = ""
      notifyPersist()
    }
  }

  fun buyShopItem(item: ShopItem, consumeImmediately: Boolean) {
    synchronized(stateLock) {
      // 2.4: servicos/posse (banco, roupa, carro, casa, posto...) tem
      // fluxo proprio; comida/arma/municao seguem o caminho classico.
      if (item.action != ShopAction.NONE) {
        buyActionItemLocked(item)
      } else if (!chargeLocked(item.price)) {
        Unit // toast de saldo insuficiente ja mostrado
      } else if (item.weapon != WeaponKind.NONE) {
        player = player.copy(weapon = item.weapon, ammo = player.ammo + item.ammoPack)
        showToast("${item.name} equipada! (${player.ammo} balas) Toque em ATIRAR.")
        notifyPersist()
      } else if (item.ammoPack > 0) {
        player = player.copy(ammo = player.ammo + item.ammoPack)
        showToast("+${item.ammoPack} balas (total ${player.ammo})")
        notifyPersist()
      } else if (consumeImmediately) {
        applyConsumptionLocked(item)
        showToast("Consumiu ${item.name}! (+${item.hungerRestore.toInt()}% Fome)")
      } else {
        val idx = inventory.indexOfFirst { it.item.id == item.id }
        if (idx >= 0) {
          val existing = inventory[idx]
          inventory[idx] = existing.copy(quantity = existing.quantity + 1)
        } else {
          inventory.add(InventoryItem(item, 1))
        }
        showToast("${item.name} guardado na mochila (-R$ ${item.price})")
      }
    }
    pushHudNow()
  }

  // ================= ECONOMIA / POSSE (2.4) =================

  private fun notifyPersist() {
    try {
      onPersist?.invoke()
    } catch (_: Throwable) {
      // persistencia nunca pode derrubar a simulacao
    }
  }

  private fun insufficientCashToast(price: Int) {
    val bankHint = if (player.bankBalance > 0) {
      " Você tem R$ ${player.bankBalance} no banco — saque no Banco Redland."
    } else {
      " Trabalhe na RedCorp ou deposite no banco para juntar."
    }
    showToast("Saldo insuficiente! Precisa de R$ $price, você tem R$ ${player.cash}.$bankHint")
  }

  /** Cobra do dinheiro vivo; false (com toast) se nao tiver saldo. */
  private fun chargeLocked(price: Int): Boolean {
    if (price <= 0) return true
    if (player.cash < price) {
      insufficientCashToast(price)
      return false
    }
    player = player.copy(cash = player.cash - price)
    sfx.playCashPurchase()
    return true
  }

  private fun priceOf(item: ShopItem, fallback: Int): Int =
    if (item.price > 0) item.price else fallback

  private fun isSportsKind(kind: VehicleKind): Boolean = when (kind) {
    VehicleKind.SPORT_COUPE, VehicleKind.HATCHBACK, VehicleKind.LUXURY_SUV,
    VehicleKind.RACE, VehicleKind.RACE_FUTURE -> true
    else -> false
  }

  /** Veiculo atual ou o mais perto do jogador (posto/oficina). */
  private fun serviceVehicleLocked(maxDist: Float = 35f): VehicleState? {
    player.vehicleId?.let { vid -> vehicles.firstOrNull { it.id == vid }?.let { return it } }
    // Prefere carro proprio; senao o estacionado mais perto (nao trafego)
    val candidates = vehicles.filter { !it.isTraffic }
    val owned = candidates.filter { it.ownedByPlayer }
    return (owned.ifEmpty { candidates })
      .minByOrNull { it.position.xzDistanceTo(player.position) }
      ?.takeIf { it.position.xzDistanceTo(player.position) <= maxDist }
  }

  /** Ponto livre perto da origem p/ entregar carro (sem parede/agua/carro). */
  private fun findClearSpawnLocked(origin: Vec3): Vec3 {
    val offsets = listOf(
      7f to 0f, -7f to 0f, 0f to 7f, 0f to -7f,
      10f to 6f, -10f to 6f, 10f to -6f, -10f to -6f,
      14f to 0f, 0f to 14f, 16f to 10f, -16f to -10f,
    )
    for ((dx, dz) in offsets) {
      val x = clamp(origin.x + dx, -WORLD_BOUND, WORLD_BOUND)
      val z = clamp(origin.z + dz, -WORLD_BOUND, WORLD_BOUND)
      if (world.waterZones.any { it.contains(x, z) }) continue
      if (world.shops.any {
          x > it.interiorBounds.minX && x < it.interiorBounds.maxX &&
            z > it.interiorBounds.minZ && z < it.interiorBounds.maxZ
        }
      ) continue
      if (vehicles.any { it.position.xzDistanceTo(Vec3(x, 0f, z)) < 3.6f }) continue
      val blocked = world.solidColliders.any {
        it.resolveCircleXZ(x, z, 1.55f, 0f, 1.6f) != null
      }
      if (!blocked) return Vec3(x, 0f, z)
    }
    return Vec3(
      clamp(origin.x + 9f, -WORLD_BOUND, WORLD_BOUND), 0f,
      clamp(origin.z + 9f, -WORLD_BOUND, WORLD_BOUND),
    )
  }

  private fun spawnOwnedCarLocked(
    catalog: com.example.game.model.CarCatalogDef,
    origin: Vec3,
  ): VehicleState {
    vehicles.firstOrNull { it.ownedByPlayer && it.catalogId == catalog.id }?.let { return it }
    val spot = findClearSpawnLocked(origin)
    val color = when (catalog.kind) {
      VehicleKind.RACE -> floatArrayOf(0.90f, 0.10f, 0.16f)
      VehicleKind.RACE_FUTURE -> floatArrayOf(0.15f, 0.85f, 0.95f)
      VehicleKind.LUXURY_SUV -> floatArrayOf(0.10f, 0.10f, 0.12f)
      VehicleKind.SPORT_COUPE -> floatArrayOf(0.86f, 0.18f, 0.28f)
      else -> floatArrayOf(0.25f, 0.90f, 0.45f)
    }
    val car = VehicleState(
      id = "owned_${catalog.id}",
      displayName = catalog.name,
      kind = catalog.kind,
      colorRgb = color,
      position = spot,
      yawDeg = 0f,
      homePosition = spot,
      homeYawDeg = 0f,
      fuel = 100f,
      ownedByPlayer = true,
      catalogId = catalog.id,
      nitro = 100f,
      damage = 0f,
    )
    vehicles.add(car)
    ownedCarCatalogIds.add(catalog.id)
    return car
  }

  /** Loja sintetica da placa da casa (comprar/vender). */
  private fun houseShopDefinition(house: HouseDef): ShopDefinition {
    val owned = player.ownedHouseId == house.id
    return ShopDefinition(
      id = "house_${house.id}",
      name = house.name,
      subtitle = "${house.city} • cama p/ dormir e salvar • garagem",
      category = ShopCategory.HOUSES,
      clerkName = "Imobiliária Redland",
      clerkGreeting = if (owned) {
        "Sua casa! Quer vender de volta por 70% do valor?"
      } else {
        "Casa à venda por R$ ${house.price}. Dormir aqui salva o jogo e rende juros do banco."
      },
      doorPosition = house.door,
      clerkPosition = house.door,
      interiorBounds = AABB(
        house.door.x - 3f, 0f, house.door.z - 3f,
        house.door.x + 3f, 4f, house.door.z + 3f,
      ),
      items = listOf(
        ShopItem(
          id = "house_buy_${house.id}",
          name = if (owned) "Vender ${house.name}" else "Comprar ${house.name}",
          description = if (owned) {
            "Vende por 70% (R$ ${(house.price * 0.7f).toInt()})"
          } else {
            "${house.city} • R$ ${house.price} • cama + garagem"
          },
          price = house.price,
          hungerRestore = 0f,
          action = ShopAction.HOUSE,
          targetId = house.id,
        ),
      ),
    )
  }

  /** Dormir: vida cheia, fome cai um pouco, banco rende 1% e salva. */
  private fun sleepLocked(placeName: String) {
    val interest = player.bankBalance / 100
    player = player.copy(
      health = 100f,
      hunger = max(25f, player.hunger - 12f),
      posture = PlayerPosture.IDLE,
      bankBalance = player.bankBalance + interest,
    )
    val interestNote = if (interest > 0) " Banco rendeu +R$ $interest (1%)." else ""
    showToast("Você dormiu em $placeName e salvou o jogo. Vida cheia!$interestNote")
    notifyPersist()
  }

  private fun buyActionItemLocked(item: ShopItem) {
    when (item.action) {
      ShopAction.NONE -> Unit
      ShopAction.HEAL -> {
        if (player.health >= 99.5f) {
          showToast("Você já está com a vida cheia!")
        } else if (chargeLocked(priceOf(item, 120))) {
          val heal = if (item.amount > 0) item.amount.toFloat() else 100f
          player = player.copy(health = clamp(player.health + heal, 0f, 100f))
          showToast("Atendimento médico feito. Vida: ${player.health.toInt()}%.")
          notifyPersist()
        }
      }
      ShopAction.COURSE -> {
        val targetLevel = if (item.amount > 0) item.amount else player.skillLevel + 1
        if (player.skillLevel >= targetLevel) {
          showToast("Você já concluiu este nível (habilidade ${player.skillLevel})!")
        } else if (player.skillLevel < targetLevel - 1) {
          showToast("Faça o curso nível ${targetLevel - 1} antes deste!")
        } else if (chargeLocked(priceOf(item, 300))) {
          player = player.copy(skillLevel = targetLevel)
          val pct = player.skillLevel * 25
          showToast(
            "Curso concluído! Habilidade nível ${player.skillLevel}: " +
              "salário da RedCorp +$pct%."
          )
          notifyPersist()
        }
      }
      ShopAction.HOTEL_SLEEP -> {
        if (chargeLocked(priceOf(item, 150))) {
          sleepLocked("hotel")
        }
      }
      ShopAction.BANK_DEPOSIT -> {
        val wanted = when {
          item.amount > 0 -> item.amount
          item.price > 0 -> item.price
          else -> 100
        }
        val moved = minOf(wanted, player.cash)
        if (moved <= 0) {
          showToast("Você não tem dinheiro vivo para depositar.")
        } else {
          player = player.copy(
            cash = player.cash - moved,
            bankBalance = player.bankBalance + moved,
          )
          sfx.playCashPurchase()
          showToast(
            "Depositou R$ $moved. Banco: R$ ${player.bankBalance} • " +
              "Bolso: R$ ${player.cash}. Rende 1% ao dormir."
          )
          notifyPersist()
        }
      }
      ShopAction.BANK_WITHDRAW -> {
        val wanted = when {
          item.amount > 0 -> item.amount
          item.price > 0 -> item.price
          else -> 100
        }
        val moved = minOf(wanted, player.bankBalance)
        if (moved <= 0) {
          showToast("Sua conta está vazia. Deposite primeiro!")
        } else {
          player = player.copy(
            cash = player.cash + moved,
            bankBalance = player.bankBalance - moved,
          )
          sfx.playCashPurchase()
          showToast(
            "Sacou R$ $moved. Banco: R$ ${player.bankBalance} • Bolso: R$ ${player.cash}."
          )
          notifyPersist()
        }
      }
      ShopAction.FUEL -> {
        val target = serviceVehicleLocked()
        when {
          target == null -> showToast("Aproxime seu carro da bomba para abastecer.")
          target.fuel >= 95f -> showToast("O tanque do ${target.displayName} já está cheio!")
          chargeLocked(priceOf(item, 80)) -> {
            val idx = vehicles.indexOfFirst { it.id == target.id }
            val add = if (item.amount > 0) item.amount.toFloat() else 100f
            val newFuel = clamp(target.fuel + add, 0f, 100f)
            vehicles[idx] = target.copy(fuel = newFuel)
            showToast("${target.displayName} abastecido: tanque em ${newFuel.toInt()}%!")
            notifyPersist()
          }
        }
      }
      ShopAction.REPAIR -> {
        val target = serviceVehicleLocked()
        when {
          target == null -> showToast("Traga o carro para a oficina para consertar.")
          target.damage < 1f && !target.engineDead ->
            showToast("O ${target.displayName} não tem avarias!")
          chargeLocked(priceOf(item, 200)) -> {
            val idx = vehicles.indexOfFirst { it.id == target.id }
            val fix = if (item.amount > 0) item.amount.toFloat() else 100f
            val newDamage = clamp(target.damage - fix, 0f, 100f)
            vehicles[idx] = target.copy(
              damage = newDamage,
              engineDead = target.engineDead && newDamage > 40f,
            )
            showToast(
              if (newDamage <= 0f) "${target.displayName} consertado: como novo!"
              else "${target.displayName} reparado: avaria em ${newDamage.toInt()}%."
            )
            notifyPersist()
          }
        }
      }
      ShopAction.CLOTHES -> {
        val outfit = OutfitCatalog.all.firstOrNull { it.id == item.targetId }
        when {
          outfit == null -> showToast("Roupa indisponível nesta loja.")
          player.outfitId == outfit.id -> showToast("Você já está vestindo ${outfit.name}.")
          chargeLocked(priceOf(item, outfit.price)) -> {
            player = player.copy(outfitId = outfit.id)
            showToast("Nova roupa: ${outfit.name}!")
            notifyPersist()
          }
        }
      }
      ShopAction.WEAPON_SKIN -> {
        val skin = WeaponSkinCatalog.all.firstOrNull { it.id == item.targetId }
        when {
          skin == null -> showToast("Skin de arma indisponível nesta loja.")
          player.weaponSkinId == skin.id -> showToast("A skin ${skin.name} já está equipada.")
          chargeLocked(priceOf(item, skin.price)) -> {
            player = player.copy(weaponSkinId = skin.id)
            showToast("Skin de arma equipada: ${skin.name}!")
            notifyPersist()
          }
        }
      }
      ShopAction.CAR -> {
        val catalog = CarCatalog.byId(item.targetId)
        if (catalog == null) {
          showToast("Modelo indisponível nesta concessionária.")
        } else if (ownedCarCatalogIds.contains(catalog.id)) {
          // Recomprar o mesmo modelo = vender de volta por 60%
          val sellPrice = (priceOf(item, catalog.price) * 0.6f).toInt()
          val ownedVehicle = vehicles.firstOrNull {
            it.ownedByPlayer && it.catalogId == catalog.id
          }
          if (ownedVehicle != null && player.vehicleId == ownedVehicle.id) {
            player = player.copy(
              vehicleId = null, vehicleSeat = -1, posture = PlayerPosture.IDLE,
            )
            sfx.stopEngine()
          }
          if (ownedVehicle != null) {
            for (i in npcs.indices) {
              if (npcs[i].vehicleId == ownedVehicle.id) {
                ejectNpcBesideCarLocked(i, ownedVehicle)
              }
            }
          }
          vehicles.removeAll { it.ownedByPlayer && it.catalogId == catalog.id }
          ownedCarCatalogIds.remove(catalog.id)
          player = player.copy(cash = player.cash + sellPrice)
          sfx.playCashPurchase()
          showToast("Vendeu o ${catalog.name} por R$ $sellPrice (60%).")
          notifyPersist()
        } else if (chargeLocked(priceOf(item, catalog.price))) {
          val origin = _activeShop.value?.doorPosition ?: player.position
          spawnOwnedCarLocked(catalog, origin)
          showToast(
            "${catalog.name} é seu! Entregue no pátio da concessionária, " +
              "tanque cheio e nitro pronto (segure NITRO)."
          )
          notifyPersist()
        }
      }
      ShopAction.HOUSE -> {
        val house = world.houses.firstOrNull { it.id == item.targetId }
        val housePrice = priceOf(item, house?.price ?: 0)
        val houseName = house?.name ?: item.name
        when {
          item.targetId.isBlank() -> showToast("Casa indisponível.")
          player.ownedHouseId == item.targetId -> {
            val sellPrice = (housePrice * 0.7f).toInt()
            player = player.copy(
              ownedHouseId = null,
              cash = player.cash + sellPrice,
            )
            sfx.playCashPurchase()
            showToast("Vendeu $houseName por R$ $sellPrice (70%).")
            if (house != null) _activeShop.value = houseShopDefinition(house)
            notifyPersist()
          }
          else -> {
            // Troca: casa atual entra como parte do pagamento (70%)
            val currentHouse = world.houses.firstOrNull { it.id == player.ownedHouseId }
            val credit = if (currentHouse != null) (currentHouse.price * 0.7f).toInt() else 0
            val netPrice = max(0, housePrice - credit)
            if (chargeLocked(netPrice)) {
              player = player.copy(ownedHouseId = item.targetId)
              val creditNote = if (credit > 0) {
                " Sua casa antiga entrou por R$ $credit."
              } else {
                ""
              }
              showToast(
                "$houseName agora é sua! Durma na cama para salvar e use a garagem.$creditNote"
              )
              if (house != null) _activeShop.value = houseShopDefinition(house)
              notifyPersist()
            }
          }
        }
      }
      ShopAction.FINE -> {
        if (wantedLevel <= 0) {
          showToast("Você não tem multas pendentes. Ficha limpa!")
        } else if (chargeLocked(priceOf(item, wantedLevel * 150))) {
          val covered = if (item.amount > 0) max(1, item.amount / 150) else wantedLevel
          wantedLevel = max(0, wantedLevel - covered)
          showToast(
            if (wantedLevel <= 0) "Multas pagas! Ficha limpa com a polícia."
            else "Parte das multas paga. Restam $wantedLevel pendente(s)."
          )
          notifyPersist()
        }
      }
    }
  }

  // ================= PERSISTENCIA (2.4) =================
  // Chaves do mapa: cash, bank, outfit, weaponSkin, ownedHouse, skill,
  // ownedCars (csv de catalogIds), posX/posY/posZ, yaw, health, hunger,
  // weapon, ammo, wanted.

  fun saveState(): Map<String, String> = synchronized(stateLock) {
    mapOf(
      "cash" to player.cash.toString(),
      "bank" to player.bankBalance.toString(),
      "outfit" to player.outfitId,
      "weaponSkin" to player.weaponSkinId,
      "ownedHouse" to (player.ownedHouseId ?: ""),
      "skill" to player.skillLevel.toString(),
      "ownedCars" to ownedCarCatalogIds.joinToString(","),
      "posX" to player.position.x.toString(),
      "posY" to player.position.y.toString(),
      "posZ" to player.position.z.toString(),
      "yaw" to player.yawDeg.toString(),
      "health" to player.health.toString(),
      "hunger" to player.hunger.toString(),
      "weapon" to player.weapon.name,
      "ammo" to player.ammo.toString(),
      "wanted" to wantedLevel.toString(),
    )
  }

  fun loadState(state: Map<String, String>) {
    synchronized(stateLock) {
      if (state.isEmpty()) return
      val outfitId = state["outfit"]?.takeIf { id ->
        OutfitCatalog.all.any { it.id == id }
      } ?: player.outfitId
      val skinId = state["weaponSkin"]?.takeIf { id ->
        WeaponSkinCatalog.all.any { it.id == id }
      } ?: player.weaponSkinId
      val weapon = state["weapon"]?.let { name ->
        WeaponKind.values().firstOrNull { it.name == name }
      } ?: player.weapon
      val posX = state["posX"]?.toFloatOrNull()
      val posZ = state["posZ"]?.toFloatOrNull()
      val position = if (posX != null && posZ != null) {
        val cx = clamp(posX, -WORLD_BOUND, WORLD_BOUND)
        val cz = clamp(posZ, -WORLD_BOUND, WORLD_BOUND)
        Vec3(cx, getGroundHeight(cx, cz), cz)
      } else {
        player.position
      }
      player = player.copy(
        position = position,
        yawDeg = state["yaw"]?.toFloatOrNull() ?: player.yawDeg,
        cash = state["cash"]?.toIntOrNull()?.coerceAtLeast(0) ?: player.cash,
        bankBalance = state["bank"]?.toIntOrNull()?.coerceAtLeast(0) ?: player.bankBalance,
        outfitId = outfitId,
        weaponSkinId = skinId,
        ownedHouseId = state["ownedHouse"]?.takeIf { it.isNotBlank() },
        skillLevel = state["skill"]?.toIntOrNull()?.coerceIn(0, 10) ?: player.skillLevel,
        health = state["health"]?.toFloatOrNull()?.coerceIn(1f, 100f) ?: player.health,
        hunger = state["hunger"]?.toFloatOrNull()?.coerceIn(0f, 100f) ?: player.hunger,
        weapon = weapon,
        ammo = state["ammo"]?.toIntOrNull()?.coerceAtLeast(0) ?: player.ammo,
        vehicleId = null,
        vehicleSeat = -1,
        benchId = null,
        posture = PlayerPosture.IDLE,
      )
      wantedLevel = state["wanted"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0

      // Carros comprados renascem na garagem da casa (ou no patio da
      // concessionaria, ou perto da praca se nada existir ainda).
      val savedCars = state["ownedCars"].orEmpty()
        .split(",").map { it.trim() }.filter { it.isNotEmpty() }
      val ownedHouse = world.houses.firstOrNull { it.id == player.ownedHouseId }
      val dealership = world.shops.firstOrNull { it.category == ShopCategory.CARS }
      val origin = ownedHouse?.garage ?: dealership?.doorPosition ?: Vec3(24f, 0f, 58f)
      for ((index, catalogId) in savedCars.withIndex()) {
        val catalog = CarCatalog.byId(catalogId) ?: continue
        spawnOwnedCarLocked(
          catalog,
          Vec3(origin.x + index * 6f, 0f, origin.z),
        )
      }
    }
    pushHudNow()
  }

  // Leituras p/ UI (modal de loja: selos de posse/equipado)
  fun currentWeaponSkinId(): String = player.weaponSkinId
  fun currentOwnedHouseId(): String? = player.ownedHouseId
  fun currentSkillLevel(): Int = player.skillLevel
  fun ownedCarCatalogIdSet(): Set<String> = synchronized(stateLock) {
    ownedCarCatalogIds.toSet()
  }

  fun consumeFromInventory(itemId: String) {
    synchronized(stateLock) {
      val idx = inventory.indexOfFirst { it.item.id == itemId }
      if (idx < 0) return
      val entry = inventory[idx]
      if (entry.item.weapon != WeaponKind.NONE) {
        player = player.copy(weapon = entry.item.weapon, ammo = player.ammo + entry.item.ammoPack)
        showToast("${entry.item.name} equipada!")
        return
      }
      applyConsumptionLocked(entry.item)
      if (entry.quantity <= 1) {
        inventory.removeAt(idx)
      } else {
        inventory[idx] = entry.copy(quantity = entry.quantity - 1)
      }
      showToast("Consumiu ${entry.item.name}! (+${entry.item.hungerRestore.toInt()}% Fome)")
    }
    pushHudNow()
  }

  private fun applyConsumptionLocked(item: ShopItem) {
    sfx.playEatDrink()
    val newHunger = clamp(player.hunger + item.hungerRestore, 0f, 100f)
    val newHealth = clamp(player.health + item.healthRestore, 0f, 100f)
    player = player.copy(
      hunger = newHunger,
      health = newHealth,
      eatingTimer = 1.4f,
      isProne = false,
    )
  }

  fun step(dt: Float): RenderFrame {
    synchronized(stateLock) {
      if (!isPaused && _activeShop.value == null && !elevatorPanelOpen) {
        elapsedTime += dt
        if (toastTimer > 0f) {
          toastTimer -= dt
          if (toastTimer <= 0f) toastText = null
        }

        if (player.shootTimer > 0f) {
          player = player.copy(shootTimer = max(0f, player.shootTimer - dt))
        }
        if (waterToastCooldown > 0f) waterToastCooldown -= dt
        if (fuelToastCooldown > 0f) fuelToastCooldown -= dt
        if (damageToastCooldown > 0f) damageToastCooldown -= dt
        updateElevator(dt)
        updatePlayer(dt)
        updateJobLocked()
        updateVehicles(dt)
        // Replicas de carro comprado sem ninguem dentro somem
        if (vehicles.any { it.id.contains('@') && it.remoteDriverId == null }) {
          vehicles.filter { it.id.contains('@') }.forEach { cleanupReplicaLocked(it) }
        }
        updateNpcs(dt)
        updateTracers(dt)
        updateHungerAndHealth(dt)
      }

      updateRemotePlayers(dt)
      syncLocalPlayerToVehicleLocked(advanceAnim = false)
      updateMultiplayerNetwork(dt)
      updateCamera(dt)

      hudPushAccum += dt
      if (hudPushAccum >= 0.12f) {
        hudPushAccum = 0f
        _hudState.value = buildHudSnapshot()
      }

      // Ambiente procedural por região/hora (2.8), conferido 1x/s.
      ambienceAccum += dt
      if (ambienceAccum >= 1f) {
        ambienceAccum = 0f
        val area = detectCurrentArea()
        val region = when {
          area.contains("Nadando") || area.contains("Lago") || area.contains("Rio") ->
            AmbienceRegion.WATER
          area.contains("Parque") || area.contains("Praça") -> AmbienceRegion.PARK
          area.contains("Rodovia") -> AmbienceRegion.HIGHWAY
          area.contains("Apartamento") || area.contains("Residencial") ||
            area.contains("Elevador") -> AmbienceRegion.INTERIOR
          else -> AmbienceRegion.CITY
        }
        sfx.updateAmbience(region, EnvironmentCycle.stateAt(elapsedTime).nightFactor)
      }

      frameVehiclesBuffer.clear()
      frameVehiclesBuffer.addAll(vehicles)
      frameNpcsBuffer.clear()
      frameNpcsBuffer.addAll(npcs)
      frameRemotePlayersBuffer.clear()
      frameRemotePlayersBuffer.addAll(remotePlayers.values)

      return RenderFrame(
        player = player,
        vehicles = frameVehiclesBuffer,
        npcs = frameNpcsBuffer,
        remotePlayers = frameRemotePlayersBuffer,
        tracers = ArrayList(tracers),
        cameraPos = smoothCamPos,
        cameraTarget = smoothCamTarget,
        graphicsPreset = graphicsPreset,
        graphicsAuto = graphicsAuto,
        motionBlurEnabled = motionBlurEnabled,
        motionBlurIntensity = motionBlurIntensity,
        elapsedTime = elapsedTime,
        elevator = elevator,
      )
    }
  }

  private fun updateRemotePlayers(dt: Float) {
    if (remotePlayers.isEmpty()) return
    val posBlend = clamp(dt * 14f, 0.05f, 1f)
    val rotBlend = clamp(dt * 12f, 0.05f, 1f)
    val keys = remotePlayers.keys.toList()
    for (id in keys) {
      val rp = remotePlayers[id] ?: continue
      val nextPos = lerpVec3(rp.position, rp.targetPosition, posBlend)
      val nextYaw = lerpAngleDeg(rp.yawDeg, rp.targetYawDeg, rotBlend)
      val nextChatTimer = max(0f, rp.chatTimer - dt)
      val nextChat = if (nextChatTimer <= 0f) null else rp.lastChatMessage
      remotePlayers[id] = rp.copy(
        position = nextPos,
        yawDeg = nextYaw,
        animTime = rp.animTime + dt,
        chatTimer = nextChatTimer,
        lastChatMessage = nextChat,
      )
      // Carro dirigido por remoto acompanha o motorista interpolado:
      // passageiro local/remoto e NPC sentado vao junto (2.6).
      if (rp.vehicleSeat == 0 && rp.vehicleId != null) {
        val localId = localVehicleIdForSync(rp.vehicleId)
        val idx = if (localId == null) -1 else vehicles.indexOfFirst { it.id == localId }
        if (idx >= 0 && vehicles[idx].remoteDriverId == id) {
          val v = vehicles[idx]
          vehicles[idx] = v.copy(
            position = nextPos,
            yawDeg = nextYaw,
            speed = rp.vehicleSpeed,
            wheelSpinDeg = (v.wheelSpinDeg + rp.vehicleSpeed * 110f * dt) % 360f,
            pitchDeg = lerp(v.pitchDeg, 0f, dt * 6f),
            rollDeg = lerp(v.rollDeg, 0f, dt * 6f),
            sinkDepth = sinkDepthFor(v, nextPos.x, nextPos.z, dt),
          )
        }
      }
    }
  }

  private fun updateMultiplayerNetwork(dt: Float) {
    if (!wsClient.isConnected()) return

    stateSendAccum += dt
    heartbeatAccum += dt
    pingAccum += dt

    val inVehicle = player.vehicleId != null
    val activeCarNow = player.vehicleId?.let { vid -> vehicles.firstOrNull { it.id == vid } }
    val vehicleKey = if (activeCarNow != null) {
      "${syncVehicleId(activeCarNow)}:${player.vehicleSeat}"
    } else {
      ""
    }
    val moved = player.position.xzDistanceTo(lastSentPos) > 0.04f ||
      abs(player.yawDeg - lastSentYaw) > 1.5f ||
      player.posture != lastSentPosture ||
      inVehicle != lastSentInVehicle ||
      vehicleKey != lastSentVehicleKey

    if ((moved && stateSendAccum >= 0.066f) || heartbeatAccum >= 0.9f) {
      stateSendAccum = 0f
      heartbeatAccum = 0f
      lastSentPos = player.position
      lastSentYaw = player.yawDeg
      lastSentPosture = player.posture
      lastSentInVehicle = inVehicle
      lastSentVehicleKey = vehicleKey

      val activeCar = activeCarNow
      val carCol = activeCar?.colorRgb ?: floatArrayOf(0.95f, 0.78f, 0.18f)
      val pSnapshot = player
      val shirtSnapshot = localShirtColor

      netExecutor.execute {
        wsClient.sendPlayerState(
          pos = pSnapshot.position,
          yawDeg = pSnapshot.yawDeg,
          posture = pSnapshot.posture,
          isInVehicle = inVehicle,
          vehicleColor = carCol,
          shirtColor = shirtSnapshot,
          vehicleId = activeCar?.let { syncVehicleId(it) },
          vehicleSeat = pSnapshot.vehicleSeat,
          vehicleKind = activeCar?.kind,
          vehicleSpeed = activeCar?.speed ?: 0f,
        )
      }
    }

    // Voz por proximidade: distancias + indicador de fala (~2x/s).
    voiceSyncAccum += dt
    if (voiceSyncAccum >= 0.5f) {
      voiceSyncAccum = 0f
      // Posicao de quem esta no carro ja e o banco/centro do carro,
      // entao a voz usa a posicao do carro automaticamente (2.6).
      val distances = HashMap<String, Float>()
      for (rp in remotePlayers.values) {
        distances[rp.id] = player.position.xzDistanceTo(rp.position)
      }
      voiceManager.syncPeers(distances)
      val speaking = voiceManager.uiState().speakingPeerIds
      for (id in remotePlayers.keys.toList()) {
        val rp = remotePlayers[id] ?: continue
        val nowSpeaking = id in speaking
        if (rp.isSpeaking != nowSpeaking) {
          remotePlayers[id] = rp.copy(isSpeaking = nowSpeaking)
        }
      }
    }

    if (pingAccum >= 3.0f) {
      pingAccum = 0f
      netExecutor.execute {
        wsClient.sendPing()
      }
    }
  }

  private fun updatePlayer(dt: Float) {
    if (player.vehicleId != null) {
      // Motorista ou passageiro: colado no banco, sem andar/atirar.
      // Camera continua orbitando (olhar livre) e a voz e por proximidade.
      syncLocalPlayerToVehicleLocked(advanceAnim = true, dt = dt)
      jumpQueued = false
      return
    }

    if (player.benchId != null) {
      val joyMag = sqrt(joyX * joyX + joyY * joyY)
      if (jumpQueued || joyMag > 0.45f) {
        jumpQueued = false
        standUpFromBenchLocked()
        if (joyMag <= 0.45f) {
          return
        }
      } else {
        val eatTimer = max(0f, player.eatingTimer - dt)
        player = player.copy(
          velocity = Vec3.ZERO,
          posture = PlayerPosture.SITTING,
          isGrounded = true,
          isSprinting = false,
          eatingTimer = eatTimer,
          animTime = player.animTime + dt,
        )
        return
      }
    }

    var eatTimer = max(0f, player.eatingTimer - dt)
    val camYawRad = cameraYawDeg * (PI.toFloat() / 180f)
    val camFwdX = -sin(camYawRad)
    val camFwdZ = -cos(camYawRad)
    val camRightX = cos(camYawRad)
    val camRightZ = -sin(camYawRad)

    val moveVecX = camRightX * joyX + camFwdX * joyY
    val moveVecZ = camRightZ * joyX + camFwdZ * joyY
    val inputMag = sqrt(moveVecX * moveVecX + moveVecZ * moveVecZ).coerceAtMost(1f)

    val zoneHere = world.waterZones.firstOrNull { it.contains(player.position.x, player.position.z) }
    val swimmingHere = zoneHere != null && player.position.y < zoneHere.surfaceY + 0.35f
    val sprinting = sprintHeld && inputMag > 0.25f && !player.isCrouching && !player.isProne && player.hunger > 3f
    val maxSpeed = when {
      swimmingHere -> if (sprinting) 3.6f else 2.7f
      player.isProne -> 1.7f
      player.isCrouching -> 2.8f
      sprinting -> 7.6f
      else -> 4.4f
    }

    var vx = 0f
    var vz = 0f
    var yaw = player.yawDeg
    if (inputMag > 0.08f) {
      val dirX = moveVecX / inputMag
      val dirZ = moveVecZ / inputMag
      vx = dirX * maxSpeed * inputMag
      vz = dirZ * maxSpeed * inputMag
      val targetYaw = atan2(dirX, dirZ) * (180f / PI.toFloat())
      yaw = lerpAngleDeg(yaw, targetYaw, dt * 12f)
      if (player.isProne || player.isCrouching) eatTimer = 0f
    }

    var vy = player.velocity.y
    var grounded = player.isGrounded
    if (jumpQueued && swimmingHere) {
      // Impulso de golfinho para sair/subir na margem
      vy = 3.4f
      grounded = false
      sfx.playSplash()
    } else if (jumpQueued && grounded && !player.isProne) {
      vy = 6.8f
      grounded = false
      sfx.playJump()
    }
    jumpQueued = false

    vy -= (if (swimmingHere) 7.5f else 18.5f) * dt
    var nextX = player.position.x + vx * dt
    var nextY = player.position.y + vy * dt
    var nextZ = player.position.z + vz * dt

    val groundY = getGroundHeight(nextX, nextZ)
    val zoneNext = world.waterZones.firstOrNull { it.contains(nextX, nextZ) }
    val swimmingNext = zoneNext != null && nextY < zoneNext.surfaceY + 0.35f
    if (swimmingNext && zoneNext != null) {
      // Flutuacao: corpo submerso, cabeca e ombros fora da agua
      val swimY = zoneNext.surfaceY - 0.30f + sin(elapsedTime * 2.4f) * 0.045f
      nextY = lerp(nextY, swimY, clamp(dt * 5f, 0f, 1f))
      vy = 0f
      grounded = false
    } else if (isSwimmingState && nextY < groundY - 0.02f) {
      // Saindo pela margem: sobe suave ate o chao, sem pulo/teleporte
      nextY = lerp(nextY, groundY, clamp(dt * 6f, 0f, 1f))
      vy = 0f
      grounded = false
    } else if (nextY <= groundY) {
      nextY = groundY
      vy = 0f
      grounded = true
    }
    if (swimmingNext && !isSwimmingState && zoneNext != null) {
      sfx.playSplash()
      showToast("Nadando no ${zoneNext.name}! Ande até a margem para sair.")
    } else if (!swimmingNext && isSwimmingState) {
      sfx.playSplash()
    }
    isSwimmingState = swimmingNext

    // Limites do pais (Redland + Vila Aurora + Porto Alto)
    nextX = clamp(nextX, -WORLD_BOUND, WORLD_BOUND)
    nextZ = clamp(nextZ, -WORLD_BOUND, WORLD_BOUND)

    // Smooth circle-vs-AABB collision against buildings, shop counters, trees, and monument
    val charHeight = if (player.isProne) 0.55f else if (player.isCrouching) 1.25f else 1.75f
    val charRadius = 0.42f
    for (box in world.solidColliders) {
      val resolved = box.resolveCircleXZ(nextX, nextZ, charRadius, nextY, nextY + charHeight)
      if (resolved != null) {
        nextX = resolved.x
        nextZ = resolved.y
      }
    }

    // Colisores dinamicos do elevador (cabine, portas, poco vazio)
    for (box in elevatorColliders()) {
      val resolved = box.resolveCircleXZ(nextX, nextZ, charRadius, nextY, nextY + charHeight)
      if (resolved != null) {
        nextX = resolved.x
        nextZ = resolved.y
      }
    }
    if (elevator.phase == ElevatorPhase.MOVING && elevatorRiding) {
      // Ninguem sai da cabine em viagem
      nextX = clamp(nextX, elevator.cabinCenter.x - 1.12f, elevator.cabinCenter.x + 1.12f)
      nextZ = clamp(nextZ, 44.88f, 47.12f)
      nextY = elevator.cabinCenter.y
      elevatorPlayerOffset = Vec3(nextX - elevator.cabinCenter.x, 0f, nextZ - elevator.cabinCenter.z)
    }

    // Collide softly against parked/slow vehicles
    for (v in vehicles) {
      val dx = nextX - v.position.x
      val dz = nextZ - v.position.z
      val dist = sqrt(dx * dx + dz * dz)
      if (dist < 1.65f && dist > 1e-4f) {
        val push = 1.65f - dist
        nextX += (dx / dist) * push
        nextZ += (dz / dist) * push
      }
    }

    val posture = when {
      isSwimmingState -> PlayerPosture.SWIMMING
      !grounded -> PlayerPosture.JUMP
      eatTimer > 0f && inputMag < 0.1f -> PlayerPosture.EATING
      player.isProne -> PlayerPosture.PRONE
      player.isCrouching -> PlayerPosture.CROUCH
      sprinting -> PlayerPosture.RUN
      inputMag > 0.1f -> PlayerPosture.WALK
      else -> PlayerPosture.IDLE
    }

    player = player.copy(
      position = Vec3(nextX, nextY, nextZ),
      velocity = Vec3(vx, vy, vz),
      yawDeg = yaw,
      posture = posture,
      isGrounded = grounded,
      isSprinting = sprinting && !isSwimmingState,
      isCrouching = if (isSwimmingState) false else player.isCrouching,
      isProne = if (isSwimmingState) false else player.isProne,
      eatingTimer = eatTimer,
      animTime = player.animTime + dt,
    )
  }

  /** Profundidade de afundamento: sobe na agua, recupera fora dela (2.3). */
  private fun sinkDepthFor(v: VehicleState, x: Float, z: Float, dt: Float): Float {
    val inWater = world.waterZones.any { it.contains(x, z) }
    return if (inWater) {
      (v.sinkDepth + dt * 0.38f).coerceAtMost(1.15f)
    } else {
      (v.sinkDepth - dt * 0.55f).coerceAtLeast(0f)
    }
  }

  private fun updateVehicles(dt: Float) {
    nitroActive = false
    val hornNow = hornQueued
    hornQueued = false
    if (hornNow && player.vehicleId != null && player.vehicleSeat == 0) {
      sfx.playCarHorn()
    }

    for (i in vehicles.indices) {
      var v = vehicles[i]

      if (v.isOccupiedByPlayer) {
        // Player arcade-realistic vehicle physics
        val effectiveSteer = if (abs(steerInput) > 0.05f) steerInput else joyX
        val targetSteerAngle = -effectiveSteer * 30f
        val steerAngle = lerp(v.steerAngleDeg, targetSteerAngle, dt * 10f)

        var speed = v.speed
        val vehicleZoneEarly = world.waterZones.firstOrNull { it.contains(v.position.x, v.position.z) }
        val engineDeadNow = v.engineDead || (vehicleZoneEarly != null && v.sinkDepth > 0.30f)

        // 2.4: combustivel, nitro (esportivos, segurar NITRO = sprintHeld)
        // e avaria limitando desempenho.
        val sports = isSportsKind(v.kind)
        var fuelNow = v.fuel
        var nitroNow = v.nitro
        var damageNow = v.damage
        val noFuel = fuelNow <= 0f
        val usingNitro = sports && sprintHeld && gasHeld && nitroNow > 0f &&
          !noFuel && !engineDeadNow
        nitroActive = usingNitro
        if (usingNitro) {
          nitroNow = max(0f, nitroNow - 26f * dt)
        } else if (sports) {
          nitroNow = (nitroNow + 4.5f * dt).coerceAtMost(100f)
        }
        if (gasHeld && !engineDeadNow && !noFuel) {
          val burn = 0.10f + abs(speed) * 0.014f + if (usingNitro) 0.55f else 0f
          fuelNow = max(0f, fuelNow - burn * dt)
          if (fuelNow <= 0f && fuelToastCooldown <= 0f) {
            fuelToastCooldown = 8f
            showToast("Sem combustível! O motor falhou. Vá a um posto para abastecer.")
          } else if (fuelNow < 15f && v.fuel >= 15f) {
            showToast("Reserva de combustível! Abasteça num posto logo.")
          }
        } else if (gasHeld && noFuel && fuelToastCooldown <= 0f) {
          fuelToastCooldown = 8f
          showToast("Tanque vazio! Abasteça num posto para voltar a andar.")
        }

        val accel = (if (sports) 15.5f else 13.5f) *
          (1f - damageNow / 100f * 0.35f) + if (usingNitro) 17f else 0f
        if (gasHeld && !engineDeadNow && !noFuel) {
          speed += accel * dt
        } else if (brakeHeld) {
          speed -= if (speed > 0.5f) 20f * dt else 9.5f * dt
        } else {
          // Rolling drag (sem combustivel o carro engasga e perde forca)
          val drag = if (noFuel && gasHeld) 2.4f else 1.4f
          speed *= (1f - drag * dt).coerceAtLeast(0f)
          if (abs(speed) < 0.08f) speed = 0f
        }

        if (handbrakeHeld) {
          speed *= (1f - 4.2f * dt).coerceAtLeast(0f)
        }
        val baseTopSpeed = when (v.kind) {
          VehicleKind.RACE_FUTURE -> 46f
          VehicleKind.RACE -> 42f
          VehicleKind.SPORT_COUPE -> 36f
          VehicleKind.LUXURY_SUV -> 33f
          VehicleKind.POLICE -> 32f
          VehicleKind.HATCHBACK -> 30f
          else -> 27f
        }
        val topSpeed = baseTopSpeed * (1f - damageNow / 100f * 0.45f) +
          if (usingNitro) 9f else 0f
        speed = clamp(speed, -10f, topSpeed)
        val vehicleZone = vehicleZoneEarly
        if (vehicleZone != null) {
          // 2.3: carro na agua AFUNDA e o motor morre (nada de andar sobre a agua)
          speed *= (1f - 3.2f * dt).coerceAtLeast(0f)
          if (waterToastCooldown <= 0f) {
            waterToastCooldown = 6f
            showToast(
              if (engineDeadNow) "O motor morreu e o carro esta afundando no ${vehicleZone.name}! Saia e nade!"
              else "Carro no ${vehicleZone.name} afundando! Volte para a margem ou para a ponte!"
            )
          }
        }

        // Turn rate proportional to speed & steering angle
        val speedFactor = (abs(speed) / 8f).coerceIn(0f, 1.15f)
        val turnDirection = if (speed >= -0.05f) 1f else -1f
        val yawRate = (steerAngle / 30f) * 112f * speedFactor * turnDirection * (if (handbrakeHeld) 1.35f else 1f)
        val nextYaw = wrapAngleDeg(v.yawDeg + yawRate * dt)

        val rad = nextYaw * (PI.toFloat() / 180f)
        val fwdX = sin(rad)
        val fwdZ = cos(rad)

        var nextX = clamp(v.position.x + fwdX * speed * dt, -WORLD_BOUND, WORLD_BOUND)
        var nextZ = clamp(v.position.z + fwdZ * speed * dt, -WORLD_BOUND, WORLD_BOUND)

        // Building / monument collision bounce
        val speedBeforeHit = speed
        var crashed = false
        for (box in world.solidColliders) {
          val resolved = box.resolveCircleXZ(nextX, nextZ, 1.55f, 0f, 1.6f)
          if (resolved != null) {
            nextX = resolved.x
            nextZ = resolved.y
            if (abs(speedBeforeHit) > 6f) crashed = true
            speed *= -0.32f
          }
        }
        if (crashed) {
          sfx.playCrashAt(player.position, Vec3(nextX, v.position.y, nextZ), player.yawDeg)
          val impact = abs(speedBeforeHit)
          if (impact > 7f) {
            damageNow = (damageNow + (impact - 6f) * 2.2f).coerceAtMost(100f)
            if (impact > 16f) wantedLevel += 1
            if (damageNow > 60f && damageToastCooldown <= 0f) {
              damageToastCooldown = 10f
              showToast(
                "Carro muito avariado (${damageNow.toInt()}%) soltando fumaça! " +
                  "Leve à oficina para consertar."
              )
            } else if (damageToastCooldown <= 0f) {
              damageToastCooldown = 10f
              showToast("Batida! Avaria do carro: ${damageNow.toInt()}%.")
            }
          }
        }
        // Motor continuo + pneu cantando
        sfx.updateEngine(
          speedKmh = if (engineDeadNow || noFuel) {
            abs(speed) * 0.8f // motor engasgando sem combustivel
          } else {
            abs(speed) * 3.6f
          },
          throttle = gasHeld && !engineDeadNow && !noFuel,
          nitroBoost = usingNitro,
        )
        if ((handbrakeHeld && abs(speed) > 7f) || (abs(steerAngle) > 24f && abs(speed) > 16f)) {
          if (elapsedTime - lastSkidTime > 0.7f) {
            lastSkidTime = elapsedTime
            sfx.playTireSkid()
          }
        }

        // Dynamic suspension pitch & body roll (+ inclinacao ao afundar)
        val sinkNow = sinkDepthFor(v, nextX, nextZ, dt)
        val targetPitch = (if (gasHeld) -2.4f else if (brakeHeld || handbrakeHeld) 3.2f else 0f) + sinkNow * 7f
        val targetRoll = (steerAngle / 30f) * (speed / 20f) * 4.5f + sinkNow * 5f
        val zoneAtNext = world.waterZones.firstOrNull { it.contains(nextX, nextZ) }
        val sinkY = if (zoneAtNext != null) zoneAtNext.surfaceY - sinkNow else -sinkNow

        v = v.copy(
          position = Vec3(nextX, sinkY, nextZ),
          sinkDepth = sinkNow,
          engineDead = engineDeadNow && zoneAtNext != null,
          sunkTimer = if (sinkNow > 1.05f) v.sunkTimer + dt else 0f,
          yawDeg = nextYaw,
          speed = speed,
          steerAngleDeg = steerAngle,
          wheelSpinDeg = (v.wheelSpinDeg + speed * 110f * dt) % 360f,
          pitchDeg = lerp(v.pitchDeg, targetPitch, dt * 8f),
          rollDeg = lerp(v.rollDeg, targetRoll, dt * 8f),
          hornTimer = if (hornNow) 0.6f else max(0f, v.hornTimer - dt),
          fuel = fuelNow,
          nitro = nitroNow,
          damage = damageNow,
        )

        if (hornNow) {
          scareNpcsAround(v.position, 16f)
          if (wsClient.isConnected()) {
            val hornPos = v.position
            netExecutor.execute { wsClient.sendHorn(hornPos) }
          }
        }
      } else if (v.remoteDriverId != null) {
        // Transform vem da rede (updateRemotePlayers). Se o motorista
        // sumiu sem avisar, libera o carro para a fisica estacionada.
        if (remotePlayers[v.remoteDriverId] == null) {
          // Replica vazia e removida no step (fora deste loop indexado)
          v = v.copy(remoteDriverId = null)
        } else {
          v = v.copy(hornTimer = max(0f, v.hornTimer - dt))
        }
      } else if (v.isTraffic && v.routeWaypoints.isNotEmpty()) {
        // Autonomous Redland ring road traffic AI
        val targetWp = v.routeWaypoints[v.currentWaypointIdx]
        val dx = targetWp.x - v.position.x
        val dz = targetWp.z - v.position.z
        val dist = sqrt(dx * dx + dz * dz)
        var wpIdx = v.currentWaypointIdx
        if (dist < 2.2f) {
          wpIdx = (wpIdx + 1) % v.routeWaypoints.size
        }
        val nextWp = v.routeWaypoints[wpIdx]
        val tdx = nextWp.x - v.position.x
        val tdz = nextWp.z - v.position.z
        val targetYaw = atan2(tdx, tdz) * (180f / PI.toFloat())
        val yaw = lerpAngleDeg(v.yawDeg, targetYaw, dt * 4.5f)
        val rad = yaw * (PI.toFloat() / 180f)

        // Slow down if player is directly ahead
        val playerDist = v.position.xzDistanceTo(player.position)
        val targetSpeed = if (playerDist < 5.5f && player.vehicleId == null) 0f else 8.2f
        val speed = lerp(v.speed, targetSpeed, dt * 3f)

        var tx = v.position.x + sin(rad) * speed * dt
        var tz = v.position.z + cos(rad) * speed * dt
        // Trafego nunca entra na agua (ponte fica fora das zonas nadaveis)
        if (world.waterZones.any { it.contains(tx, tz) }) {
          tx = v.position.x
          tz = v.position.z
        }
        val tSink = sinkDepthFor(v, tx, tz, dt)
        val tZone = world.waterZones.firstOrNull { it.contains(tx, tz) }
        v = v.copy(
          position = Vec3(tx, if (tZone != null) tZone.surfaceY - tSink else -tSink, tz),
          yawDeg = yaw,
          speed = if (tSink > 0.3f) 0f else speed,
          wheelSpinDeg = (v.wheelSpinDeg + speed * 110f * dt) % 360f,
          currentWaypointIdx = wpIdx,
          sinkDepth = tSink,
          engineDead = tSink > 0.3f,
          sunkTimer = if (tSink > 1.05f) v.sunkTimer + dt else 0f,
        )
      } else {
        // Parked car deceleration (+ afunda se estiver na agua)
        val speed = v.speed * (1f - 2.5f * dt).coerceAtLeast(0f)
        val rad = v.yawDeg * (PI.toFloat() / 180f)
        val px2 = v.position.x + sin(rad) * speed * dt
        val pz2 = v.position.z + cos(rad) * speed * dt
        val pSink = sinkDepthFor(v, px2, pz2, dt)
        val pZone = world.waterZones.firstOrNull { it.contains(px2, pz2) }
        val pSunkTimer = if (pSink > 1.05f) v.sunkTimer + dt else 0f
        v = if (pSunkTimer > 25f && occupiedSeatsLocked(v.id).isEmpty()) {
          // Guincho: carro submerso volta para o ponto original depois de 25s
          showToast("${v.displayName} foi guinchado de volta para a rua.")
          v.copy(
            position = v.homePosition,
            yawDeg = v.homeYawDeg,
            speed = 0f,
            sinkDepth = 0f,
            engineDead = false,
            sunkTimer = 0f,
            pitchDeg = 0f,
            rollDeg = 0f,
          )
        } else {
          v.copy(
            position = Vec3(px2, if (pZone != null) pZone.surfaceY - pSink else -pSink, pz2),
            speed = if (abs(speed) < 0.05f) 0f else speed,
            pitchDeg = lerp(v.pitchDeg, pSink * 7f, dt * 6f),
            rollDeg = lerp(v.rollDeg, pSink * 5f, dt * 6f),
            sinkDepth = pSink,
            engineDead = pSink > 0.3f,
            sunkTimer = pSunkTimer,
          )
        }
      }

      vehicles[i] = v
    }
  }

  private fun scareNpcsAround(origin: Vec3, radius: Float) {
    for (i in npcs.indices) {
      val npc = npcs[i]
      if (npc.role == NpcRole.CLERK || npc.aggroTimer > 0f || npc.mood == NpcMood.RAGDOLL) continue
      if (npc.vehicleId != null) continue
      val dist = npc.position.xzDistanceTo(origin)
      if (dist < radius) {
        val away = (npc.position - origin).normalized()
        val fleeYaw = atan2(away.x, away.z) * (180f / PI.toFloat())
        npcs[i] = npc.copy(
          mood = NpcMood.SCARED,
          scareTimer = 2.6f,
          yawDeg = fleeYaw,
          velocity = Vec3(away.x * 5.2f, 2.2f, away.z * 5.2f),
        )
      }
    }
  }

  private fun updateNpcs(dt: Float) {
    for (i in npcs.indices) {
      var npc = npcs[i]
      // Acompanhante sentada (2.6): acompanha o banco, nao anda, nao e
      // atropelada nem alvo. Desce se o carro sumir/afundar, ou se o
      // jogador foi embora a pe (motorista descer NAO ejeta na hora).
      val npcVehicleId = npc.vehicleId
      if (npcVehicleId != null) {
        val v = vehicles.firstOrNull { it.id == npcVehicleId }
        when {
          v == null -> {
            npcs[i] = npc.copy(
              vehicleId = null, vehicleSeat = -1, velocity = Vec3.ZERO,
              position = Vec3(
                npc.position.x,
                getGroundHeight(npc.position.x, npc.position.z),
                npc.position.z,
              ),
            )
          }
          v.sinkDepth > 0.6f -> ejectNpcBesideCarLocked(i, v)
          player.vehicleId != npcVehicleId && abs(v.speed) < 0.5f &&
            player.position.xzDistanceTo(v.position) > 16f -> {
            ejectNpcBesideCarLocked(i, v)
            showToast("${npc.name} desceu do carro e voltou a passear.")
          }
          else -> {
            npcs[i] = npc.copy(
              position = VehicleSeats.seatWorldPosition(v, npc.vehicleSeat.coerceAtLeast(1)),
              yawDeg = v.yawDeg,
              velocity = Vec3.ZERO,
              mood = NpcMood.CALM,
              scareTimer = 0f,
              animTime = npc.animTime + dt,
            )
          }
        }
        continue
      }
      if (npc.role == NpcRole.CLERK) {
        // Clerks remain behind shop counters and face slightly toward player if nearby
        val distToPlayer = npc.position.xzDistanceTo(player.position)
        val targetYaw = if (distToPlayer < 8f) {
          atan2(player.position.x - npc.position.x, player.position.z - npc.position.z) * (180f / PI.toFloat())
        } else {
          npc.yawDeg
        }
        npcs[i] = npc.copy(yawDeg = lerpAngleDeg(npc.yawDeg, targetYaw, dt * 5f), animTime = npc.animTime + dt)
        continue
      }

      // Timers da IA defensiva + regeneracao da Sexta Feira fora de combate
      val nextAggro = max(0f, npc.aggroTimer - dt)
      npc = npc.copy(
        dodgeCooldown = max(0f, npc.dodgeCooldown - dt),
        aggroTimer = nextAggro,
        aggroTargetId = if (nextAggro <= 0f) null else npc.aggroTargetId,
        sinceHitTimer = npc.sinceHitTimer + dt,
        health = if (npc.role == NpcRole.HOSTILE && npc.mood != NpcMood.RAGDOLL && npc.sinceHitTimer > 8f) {
          (npc.health + 5f * dt).coerceAtMost(100f)
        } else {
          npc.health
        },
      )

      // Atropelamento vale para TODOS, inclusive a Sexta Feira.
      // Mas ela e esperta: ve o carro vindo e pula para o lado (com cooldown).
      if (npc.mood != NpcMood.RAGDOLL) {
        for (v in vehicles) {
          val vSpeed = abs(v.speed)
          val distCar = npc.position.xzDistanceTo(v.position)
          if (npc.role == NpcRole.HOSTILE && vSpeed > 6f && distCar in 2.6f..13f && npc.dodgeCooldown <= 0f) {
            val vRad = v.yawDeg * (PI.toFloat() / 180f)
            val carDirX = sin(vRad) * if (v.speed < 0f) -1f else 1f
            val carDirZ = cos(vRad) * if (v.speed < 0f) -1f else 1f
            val toNpcX = (npc.position.x - v.position.x) / distCar.coerceAtLeast(0.1f)
            val toNpcZ = (npc.position.z - v.position.z) / distCar.coerceAtLeast(0.1f)
            val headingDot = carDirX * toNpcX + carDirZ * toNpcZ
            if (headingDot > 0.82f) {
              val side = if ((carDirX * toNpcZ - carDirZ * toNpcX) >= 0f) 1f else -1f
              npc = npc.copy(
                dodgeTimer = 0.45f,
                dodgeCooldown = 1.4f,
                dodgeDirX = -carDirZ * side,
                dodgeDirZ = carDirX * side,
                sinceHitTimer = 0f,
              )
              if (v.isOccupiedByPlayer) showToast("Sexta Feira pulou para fora do caminho do carro!")
              break
            }
          }
          if (vSpeed > 3.2f && distCar < 2.3f) {
            val vRad = v.yawDeg * (PI.toFloat() / 180f)
            val impactDirX = sin(vRad) + (npc.position.x - v.position.x) * 0.4f
            val impactDirZ = cos(vRad) + (npc.position.z - v.position.z) * 0.4f
            val norm = sqrt(impactDirX * impactDirX + impactDirZ * impactDirZ).coerceAtLeast(0.1f)
            val launchSpeed = (vSpeed * 0.85f).coerceIn(5f, 15f)

            npc = npc.copy(
              mood = NpcMood.RAGDOLL,
              ragdollTimer = 4.5f,
              health = max(0f, npc.health - (vSpeed * 3.4f)),
              velocity = Vec3((impactDirX / norm) * launchSpeed, clamp(vSpeed * 0.42f, 3.2f, 7.5f), (impactDirZ / norm) * launchSpeed),
              ragdollSpinX = 25f,
              ragdollSpinZ = 35f,
              // 2.7: revida so contra o motorista que atropelou
              aggroTimer = if (v.isOccupiedByPlayer || v.remoteDriverId != null) {
                if (npc.role == NpcRole.HOSTILE) 18f else 10f
              } else npc.aggroTimer,
              aggroTargetId = when {
                v.isOccupiedByPlayer -> "player"
                v.remoteDriverId != null -> v.remoteDriverId
                else -> npc.aggroTargetId
              },
              sinceHitTimer = 0f,
            )
            sfx.playImpactHit()
            if (v.isOccupiedByPlayer) {
              showToast(
                "Voce atropelou ${npc.name}! (${(vSpeed * 3.6f).toInt()} km/h) Ela vai revidar..."
              )
            }
            break
          }
        }
      }

      // 2.7: sem provocacao, todo mundo passeia (inclusive a Sexta).
      // Com aggro, revida SO contra quem atirou/atropelou.
      if (npc.aggroTimer > 0f && npc.aggroTargetId != null &&
        npc.mood != NpcMood.RAGDOLL && npc.role != NpcRole.CLERK
      ) {
        npcs[i] = updateRetaliationNpc(i, npc, dt)
        continue
      }

      when (npc.mood) {
        NpcMood.RAGDOLL -> {
          val nextVy = npc.velocity.y - 18f * dt
          var nx = npc.position.x + npc.velocity.x * dt
          var ny = npc.position.y + nextVy * dt
          var nz = npc.position.z + npc.velocity.z * dt
          var vx = npc.velocity.x * (1f - 2.4f * dt).coerceAtLeast(0f)
          var vz = npc.velocity.z * (1f - 2.4f * dt).coerceAtLeast(0f)
          var vy = nextVy

          val ground = getGroundHeight(nx, nz)
          if (ny <= ground) {
            ny = ground
            if (vy < -2.2f) {
              vy = -vy * 0.35f
            } else {
              vy = 0f
              vx *= 0.82f
              vz *= 0.82f
            }
          }
          nx = clamp(nx, -WORLD_BOUND, WORLD_BOUND)
          nz = clamp(nz, -WORLD_BOUND, WORLD_BOUND)

          val remaining = npc.ragdollTimer - dt
          npc = if (remaining <= 0f) {
            npc.copy(
              position = if (npc.health <= 0f) npc.homePosition else Vec3(nx, ground, nz),
              velocity = Vec3.ZERO,
              mood = NpcMood.CALM,
              health = 100f,
              ragdollSpinX = 0f,
              ragdollSpinZ = 0f,
            )
          } else {
            npc.copy(
              position = Vec3(nx, ny, nz),
              velocity = Vec3(vx, vy, vz),
              ragdollTimer = remaining,
              ragdollSpinX = npc.ragdollSpinX + abs(vx + vz) * 28f * dt,
              ragdollSpinZ = npc.ragdollSpinZ + abs(vy) * 22f * dt,
              animTime = npc.animTime + dt,
            )
          }
        }

        NpcMood.SCARED -> {
          val nextVy = npc.velocity.y - 18f * dt
          var nx = clamp(npc.position.x + npc.velocity.x * dt, -WORLD_BOUND, WORLD_BOUND)
          var ny = npc.position.y + nextVy * dt
          var nz = clamp(npc.position.z + npc.velocity.z * dt, -WORLD_BOUND, WORLD_BOUND)
          val ground = getGroundHeight(nx, nz)
          val vy = if (ny <= ground) { ny = ground; 0f } else nextVy
          for (box in world.solidColliders) {
            val res = box.resolveCircleXZ(nx, nz, 0.38f, 0f, 1.7f)
            if (res != null) { nx = res.x; nz = res.y }
          }
          val rem = npc.scareTimer - dt
          npc = npc.copy(
            position = Vec3(nx, ny, nz),
            velocity = Vec3(npc.velocity.x, vy, npc.velocity.z),
            scareTimer = rem,
            mood = if (rem <= 0f) NpcMood.CALM else NpcMood.SCARED,
            animTime = npc.animTime + dt,
          )
        }

        NpcMood.CALM -> {
          if (npc.patrolWaypoints.isNotEmpty()) {
            val wp = npc.patrolWaypoints[npc.waypointIdx]
            val dx = wp.x - npc.position.x
            val dz = wp.z - npc.position.z
            val dist = sqrt(dx * dx + dz * dz)
            var wpIdx = npc.waypointIdx
            if (dist < 1.0f) {
              wpIdx = (wpIdx + 1) % npc.patrolWaypoints.size
            }
            val nextWp = npc.patrolWaypoints[wpIdx]
            val ndx = nextWp.x - npc.position.x
            val ndz = nextWp.z - npc.position.z
            val nLen = sqrt(ndx * ndx + ndz * ndz).coerceAtLeast(0.01f)
            val walkSpeed = 1.65f
            val vx = (ndx / nLen) * walkSpeed
            val vz = (ndz / nLen) * walkSpeed
            val yaw = lerpAngleDeg(npc.yawDeg, atan2(ndx, ndz) * (180f / PI.toFloat()), dt * 6f)
            var nx = npc.position.x + vx * dt
            var nz = npc.position.z + vz * dt
            for (box in world.solidColliders) {
              val res = box.resolveCircleXZ(nx, nz, 0.35f, 0f, 1.7f)
              if (res != null) { nx = res.x; nz = res.y }
            }
            npc = npc.copy(
              position = Vec3(nx, getGroundHeight(nx, nz), nz),
              velocity = Vec3(vx, 0f, vz),
              yawDeg = yaw,
              waypointIdx = wpIdx,
              animTime = npc.animTime + dt,
            )
          }
        }
      }
      npcs[i] = npc
    }
  }

  private fun updateTracers(dt: Float) {
    if (tracers.isEmpty()) return
    val alive = tracers.mapNotNull { t ->
      val remaining = t.timer - dt
      if (remaining <= 0f) null else t.copy(timer = remaining)
    }
    tracers.clear()
    tracers.addAll(alive)
  }

  /** Segmento (x1,z1)-(x2,z2) cruza algum colisor alto? (linha de visao) */
  private fun lineOfSightBlocked(x1: Float, z1: Float, x2: Float, z2: Float): Boolean {
    val dx = x2 - x1
    val dz = z2 - z1
    for (box in world.solidColliders) {
      if (box.maxY < 1.4f) continue
      var tMin = 0f
      var tMax = 1f
      var ok = true
      if (abs(dx) < 1e-5f) {
        if (x1 < box.minX || x1 > box.maxX) ok = false
      } else {
        var t1 = (box.minX - x1) / dx
        var t2 = (box.maxX - x1) / dx
        if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
        tMin = max(tMin, t1); tMax = minOf(tMax, t2)
        if (tMin > tMax) ok = false
      }
      if (!ok) continue
      if (abs(dz) < 1e-5f) {
        if (z1 < box.minZ || z1 > box.maxZ) continue
      } else {
        var t1 = (box.minZ - z1) / dz
        var t2 = (box.maxZ - z1) / dz
        if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
        tMin = max(tMin, t1); tMax = minOf(tMax, t2)
        if (tMin > tMax) continue
      }
      // Ignora o colisor onde ela mesma esta encostada
      if (tMin > 0.04f && tMin < 0.96f) return true
    }
    return false
  }

  /**
   * 2.7: revide, e SO revide. Ninguem comeca briga: a Sexta Feira
   * passeia desarmada como todo mundo e so saca a pistola contra quem
   * atirou nela ou a atropelou (aggroTargetId), por tempo limitado.
   * Crisalidas revidam fraco (tiro lento, pouco dano, mantem distancia
   * e foge se estiver muito machucada); a Sexta revida forte, com
   * esquiva/strafe/cobertura. Transeunte nunca e alvo. Atendente foge
   * (nem entra aqui: CLERK e excluido no chamador).
   */
  private fun updateRetaliationNpc(index: Int, npc: NpcState, dt: Float): NpcState {
    val strong = npc.role == NpcRole.HOSTILE
    var targetPos: Vec3? = null
    var targetIsLocalPlayer = false

    when (val targetId = npc.aggroTargetId) {
      "player" -> {
        targetPos = player.position
        targetIsLocalPlayer = true
      }
      null -> Unit
      else -> {
        val rp = remotePlayers[targetId]
        if (rp != null) targetPos = rp.position
      }
    }
    if (targetPos == null) {
      // Provocador sumiu (saiu da sala): acalma e volta a passear.
      return npc.copy(
        aggroTimer = 0f, aggroTargetId = null,
        mood = NpcMood.CALM, animTime = npc.animTime + dt,
      )
    }
    val target = targetPos ?: return npc.copy(animTime = npc.animTime + dt)
    val dx = target.x - npc.position.x
    val dz = target.z - npc.position.z
    val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
    val dirX = dx / dist
    val dirZ = dz / dist
    val yaw = lerpAngleDeg(npc.yawDeg, atan2(dx, dz) * (180f / PI.toFloat()), dt * 10f)

    var nx = npc.position.x
    var nz = npc.position.z
    var vx = 0f
    var vz = 0f
    var dodgeTimer = npc.dodgeTimer
    var strafeDir = npc.strafeDir
    // Troca o lado do strafe de tempos em tempos (imprevisivel)
    if ((elapsedTime * 0.45f).toInt() % 2 == 0) strafeDir = abs(strafeDir) else strafeDir = -abs(strafeDir)
    if (strafeDir == 0f) strafeDir = 1f

    val hurt = npc.health < 45f
    val weakFlee = !strong && npc.health < 35f
    val playerArmedClose = targetIsLocalPlayer && player.weapon != WeaponKind.NONE && dist < 8f

    when {
      dodgeTimer > 0f -> {
        // Pulo lateral de esquiva (tiro ou carro)
        dodgeTimer = max(0f, dodgeTimer - dt)
        vx = npc.dodgeDirX * 7.5f
        vz = npc.dodgeDirZ * 7.5f
      }
      strong && hurt && npc.sinceHitTimer < 6f && targetIsLocalPlayer -> {
        // Procura cobertura: ponto atras do colisor mais perto, longe do jogador
        var coverX: Float? = null
        var coverZ: Float? = null
        var bestCover = Float.MAX_VALUE
        for (box in world.solidColliders) {
          if (box.maxY < 1.4f) continue
          val cx = (box.minX + box.maxX) * 0.5f
          val cz = (box.minZ + box.maxZ) * 0.5f
          val dBox = npc.position.xzDistanceTo(Vec3(cx, 0f, cz))
          if (dBox > 20f) continue
          val awayX = cx - target.x
          val awayZ = cz - target.z
          val awayLen = sqrt(awayX * awayX + awayZ * awayZ).coerceAtLeast(0.1f)
          val halfDiag = sqrt(
            ((box.maxX - box.minX) * 0.5f).let { it * it } +
              ((box.maxZ - box.minZ) * 0.5f).let { it * it }
          )
          val px = cx + (awayX / awayLen) * (halfDiag + 1.0f)
          val pz = cz + (awayZ / awayLen) * (halfDiag + 1.0f)
          val dCover = npc.position.xzDistanceTo(Vec3(px, 0f, pz))
          if (dCover < bestCover) {
            bestCover = dCover
            coverX = px
            coverZ = pz
          }
        }
        val losBlocked = lineOfSightBlocked(npc.position.x, npc.position.z, target.x, target.z)
        if (coverX != null && coverZ != null && !losBlocked) {
          val cdx = coverX - npc.position.x
          val cdz = coverZ - npc.position.z
          val cLen = sqrt(cdx * cdx + cdz * cdz).coerceAtLeast(0.1f)
          vx = (cdx / cLen) * 5.2f
          vz = (cdz / cLen) * 5.2f
        } else {
          // Ja esta atras de cobertura: strafe curto espiando e atirando
          vx = -dirZ * strafeDir * 1.6f
          vz = dirX * strafeDir * 1.6f
        }
      }
      weakFlee -> {
        // Crisalida muito machucada: foge em vez de trocar tiro
        vx = -dirX * 5.4f
        vz = -dirZ * 5.4f
      }
      playerArmedClose || dist < 6.5f -> {
        // Recua mantendo distancia de tiro, em ziguezague
        val zig = sin(elapsedTime * 5.5f) * 0.7f
        vx = (-dirX + -dirZ * zig) * 4.4f
        vz = (-dirZ + dirX * zig) * 4.4f
      }
      dist > if (strong) 15f else 14f -> {
        // Aproxima em ziguezague (dificil de acertar); fraca nao cola
        val zig = sin(elapsedTime * 4.2f) * 0.55f
        val chaseSpeed = if (strong) 4.6f else 3.6f
        vx = (dirX + -dirZ * zig) * chaseSpeed
        vz = (dirZ + dirX * zig) * chaseSpeed
      }
      else -> {
        // Distancia ideal de tiro: orbita o alvo (strafe)
        vx = (-dirZ * strafeDir + dirX * (dist - 11f) * 0.12f) * 3.4f
        vz = (dirX * strafeDir + dirZ * (dist - 11f) * 0.12f) * 3.4f
      }
    }

    nx = clamp(nx + vx * dt, -WORLD_BOUND, WORLD_BOUND)
    nz = clamp(nz + vz * dt, -WORLD_BOUND, WORLD_BOUND)
    for (box in world.solidColliders) {
      val res = box.resolveCircleXZ(nx, nz, 0.35f, 0f, 1.7f)
      if (res != null) { nx = res.x; nz = res.y }
    }

    var cooldown = npc.attackCooldown - dt
    val losBlockedNow = lineOfSightBlocked(nx, nz, target.x, target.z)
    if (!weakFlee && dist <= 16f && cooldown <= 0f && !losBlockedNow) {
      cooldown = if (strong) 0.70f else 1.50f
      val from = Vec3(nx + dirX * 0.55f, npc.position.y + 1.35f, nz + dirZ * 0.55f)
      // Precisao: erra mais se o jogador esta correndo/de carro ou longe
      val missChance = when {
        !strong -> 0.45f + dist / 16f * 0.20f
        targetIsLocalPlayer && player.vehicleId != null -> 0.45f
        targetIsLocalPlayer && player.posture == PlayerPosture.RUN -> 0.38f
        targetIsLocalPlayer && player.isCrouching -> 0.30f
        else -> 0.12f + dist / 16f * 0.15f
      }
      val missed = kotlin.random.Random.nextFloat() < missChance
      val spread = if (missed) (kotlin.random.Random.nextFloat() - 0.5f) * 3.2f else 0f
      val to = Vec3(target.x - dirZ * spread, target.y + 1.15f, target.z + dirX * spread)
      tracers.add(TracerEffect(from = from, to = to, timer = 0.12f))
      sfx.playGunshotAt(WeaponKind.PISTOL, player.position, from, player.yawDeg)
      if (!missed) {
        if (targetIsLocalPlayer) {
          val dmg = when {
            !strong -> if (player.vehicleId != null) 2f else 3f
            player.vehicleId != null -> 4f
            else -> 7f
          }
          player = player.copy(health = max(0f, player.health - dmg))
          if (strong) showToast("Sexta Feira esta revidando!")
        }
      }
    }

    return npc.copy(
      position = Vec3(nx, getGroundHeight(nx, nz), nz),
      velocity = Vec3(vx, 0f, vz),
      // Fugindo: olha para onde corre, nao para o provocador
      yawDeg = if (weakFlee) {
        lerpAngleDeg(npc.yawDeg, atan2(-dx, -dz) * (180f / PI.toFloat()), dt * 10f)
      } else {
        yaw
      },
      attackCooldown = cooldown,
      dodgeTimer = dodgeTimer,
      strafeDir = strafeDir,
      animTime = npc.animTime + dt,
    )
  }

  private fun updateHungerAndHealth(dt: Float) {
    val decayRate = when (player.posture) {
      PlayerPosture.SWIMMING -> 1.10f
      PlayerPosture.RUN -> 1.35f
      PlayerPosture.WALK, PlayerPosture.JUMP -> 0.55f
      PlayerPosture.SITTING -> 0.14f
      else -> 0.28f
    }
    val nextHunger = max(0f, player.hunger - decayRate * dt)
    var nextHealth = player.health
    if (player.posture == PlayerPosture.SITTING && nextHunger >= 50f && nextHealth < 100f) {
      nextHealth = (nextHealth + 0.8f * dt).coerceAtMost(100f)
    }
    if (nextHunger <= 0f) {
      nextHealth = max(0f, nextHealth - 1.8f * dt)
      if (nextHealth <= 0f) {
        // Respawn in Redland Central Plaza with hospital fee
        player.vehicleId?.let { vid ->
          val idx = vehicles.indexOfFirst { it.id == vid }
          if (idx >= 0 && player.vehicleSeat == 0) {
            vehicles[idx] = vehicles[idx].copy(isOccupiedByPlayer = false, speed = 0f)
            sfx.stopEngine()
          }
        }
        player = player.copy(
          position = Vec3(0f, 0f, 15.5f),
          velocity = Vec3.ZERO,
          health = 100f,
          hunger = 65f,
          vehicleId = null,
          vehicleSeat = -1,
          benchId = null,
          cash = max(0, player.cash - 50),
        )
        showToast("Você desmaiou de fome! Atendimento médico: -R$ 50")
        return
      }
    }
    player = player.copy(hunger = nextHunger, health = nextHealth)
  }

  private fun updateCamera(dt: Float) {
    val isDriving = player.vehicleId != null // motorista ou passageiro
    val isSitting = player.benchId != null
    val focusHeight = when {
      isDriving -> 1.35f
      player.posture == PlayerPosture.SWIMMING -> 0.75f
      isSitting -> 1.05f
      player.isProne -> 0.45f
      player.isCrouching -> 1.00f
      else -> 1.52f
    }
    // 2.7: pitch negativo = olhar p/ cima: alvo sobe junto p/ a camera
    // nao enterrar no chao e o ceu entrar no quadro.
    val lookUpLift = if (cameraPitchDeg < 0f) -cameraPitchDeg * 0.025f else 0f
    val desiredTarget = Vec3(
      player.position.x,
      player.position.y + focusHeight + lookUpLift,
      player.position.z,
    )
    val desiredArmDist = when {
      isDriving && nitroActive -> 7.2f // nitro: camera recua (sensacao de velocidade)
      isDriving -> 5.6f
      player.posture == PlayerPosture.SWIMMING -> 4.0f
      isSitting -> 3.2f
      else -> 3.05f // camera perto estilo Rio Rise: personagem grande na tela
    }

    val yawRad = cameraYawDeg * (PI.toFloat() / 180f)
    val pitchRad = cameraPitchDeg * (PI.toFloat() / 180f)
    val dir = Vec3(
      sin(yawRad) * cos(pitchRad),
      sin(pitchRad),
      cos(yawRad) * cos(pitchRad),
    ).normalized()

    // Spring-arm raycast collision so camera never clips inside buildings/walls!
    var clippedDist = desiredArmDist
    for (box in world.cameraColliders) {
      val hitT = box.intersectRay(desiredTarget, dir, desiredArmDist)
      if (hitT != null && hitT < clippedDist) {
        clippedDist = (hitT - 0.32f).coerceAtLeast(1.1f)
      }
    }

    var desiredPos = desiredTarget + dir * clippedDist
    // 2.3: camera presa dentro da cabine (nunca atravessa a parede na viagem)
    if (playerInsideCabin() || (elevator.phase == ElevatorPhase.MOVING && elevatorRiding)) {
      val c = elevator.cabinCenter
      desiredPos = Vec3(
        clamp(desiredPos.x, c.x - 1.22f, c.x + 1.22f),
        clamp(desiredPos.y, c.y + 0.45f, c.y + 2.78f),
        clamp(desiredPos.z, 44.78f, 47.22f),
      )
    }
    val safeY = if (elevator.phase == ElevatorPhase.MOVING && elevatorRiding) {
      desiredPos.y
    } else {
      max(desiredPos.y, 0.35f)
    }
    val clampedPos = Vec3(desiredPos.x, safeY, desiredPos.z)

    val followSpeed = if (elevator.phase == ElevatorPhase.MOVING && elevatorRiding) {
      clamp(dt * 30f, 0.2f, 1f)
    } else {
      clamp(dt * 12f, 0.05f, 1f)
    }
    smoothCamTarget = lerpVec3(smoothCamTarget, desiredTarget, followSpeed)
    smoothCamPos = lerpVec3(smoothCamPos, clampedPos, followSpeed)
  }

  // ================= PASSAGEIROS (2.6) =================
  // Banco 0 = motorista, >=1 = passageiro. Ocupacao e derivada de:
  // jogador local + jogadores remotos (estado da rede) + NPC acompanhante.
  // Carro comprado so existe no aparelho do dono: na rede ele vai como
  // "owned_x@playerId" e os outros criam uma replica local desse id.

  private fun syncVehicleId(v: VehicleState): String =
    if (v.ownedByPlayer && !v.id.contains('@')) "${v.id}@$localPlayerId" else v.id

  private fun localVehicleIdForSync(syncId: String): String? {
    if (vehicles.any { it.id == syncId }) return syncId
    val suffix = "@$localPlayerId"
    if (syncId.endsWith(suffix)) {
      val base = syncId.removeSuffix(suffix)
      if (vehicles.any { it.id == base }) return base
    }
    return null
  }

  /** Garante o carro do jogador remoto neste aparelho (replica se preciso). */
  private fun ensureRemoteVehicleLocked(
    syncId: String,
    kind: VehicleKind?,
    colorRgb: FloatArray,
    pos: Vec3,
    yawDeg: Float,
  ): String {
    localVehicleIdForSync(syncId)?.let { return it }
    val k = kind ?: VehicleKind.CITY_SEDAN
    vehicles.add(
      VehicleState(
        id = syncId,
        displayName = when (k) {
          VehicleKind.TAXI_SEDAN -> "Taxi (jogador)"
          VehicleKind.POLICE -> "Viatura (jogador)"
          VehicleKind.AMBULANCE -> "Ambulância (jogador)"
          VehicleKind.FIRETRUCK -> "Bombeiros (jogador)"
          VehicleKind.VAN, VehicleKind.DELIVERY -> "Van (jogador)"
          VehicleKind.TRUCK -> "Caminhão (jogador)"
          VehicleKind.SUV, VehicleKind.LUXURY_SUV -> "SUV (jogador)"
          VehicleKind.RACE, VehicleKind.RACE_FUTURE -> "Corrida (jogador)"
          VehicleKind.SPORT_COUPE, VehicleKind.HATCHBACK -> "Esportivo (jogador)"
          else -> "Carro (jogador)"
        },
        kind = k,
        colorRgb = colorRgb,
        position = pos,
        yawDeg = yawDeg,
        homePosition = pos,
        homeYawDeg = yawDeg,
      )
    )
    return syncId
  }

  /** banco -> id de quem ocupa (local, remoto ou NPC) neste carro. */
  private fun occupiedSeatsLocked(localVehicleId: String): Map<Int, String> {
    val out = HashMap<Int, String>()
    if (player.vehicleId == localVehicleId && player.vehicleSeat >= 0) {
      out[player.vehicleSeat] = localPlayerId
    }
    for (rp in remotePlayers.values) {
      val syncId = rp.vehicleId ?: continue
      if (rp.vehicleSeat >= 0 && localVehicleIdForSync(syncId) == localVehicleId) {
        out.putIfAbsent(rp.vehicleSeat, rp.id)
      }
    }
    for (npc in npcs) {
      if (npc.vehicleId == localVehicleId && npc.vehicleSeat >= 0) {
        out.putIfAbsent(npc.vehicleSeat, npc.id)
      }
    }
    return out
  }

  private fun freePassengerSeatLocked(v: VehicleState, occupied: Map<Int, String>): Int? =
    (1 until VehicleSeats.seatCount(v.kind)).firstOrNull { it !in occupied }

  private fun passengerCountLocked(localVehicleId: String): Int =
    occupiedSeatsLocked(localVehicleId).keys.count { it >= 1 }

  /** Replica de carro comprado some quando ninguem mais esta nela. */
  private fun cleanupReplicaLocked(v: VehicleState, exceptRemoteId: String? = null) {
    if (!v.id.contains('@') || v.remoteDriverId != null) return
    if (player.vehicleId == v.id) return
    if (npcs.any { it.vehicleId == v.id }) return
    if (remotePlayers.values.any {
        it.id != exceptRemoteId && it.vehicleId == v.id && it.vehicleSeat >= 0
      }
    ) return
    vehicles.removeAll { it.id == v.id }
  }

  private fun releaseRemoteDriverLocked(playerId: String) {
    for (i in vehicles.indices) {
      val v = vehicles[i]
      if (v.remoteDriverId == playerId) {
        // Motorista saiu/desconectou: passageiros NAO sao ejetados.
        val freed = v.copy(remoteDriverId = null)
        vehicles[i] = freed
        cleanupReplicaLocked(freed, exceptRemoteId = playerId)
      }
    }
  }

  private fun releaseAllRemoteDriversLocked() {
    for (i in vehicles.indices) {
      if (vehicles[i].remoteDriverId != null) {
        vehicles[i] = vehicles[i].copy(remoteDriverId = null)
      }
    }
    vehicles.filter { it.id.contains('@') }.forEach { cleanupReplicaLocked(it) }
  }

  /** Posicao segura ao lado da porta deste banco (calcada, fora de parede). */
  private fun exitPositionBesideCar(v: VehicleState, seat: Int): Vec3 {
    val side = VehicleSeats.seatSide(v.kind, seat)
    val seatZ = VehicleSeats.seatOffset(v.kind, seat).z
    val rad = v.yawDeg * (PI.toFloat() / 180f)
    val cosY = cos(rad)
    val sinY = sin(rad)
    var exitX = clamp(v.position.x + side * 2.1f * cosY + seatZ * sinY, -WORLD_BOUND, WORLD_BOUND)
    var exitZ = clamp(v.position.z - side * 2.1f * sinY + seatZ * cosY, -WORLD_BOUND, WORLD_BOUND)
    val groundY = getGroundHeight(exitX, exitZ)
    for (box in world.solidColliders) {
      val resolved = box.resolveCircleXZ(exitX, exitZ, 0.44f, groundY, groundY + 1.75f)
      if (resolved != null) {
        exitX = resolved.x
        exitZ = resolved.y
      }
    }
    val zone = world.waterZones.firstOrNull { it.contains(exitX, exitZ) }
    return Vec3(
      exitX,
      if (zone != null) zone.surfaceY - 0.30f else getGroundHeight(exitX, exitZ),
      exitZ,
    )
  }

  /** Perdeu o banco (conflito): muda p/ outro banco livre ou desce. */
  private fun moveLocalToFreeSeatOrExitLocked(v: VehicleState, reason: String) {
    val occupied = occupiedSeatsLocked(v.id).filterValues { it != localPlayerId }
    val free = freePassengerSeatLocked(v, occupied)
    if (free != null) {
      if (player.vehicleSeat == 0) {
        val idx = vehicles.indexOfFirst { it.id == v.id }
        if (idx >= 0) vehicles[idx] = vehicles[idx].copy(isOccupiedByPlayer = false)
        sfx.stopEngine()
        nitroActive = false
      }
      player = player.copy(
        vehicleSeat = free,
        posture = PlayerPosture.PASSENGER,
        position = VehicleSeats.seatWorldPosition(v, free),
        yawDeg = v.yawDeg,
      )
      showToast("$reason Você mudou para o ${VehicleSeats.seatLabel(v.kind, free)}.")
    } else {
      exitVehicleLocked()
      showToast("$reason Carro lotado, você desceu.")
    }
    stateSendAccum = 1f
  }

  /**
   * Dois jogadores no mesmo banco: vence o menor id (deterministico nos
   * dois aparelhos, mesmo sem arbitragem do servidor). NPC acompanhante
   * sempre cede o banco para jogador remoto.
   */
  private fun resolveSeatConflictsLocked() {
    val localVehicleId = player.vehicleId
    if (localVehicleId != null && player.vehicleSeat >= 0) {
      val rivals = remotePlayers.values.filter { rp ->
        rp.vehicleSeat == player.vehicleSeat &&
          rp.vehicleId?.let { localVehicleIdForSync(it) } == localVehicleId
      }
      if (rivals.any { it.id < localPlayerId }) {
        val v = vehicles.firstOrNull { it.id == localVehicleId }
        if (v != null) moveLocalToFreeSeatOrExitLocked(v, "Outro jogador pegou esse banco!")
      }
    }
    for (i in npcs.indices) {
      val npc = npcs[i]
      val vid = npc.vehicleId ?: continue
      if (npc.vehicleSeat < 0) continue
      val rivalRemote = remotePlayers.values.any { rp ->
        rp.vehicleSeat == npc.vehicleSeat &&
          rp.vehicleId?.let { localVehicleIdForSync(it) } == vid
      }
      val rivalLocal = player.vehicleId == vid && player.vehicleSeat == npc.vehicleSeat
      if (!rivalRemote && !rivalLocal) continue
      val v = vehicles.firstOrNull { it.id == vid } ?: continue
      val occupied = occupiedSeatsLocked(vid).filterValues { it != npc.id }
      val free = freePassengerSeatLocked(v, occupied)
      if (free != null) {
        npcs[i] = npc.copy(
          vehicleSeat = free,
          position = VehicleSeats.seatWorldPosition(v, free),
          yawDeg = v.yawDeg,
        )
        showToast("${npc.name} trocou para o ${VehicleSeats.seatLabel(v.kind, free)}.")
      } else {
        ejectNpcBesideCarLocked(i, v)
        showToast("${npc.name} desceu: carro lotado.")
      }
    }
  }

  private fun ejectNpcBesideCarLocked(index: Int, v: VehicleState) {
    val npc = npcs[index]
    npcs[index] = npc.copy(
      vehicleId = null,
      vehicleSeat = -1,
      position = exitPositionBesideCar(v, npc.vehicleSeat.coerceAtLeast(1)),
      velocity = Vec3.ZERO,
      mood = NpcMood.CALM,
      scareTimer = 0f,
    )
  }

  /**
   * Acompanhante: a Crisalida calma mais perto (<=10m do carro) entra no
   * primeiro banco de passageiro livre quando o jogador assume o volante.
   * Retorna o nome dela (para o toast) ou null.
   */
  private fun inviteCompanionLocked(v: VehicleState): String? {
    if (npcs.any { it.vehicleId == v.id }) return null
    val seat = freePassengerSeatLocked(v, occupiedSeatsLocked(v.id)) ?: return null
    var bestIdx = -1
    var bestDist = 10f
    for (i in npcs.indices) {
      val npc = npcs[i]
      if (!npc.id.startsWith("npc_crisalida")) continue
      if (npc.role != NpcRole.PEDESTRIAN || npc.mood != NpcMood.CALM) continue
      if (npc.vehicleId != null) continue
      val d = npc.position.xzDistanceTo(v.position)
      if (d < bestDist) {
        bestDist = d
        bestIdx = i
      }
    }
    if (bestIdx < 0) return null
    val npc = npcs[bestIdx]
    npcs[bestIdx] = npc.copy(
      vehicleId = v.id,
      vehicleSeat = seat,
      position = VehicleSeats.seatWorldPosition(v, seat),
      velocity = Vec3.ZERO,
      yawDeg = v.yawDeg,
    )
    return npc.name
  }

  /** Mantem o jogador colado no carro/banco (motorista ou passageiro). */
  private fun syncLocalPlayerToVehicleLocked(advanceAnim: Boolean, dt: Float = 0f) {
    val vid = player.vehicleId ?: return
    val v = vehicles.firstOrNull { it.id == vid }
    if (v == null) {
      player = player.copy(
        vehicleId = null, vehicleSeat = -1, posture = PlayerPosture.IDLE,
      )
      return
    }
    val anim = if (advanceAnim) player.animTime + dt else player.animTime
    player = if (player.vehicleSeat <= 0) {
      player.copy(
        position = v.position, yawDeg = v.yawDeg,
        posture = PlayerPosture.DRIVING, animTime = anim,
      )
    } else {
      player.copy(
        position = VehicleSeats.seatWorldPosition(v, player.vehicleSeat),
        yawDeg = v.yawDeg, posture = PlayerPosture.PASSENGER, animTime = anim,
      )
    }
  }

  private fun enterVehicleLocked(vehicleId: String, seatWanted: Int = 0) {
    val idx = vehicles.indexOfFirst { it.id == vehicleId }
    if (idx < 0) return
    val v = vehicles[idx]
    if (abs(v.speed) > 5f) {
      showToast("O ${v.displayName} está em movimento! Espere ele parar.")
      return
    }
    val occupied = occupiedSeatsLocked(v.id)
    val seatCount = VehicleSeats.seatCount(v.kind)
    val seat = when {
      seatWanted in 0 until seatCount && seatWanted !in occupied -> seatWanted
      seatWanted == 0 -> freePassengerSeatLocked(v, occupied)
      else -> freePassengerSeatLocked(v, occupied)
        ?: if (0 !in occupied) 0 else null
    }
    if (seat == null) {
      showToast("O ${v.displayName} está lotado ($seatCount bancos ocupados)!")
      return
    }
    sprintHeld = false
    stateSendAccum = 1f
    if (seat == 0) {
      vehicles[idx] = v.copy(isOccupiedByPlayer = true, isTraffic = false, remoteDriverId = null)
      player = player.copy(
        vehicleId = v.id,
        vehicleSeat = 0,
        benchId = null,
        isCrouching = false,
        isProne = false,
        isSprinting = false,
        posture = PlayerPosture.DRIVING,
        position = v.position,
        yawDeg = v.yawDeg,
      )
      val companion = inviteCompanionLocked(vehicles[idx])
      val companionNote = if (companion != null) {
        " $companion entrou junto no banco de passageiro!"
      } else {
        ""
      }
      showToast(
        when {
          v.fuel <= 0f -> "Entrou em ${v.displayName} — tanque vazio! Abasteça num posto.$companionNote"
          v.fuel < 15f -> "Entrou em ${v.displayName} — combustível na reserva!$companionNote"
          isSportsKind(v.kind) -> "Entrou em ${v.displayName}. Segure NITRO para turbinar!$companionNote"
          else -> "Entrou em ${v.displayName}$companionNote"
        }
      )
    } else {
      // Passageiro: NAO liga isOccupiedByPlayer (quem dirige e outro:
      // jogador remoto, transito, ou ninguem ainda). Gas/freio/volante
      // do HUD sao ignorados pela simulacao neste banco.
      player = player.copy(
        vehicleId = v.id,
        vehicleSeat = seat,
        benchId = null,
        isCrouching = false,
        isProne = false,
        isSprinting = false,
        posture = PlayerPosture.PASSENGER,
        position = VehicleSeats.seatWorldPosition(v, seat),
        yawDeg = v.yawDeg,
      )
      showToast(
        when {
          v.remoteDriverId != null ->
            "Você é passageiro do ${v.displayName} (${VehicleSeats.seatLabel(v.kind, seat)}). " +
              "Aproveite a carona — SAIR desce do seu lado."
          v.isTraffic ->
            "Você pegou carona no ${v.displayName} (${VehicleSeats.seatLabel(v.kind, seat)})! " +
              "SAIR desce do seu lado."
          else ->
            "Você sentou de passageiro no ${v.displayName} (${VehicleSeats.seatLabel(v.kind, seat)}). " +
              "Para dirigir, desça e entre pelo lado esquerdo."
        }
      )
    }
  }

  private fun sitOnBenchLocked(benchId: String) {
    val bench = world.benches.firstOrNull { it.id == benchId } ?: return
    val rad = bench.yawDeg * (PI.toFloat() / 180f)
    val cosY = cos(rad)
    val sinY = sin(rad)

    // Share bench neatly in multiplayer if another player is already seated in the middle
    var seatSideOffset = 0f
    val occupantCenter = remotePlayers.values.any {
      it.posture == PlayerPosture.SITTING && it.position.xzDistanceTo(bench.center) < 0.45f
    }
    if (occupantCenter) {
      seatSideOffset = 0.46f
    }

    val seatX = bench.center.x + seatSideOffset * cosY + 0.04f * sinY
    val seatZ = bench.center.z - seatSideOffset * sinY + 0.04f * cosY
    val seatY = getGroundHeight(seatX, seatZ)

    player = player.copy(
      position = Vec3(seatX, seatY, seatZ),
      velocity = Vec3.ZERO,
      yawDeg = bench.yawDeg,
      posture = PlayerPosture.SITTING,
      isGrounded = true,
      isSprinting = false,
      isCrouching = false,
      isProne = false,
      benchId = bench.id,
    )
    showToast("Sentado no banco da praça")
  }

  private fun standUpFromBenchLocked() {
    val activeBenchId = player.benchId ?: return
    val bench = world.benches.firstOrNull { it.id == activeBenchId }
    if (bench != null) {
      val rad = bench.yawDeg * (PI.toFloat() / 180f)
      var exitX = clamp(bench.center.x + sin(rad) * 1.48f, -WORLD_BOUND, WORLD_BOUND)
      var exitZ = clamp(bench.center.z + cos(rad) * 1.48f, -WORLD_BOUND, WORLD_BOUND)
      val groundY = getGroundHeight(exitX, exitZ)
      for (box in world.solidColliders) {
        val resolved = box.resolveCircleXZ(exitX, exitZ, 0.44f, groundY, groundY + 1.75f)
        if (resolved != null) {
          exitX = resolved.x
          exitZ = resolved.y
        }
      }
      val exitZone = world.waterZones.firstOrNull { it.contains(exitX, exitZ) }
      player = player.copy(
        position = Vec3(
          exitX,
          if (exitZone != null) exitZone.surfaceY - 0.30f else getGroundHeight(exitX, exitZ),
          exitZ,
        ),
        velocity = Vec3.ZERO,
        benchId = null,
        posture = PlayerPosture.IDLE,
      )
    } else {
      player = player.copy(benchId = null, posture = PlayerPosture.IDLE, velocity = Vec3.ZERO)
    }
  }

  private fun exitVehicleLocked() {
    sprintHeld = false
    val activeId = player.vehicleId ?: return
    val seat = player.vehicleSeat
    val idx = vehicles.indexOfFirst { it.id == activeId }
    stateSendAccum = 1f
    if (idx >= 0) {
      val v = vehicles[idx]
      val wasDriver = seat <= 0
      if (wasDriver) {
        sfx.stopEngine()
        nitroActive = false
        vehicles[idx] = v.copy(isOccupiedByPlayer = false)
      }
      // Desce pelo lado da propria porta (motorista esquerda,
      // passageiro direita), na altura do banco ocupado.
      player = player.copy(
        position = exitPositionBesideCar(v, seat.coerceAtLeast(0)),
        velocity = Vec3.ZERO,
        vehicleId = null,
        vehicleSeat = -1,
        posture = PlayerPosture.IDLE,
      )
      val remaining = passengerCountLocked(activeId)
      showToast(
        when {
          wasDriver && remaining > 0 ->
            "Você desceu. $remaining passageiro(s) continua(m) no carro."
          wasDriver -> "Você desceu do ${v.displayName}."
          else -> "Você desceu do ${v.displayName}."
        }
      )
      cleanupReplicaLocked(vehicles[idx])
    } else {
      player = player.copy(
        vehicleId = null, vehicleSeat = -1, posture = PlayerPosture.IDLE,
      )
    }
  }

  private fun computeContextualAction(): ContextualAction {
    if (player.vehicleId != null) {
      return ContextualAction.ExitVehicle(player.vehicleId!!)
    }
    if (player.benchId != null) {
      return ContextualAction.StandUpFromBench(player.benchId!!)
    }

    // Painel interno do elevador (dentro da cabine)
    if (playerInsideCabin() && elevator.phase != ElevatorPhase.MOVING) {
      return ContextualAction.UseInteractPoint("elevador_painel", "ESCOLHER ANDAR")
    }

    // Check proximity to shop clerks (behind counter, within 4.4m)
    for (shop in world.shops) {
      val dist = player.position.xzDistanceTo(shop.clerkPosition)
      if (dist <= 4.4f) {
        return ContextualAction.TalkShopClerk(shop.id, shop.name, shop.clerkName)
      }
    }

    // Pontos de interacao (elevador, emprego, cama, mesa)
    for (point in world.interactPoints) {
      if (player.position.xzDistanceTo(point.position) <= point.radius) {
        return ContextualAction.UseInteractPoint(point.id, point.label)
      }
    }

    // Carro mais perto (3.5m, parado/devagar): o LADO decide o banco.
    // Esquerda = motorista (se livre), direita = passageiro. Banco
    // ocupado cai para o proximo livre; lotado ainda mostra ENTRAR
    // (o toast explica).
    var nearestVehicle: VehicleState? = null
    var bestDist = 3.5f
    for (v in vehicles) {
      if (v.sinkDepth > 0.6f) continue // submerso: nao da para entrar
      if (abs(v.speed) > 4f) continue // em movimento: sem embarque
      val d = player.position.xzDistanceTo(v.position)
      if (d < bestDist) {
        bestDist = d
        nearestVehicle = v
      }
    }
    if (nearestVehicle != null) {
      val v = nearestVehicle
      val occupied = occupiedSeatsLocked(v.id)
      val rad = v.yawDeg * (PI.toFloat() / 180f)
      val dx = player.position.x - v.position.x
      val dz = player.position.z - v.position.z
      val localX = dx * cos(rad) - dz * sin(rad)
      val freePassenger = freePassengerSeatLocked(v, occupied)
      val seat = when {
        localX > 0.15f -> freePassenger ?: if (0 !in occupied) 0 else -1
        0 !in occupied -> 0
        else -> freePassenger ?: -1
      }
      val name = if (seat >= 1) {
        "${v.displayName} • passageiro"
      } else {
        v.displayName
      }
      return ContextualAction.EnterVehicle(v.id, name, seat)
    }

    // Check proximity to nearest park bench (within 2.6m)
    var nearestBenchId: String? = null
    var bestBenchDist = 2.6f
    for (bench in world.benches) {
      val d = player.position.xzDistanceTo(bench.center)
      if (d < bestBenchDist) {
        bestBenchDist = d
        nearestBenchId = bench.id
      }
    }
    if (nearestBenchId != null) {
      return ContextualAction.SitOnBench(nearestBenchId)
    }

    return ContextualAction.None
  }

  private fun detectCurrentArea(): String {
    val px0 = player.position.x
    val pz0 = player.position.z
    if (isSwimmingState) {
      val zone = world.waterZones.firstOrNull { it.contains(px0, pz0) }
      if (zone != null) return "${zone.name} • Nadando"
    }
    if (playerInsideCabin() || elevator.phase == ElevatorPhase.MOVING) {
      return "Elevador • ${ElevatorLayout.floorLabel(elevator.displayFloor.toInt())}"
    }
    if (px0 in 13f..31f && pz0 in 38f..50f) return "Apartamento • 5º andar"
    if (px0 in 40f..54f && pz0 in 40f..52f) return "Residencial Redland • 3º andar"
    if (px0 in -8f..8f && pz0 in 40f..52f) return "Residencial Redland • Térreo"
    for (shop in world.shops) {
      if (shop.interiorBounds.containsXZ(player.position.x, player.position.z)) {
        return shop.name
      }
    }
    val ax = abs(player.position.x)
    val az = abs(player.position.z)
    val px = player.position.x
    val pz = player.position.z
    for (area in world.cityAreas) {
      if (px in area.minX..area.maxX && pz in area.minZ..area.maxZ) {
        return area.name
      }
    }
    return when {
      px > 100f && pz in 12f..56f -> "Lago Redland • Redland"
      px in 52f..76f && pz in 84f..104f -> "Loja de Armas • Zona Sul"
      ax > 96f || az > 96f -> "Rodovia do Contorno • Redland"
      pz < -72f -> "Zona Norte • Redland"
      pz > 72f -> "Zona Sul • Redland"
      px < -72f -> "Zona Oeste • Redland"
      px > 72f -> "Zona Leste • Redland"
      px > 45f && pz < -45f -> "Morro Redland • Redland"
      pz > 52f -> "Ponte Vermelha • Redland"
      px > 40f && pz > 40f -> "Parque Redland • Redland"
      px < -45f && pz > 20f -> "Posto Redland • Redland"
      ax <= 24f && az <= 24f -> "Praça Central • Redland"
      ax <= 35f && az <= 35f -> "Avenida Central • Redland"
      ax <= 58f && az <= 58f -> "Avenida Redland • Redland"
      else -> "Calçada Comercial • Redland"
    }
  }

  private fun getGroundHeight(x: Float, z: Float): Float {
    val ax = abs(x)
    val az = abs(z)
    return if (ax < 24.5f && az < 24.5f) 0.14f else 0.04f
  }

  private fun elevatorHudLabel(): String? {
    val nearDock = ElevatorLayout.floors.any { floor ->
      val dock = ElevatorLayout.dockCenter(floor)
      player.position.xzDistanceTo(Vec3(dock.x - ElevatorLayout.CABIN_HALF_X, 0f, 46f)) < 9f
    }
    if (!nearDock && !playerInsideCabin() && elevator.phase != ElevatorPhase.MOVING) return null
    val shownFloor = elevator.displayFloor.toInt()
    val state = when (elevator.phase) {
      ElevatorPhase.IDLE_CLOSED -> "portas fechadas"
      ElevatorPhase.OPENING -> "portas abrindo"
      ElevatorPhase.OPEN -> "portas abertas"
      ElevatorPhase.CLOSING -> "portas fechando"
      ElevatorPhase.MOVING ->
        if (elevator.targetFloor > elevatorFromFloor) "subindo" else "descendo"
    }
    return "Elevador • ${ElevatorLayout.floorLabel(shownFloor)} • $state"
  }

  private fun showToast(message: String) {
    toastText = message
    toastTimer = 3.2f
  }

  private fun pushHudNow() {
    synchronized(stateLock) {
      _hudState.value = buildHudSnapshot()
    }
  }

  private fun buildHudSnapshot(): HudSnapshot {
    val activeVehicle = player.vehicleId?.let { vid -> vehicles.firstOrNull { it.id == vid } }
    val markers = ArrayList<MinimapMarker>()
    markers += MinimapMarker(world.monumentCenter.x, world.monumentCenter.z, MarkerKind.MONUMENT)
    for (center in world.cityCenters) {
      markers += MinimapMarker(center.x, center.z, MarkerKind.CITY)
    }
    for (shop in world.shops) {
      // 2.6: predios entraveis genericos so marcam perto (sem poluir o mapa)
      if (shop.id.startsWith("shop_predio_")) {
        val dx = shop.doorPosition.x - player.position.x
        val dz = shop.doorPosition.z - player.position.z
        if (dx * dx + dz * dz > 70f * 70f) continue
      }
      val kind = when (shop.category) {
        ShopCategory.CARS -> MarkerKind.DEALERSHIP
        ShopCategory.HOUSES -> MarkerKind.HOUSE
        else -> MarkerKind.SHOP
      }
      markers += MinimapMarker(shop.doorPosition.x, shop.doorPosition.z, kind)
    }
    for (house in world.houses) {
      val kind = if (house.id == player.ownedHouseId) MarkerKind.HOME else MarkerKind.HOUSE
      markers += MinimapMarker(house.door.x, house.door.z, kind)
    }
    for (v in vehicles) {
      if (player.vehicleId != v.id) {
        markers += MinimapMarker(v.position.x, v.position.z, MarkerKind.VEHICLE)
      }
    }
    for (npc in npcs) {
      if (npc.role == NpcRole.PEDESTRIAN || npc.role == NpcRole.HOSTILE) {
        markers += MinimapMarker(npc.position.x, npc.position.z, MarkerKind.NPC)
      }
    }
    for (rp in remotePlayers.values) {
      markers += MinimapMarker(rp.position.x, rp.position.z, MarkerKind.REMOTE_PLAYER)
    }

    return HudSnapshot(
      playerName = playerUsername,
      cash = player.cash,
      health = player.health,
      hunger = player.hunger,
      posture = player.posture,
      isSprinting = player.isSprinting,
      isCrouching = player.isCrouching,
      isProne = player.isProne,
      isInVehicle = activeVehicle != null,
      isPassenger = activeVehicle != null && player.vehicleSeat >= 1,
      vehicleSeat = if (activeVehicle != null) player.vehicleSeat else -1,
      vehicleSeatCount = activeVehicle?.let { VehicleSeats.seatCount(it.kind) } ?: 0,
      vehiclePassengerCount = activeVehicle?.let { passengerCountLocked(it.id) } ?: 0,
      vehicleName = if (activeVehicle != null && player.vehicleSeat >= 1) {
        "${activeVehicle.displayName} • passageiro"
      } else {
        activeVehicle?.displayName ?: ""
      },
      vehicleSpeedKmh = activeVehicle?.let { (abs(it.speed) * 3.6f).toInt() } ?: 0,
      contextualAction = computeContextualAction(),
      currentAreaName = detectCurrentArea(),
      playerX = player.position.x,
      playerZ = player.position.z,
      playerYawDeg = player.yawDeg,
      cameraYawDeg = cameraYawDeg,
      minimapShops = markers.filter {
        it.kind == MarkerKind.SHOP || it.kind == MarkerKind.MONUMENT ||
          it.kind == MarkerKind.CITY || it.kind == MarkerKind.HOUSE ||
          it.kind == MarkerKind.HOME || it.kind == MarkerKind.DEALERSHIP
      },
      minimapVehicles = markers.filter { it.kind == MarkerKind.VEHICLE },
      minimapNpcs = markers.filter { it.kind == MarkerKind.NPC },
      minimapRemotePlayers = markers.filter { it.kind == MarkerKind.REMOTE_PLAYER },
      inventory = inventory.toList(),
      graphicsPreset = graphicsPreset,
      graphicsAuto = graphicsAuto,
      motionBlurEnabled = motionBlurEnabled,
      motionBlurIntensity = motionBlurIntensity,
      fps = measuredFps,
      toastMessage = toastText,
      multiplayerStatus = multiplayerStatus,
      multiplayerStatusDetail = multiplayerStatusDetail,
      multiplayerPingMs = multiplayerPingMs,
      onlineCount = onlineCount,
      roomCode = roomCode,
      currentRoom = currentRoom,
      remotePlayers = remotePlayers.values.toList(),
      chatMessages = chatMessages.toList(),
      elevatorLabel = elevatorHudLabel(),
      elevatorPanelOpen = elevatorPanelOpen,
      elevatorFloor = elevator.floor,
      isSwimming = isSwimmingState,
      weaponName = player.weapon.displayName,
      ammo = player.ammo,
      hasWeapon = player.weapon != WeaponKind.NONE,
      bankBalance = player.bankBalance,
      outfitId = player.outfitId,
      ownedHouseName = world.houses.firstOrNull { it.id == player.ownedHouseId }?.name,
      vehicleFuel = activeVehicle?.fuel ?: 100f,
      vehicleNitro = activeVehicle?.nitro ?: 100f,
      vehicleDamage = activeVehicle?.damage ?: 0f,
      isSportsCar = player.vehicleSeat == 0 &&
        (activeVehicle?.let { isSportsKind(it.kind) } ?: false),
      voiceMicOn = voiceManager.uiState().micOn,
      voiceNearbyCount = voiceManager.uiState().nearbyCount,
      voiceConnectedCount = voiceManager.uiState().connectedCount,
      voiceUnavailable = voiceManager.uiState().unavailable,
    )
  }
}
