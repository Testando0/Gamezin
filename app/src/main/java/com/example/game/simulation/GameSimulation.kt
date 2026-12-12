package com.example.game.simulation

import com.example.engine.graphics.GraphicsPreset
import com.example.engine.math.Vec3
import com.example.engine.math.clamp
import com.example.engine.math.lerp
import com.example.engine.math.lerpAngleDeg
import com.example.engine.math.lerpVec3
import com.example.engine.math.wrapAngleDeg
import com.example.game.audio.SoundEffectsEngine
import com.example.game.model.ContextualAction
import com.example.game.model.HudSnapshot
import com.example.game.model.InventoryItem
import com.example.game.model.MarkerKind
import com.example.game.model.MinimapMarker
import com.example.game.model.NpcMood
import com.example.game.model.NpcRole
import com.example.game.model.NpcState
import com.example.game.model.PlayerPosture
import com.example.game.model.PlayerState
import com.example.game.model.ProjectedNametag
import com.example.game.model.RemotePlayerState
import com.example.game.model.ShopDefinition
import com.example.game.model.TracerEffect
import com.example.game.model.ShopItem
import com.example.game.model.VehicleState
import com.example.game.multiplayer.ChatMessage
import com.example.game.multiplayer.GhostCityWebSocketClient
import com.example.game.multiplayer.LocalGhostCityWsServer
import com.example.game.multiplayer.MultiplayerStatus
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
  data class RenderFrame(
    val player: PlayerState,
    val vehicles: List<VehicleState>,
    val npcs: List<NpcState>,
    val remotePlayers: List<RemotePlayerState>,
    val tracers: List<TracerEffect>,
    val cameraPos: Vec3,
    val cameraTarget: Vec3,
    val graphicsPreset: GraphicsPreset,
    val elapsedTime: Float,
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
  private var measuredFps = 60
  private var elapsedTime = 0f
  private var isPaused = false

  // Camera orbital spring-arm state
  private var cameraYawDeg = 0f
  private var cameraPitchDeg = 16f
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
  private var toastText: String? = null
  private var toastTimer = 0f
  private var hudPushAccum = 0f

  // Multiplayer WebSocket state
  private var multiplayerStatus = MultiplayerStatus.DISCONNECTED
  private var multiplayerStatusDetail: String? = null
  private var multiplayerPingMs = 0
  private var onlineCount = 1
  private var currentRoom = "REDLAND-1"
  private var hostLanUrl: String? = null
  private var wsServer: LocalGhostCityWsServer? = null
  private val netExecutor = Executors.newSingleThreadExecutor()

  private var stateSendAccum = 0f
  private var heartbeatAccum = 0f
  private var pingAccum = 0f
  private var lastSentPos = Vec3(0f, 0f, 15.5f)
  private var lastSentYaw = 180f
  private var lastSentPosture = PlayerPosture.IDLE
  private var lastSentInVehicle = false

  private val wsClient = GhostCityWebSocketClient(
    object : GhostCityWebSocketClient.Listener {
      override fun onStatusChanged(status: MultiplayerStatus, detail: String?) {
        synchronized(stateLock) {
          multiplayerStatus = status
          multiplayerStatusDetail = detail
          if (status == MultiplayerStatus.DISCONNECTED || status == MultiplayerStatus.ERROR) {
            remotePlayers.clear()
            multiplayerPingMs = 0
            onlineCount = 1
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
      ) {
        synchronized(stateLock) {
          val existing = remotePlayers[playerId]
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
              vehicleColorRgb = vehicleColorRgb,
              shirtColorRgb = shirtColorRgb,
            )
          }
          onlineCount = max(onlineCount, remotePlayers.size + 1)
        }
      }

      override fun onRemoteLeave(playerId: String) {
        synchronized(stateLock) {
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
        var playAudio = false
        synchronized(stateLock) {
          if (player.position.xzDistanceTo(pos) < 38f) {
            playAudio = true
            scareNpcsAround(pos, 15f)
          }
        }
        if (playAudio) {
          sfx.playCarHorn()
        }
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
        )
      }
    }
    pushHudNow()
    return finalName
  }

  fun hostLocalMultiplayer(
    room: String = "REDLAND-1",
    port: Int = LocalGhostCityWsServer.DEFAULT_PORT,
  ) {
    val cleanRoom = room.trim().ifBlank { "REDLAND-1" }.take(20)
    synchronized(stateLock) {
      multiplayerStatus = MultiplayerStatus.CONNECTING
      multiplayerStatusDetail = "Iniciando servidor WebSocket..."
      currentRoom = cleanRoom
    }
    pushHudNow()

    netExecutor.execute {
      wsClient.disconnect()
      wsServer?.stop()
      val server = LocalGhostCityWsServer(port)
      val started = server.start()
      if (!started) {
        synchronized(stateLock) {
          multiplayerStatus = MultiplayerStatus.ERROR
          multiplayerStatusDetail = "Não foi possível abrir porta WebSocket $port"
          hostLanUrl = null
        }
        pushHudNow()
        return@execute
      }
      wsServer = server
      val actualPort = server.boundPort
      val lanIp = LocalGhostCityWsServer.getLocalLanIpv4()
      val lanUrl = "ws://$lanIp:$actualPort"
      val localUrl = "ws://127.0.0.1:$actualPort"

      val uname: String
      val shirt: FloatArray
      synchronized(stateLock) {
        hostLanUrl = lanUrl
        uname = playerUsername
        shirt = localShirtColor
      }
      wsClient.connect(localUrl, localPlayerId, uname, cleanRoom, shirt)
      pushHudNow()
    }
  }

  fun joinMultiplayer(url: String, room: String = "REDLAND-1") {
    val cleanRoom = room.trim().ifBlank { "REDLAND-1" }.take(20)
    val cleanUrl = url.trim()
    netExecutor.execute {
      wsServer?.stop()
      wsServer = null
      val uname: String
      val shirt: FloatArray
      synchronized(stateLock) {
        hostLanUrl = null
        currentRoom = cleanRoom
        uname = playerUsername
        shirt = localShirtColor
      }
      wsClient.connect(cleanUrl, localPlayerId, uname, cleanRoom, shirt)
      pushHudNow()
    }
  }

  fun disconnectMultiplayer() {
    netExecutor.execute {
      wsClient.disconnect()
      wsServer?.stop()
      wsServer = null
      synchronized(stateLock) {
        hostLanUrl = null
        remotePlayers.clear()
        multiplayerStatus = MultiplayerStatus.DISCONNECTED
        multiplayerStatusDetail = null
        multiplayerPingMs = 0
        onlineCount = 1
      }
      pushHudNow()
    }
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

  fun initDefaultPresetIfNeeded(totalRamMb: Long) {
    if (hasInitializedPreset) return
    hasInitializedPreset = true
    if (totalRamMb in 1..4600) {
      synchronized(stateLock) {
        graphicsPreset = GraphicsPreset.LEVE
      }
      pushHudNow()
    }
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

  fun orbitCamera(deltaX: Float, deltaY: Float) {
    synchronized(stateLock) {
      cameraYawDeg = wrapAngleDeg(cameraYawDeg - deltaX * 0.24f)
      cameraPitchDeg = clamp(cameraPitchDeg + deltaY * 0.18f, -8f, 58f)
    }
  }

  fun setGraphicsPreset(preset: GraphicsPreset) {
    synchronized(stateLock) {
      graphicsPreset = preset
      hasInitializedPreset = true
      showToast("Perfil gráfico alterado: ${preset.title}")
    }
    pushHudNow()
  }

  fun updateMeasuredFps(fps: Int) {
    measuredFps = fps
  }

  fun closeShop() {
    _activeShop.value = null
  }

  fun triggerContextualAction() {
    synchronized(stateLock) {
      val action = computeContextualAction()
      when (action) {
        is ContextualAction.ExitVehicle -> exitVehicleLocked()
        is ContextualAction.EnterVehicle -> enterVehicleLocked(action.vehicleId)
        is ContextualAction.StandUpFromBench -> standUpFromBenchLocked()
        is ContextualAction.SitOnBench -> sitOnBenchLocked(action.benchId)
        is ContextualAction.TalkShopClerk -> {
          val shop = world.shops.firstOrNull { it.id == action.shopId }
          if (shop != null) {
            _activeShop.value = shop
          }
        }
        ContextualAction.None -> Unit
      }
    }
    pushHudNow()
  }

  fun buyShopItem(item: ShopItem, consumeImmediately: Boolean) {
    synchronized(stateLock) {
      if (player.cash < item.price) {
        showToast("Saldo insuficiente! Precisa de R$ ${item.price}.")
        return
      }
      player = player.copy(cash = player.cash - item.price)
      sfx.playCashPurchase()

      if (consumeImmediately) {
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

  fun consumeFromInventory(itemId: String) {
    synchronized(stateLock) {
      val idx = inventory.indexOfFirst { it.item.id == itemId }
      if (idx < 0) return
      val entry = inventory[idx]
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
      if (!isPaused && _activeShop.value == null) {
        elapsedTime += dt
        if (toastTimer > 0f) {
          toastTimer -= dt
          if (toastTimer <= 0f) toastText = null
        }

        updatePlayer(dt)
        updateVehicles(dt)
        updateNpcs(dt)
        updateTracers(dt)
        updateHungerAndHealth(dt)
      }

      updateRemotePlayers(dt)
      updateMultiplayerNetwork(dt)
      updateCamera(dt)

      hudPushAccum += dt
      if (hudPushAccum >= 0.12f) {
        hudPushAccum = 0f
        _hudState.value = buildHudSnapshot()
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
        elapsedTime = elapsedTime,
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
    }
  }

  private fun updateMultiplayerNetwork(dt: Float) {
    if (!wsClient.isConnected()) return

    stateSendAccum += dt
    heartbeatAccum += dt
    pingAccum += dt

    val inVehicle = player.vehicleId != null
    val moved = player.position.xzDistanceTo(lastSentPos) > 0.04f ||
      abs(player.yawDeg - lastSentYaw) > 1.5f ||
      player.posture != lastSentPosture ||
      inVehicle != lastSentInVehicle

    if ((moved && stateSendAccum >= 0.066f) || heartbeatAccum >= 0.9f) {
      stateSendAccum = 0f
      heartbeatAccum = 0f
      lastSentPos = player.position
      lastSentYaw = player.yawDeg
      lastSentPosture = player.posture
      lastSentInVehicle = inVehicle

      val activeCar = player.vehicleId?.let { vid -> vehicles.firstOrNull { it.id == vid } }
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
        )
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
    val activeVehicleId = player.vehicleId
    if (activeVehicleId != null) {
      val v = vehicles.firstOrNull { it.id == activeVehicleId }
      if (v != null) {
        player = player.copy(
          position = v.position,
          yawDeg = v.yawDeg,
          posture = PlayerPosture.DRIVING,
          animTime = player.animTime + dt,
        )
      }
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

    val sprinting = sprintHeld && inputMag > 0.25f && !player.isCrouching && !player.isProne && player.hunger > 3f
    val maxSpeed = when {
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
    if (jumpQueued && grounded && !player.isProne) {
      vy = 6.8f
      grounded = false
      sfx.playJump()
    }
    jumpQueued = false

    vy -= 18.5f * dt
    var nextX = player.position.x + vx * dt
    var nextY = player.position.y + vy * dt
    var nextZ = player.position.z + vz * dt

    val groundY = getGroundHeight(nextX, nextZ)
    if (nextY <= groundY) {
      nextY = groundY
      vy = 0f
      grounded = true
    }

    // World bounds clamp (-58..58)
    nextX = clamp(nextX, -58f, 58f)
    nextZ = clamp(nextZ, -58f, 58f)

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
      isSprinting = sprinting,
      eatingTimer = eatTimer,
      animTime = player.animTime + dt,
    )
  }

  private fun updateVehicles(dt: Float) {
    val hornNow = hornQueued
    hornQueued = false
    if (hornNow && player.vehicleId != null) {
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
        if (gasHeld) {
          speed += 13.5f * dt
        } else if (brakeHeld) {
          speed -= if (speed > 0.5f) 20f * dt else 9.5f * dt
        } else {
          // Rolling drag
          speed *= (1f - 1.4f * dt).coerceAtLeast(0f)
          if (abs(speed) < 0.08f) speed = 0f
        }

        if (handbrakeHeld) {
          speed *= (1f - 4.2f * dt).coerceAtLeast(0f)
        }
        speed = clamp(speed, -10f, 27f) // Max ~97 km/h

        // Turn rate proportional to speed & steering angle
        val speedFactor = (abs(speed) / 8f).coerceIn(0f, 1.15f)
        val turnDirection = if (speed >= -0.05f) 1f else -1f
        val yawRate = (steerAngle / 30f) * 112f * speedFactor * turnDirection * (if (handbrakeHeld) 1.35f else 1f)
        val nextYaw = wrapAngleDeg(v.yawDeg + yawRate * dt)

        val rad = nextYaw * (PI.toFloat() / 180f)
        val fwdX = sin(rad)
        val fwdZ = cos(rad)

        var nextX = clamp(v.position.x + fwdX * speed * dt, -56f, 56f)
        var nextZ = clamp(v.position.z + fwdZ * speed * dt, -56f, 56f)

        // Building / monument collision bounce
        for (box in world.solidColliders) {
          val resolved = box.resolveCircleXZ(nextX, nextZ, 1.55f, 0f, 1.6f)
          if (resolved != null) {
            nextX = resolved.x
            nextZ = resolved.y
            speed *= -0.32f
          }
        }

        // Dynamic suspension pitch & body roll
        val targetPitch = if (gasHeld) -2.4f else if (brakeHeld || handbrakeHeld) 3.2f else 0f
        val targetRoll = (steerAngle / 30f) * (speed / 20f) * 4.5f

        v = v.copy(
          position = Vec3(nextX, 0f, nextZ),
          yawDeg = nextYaw,
          speed = speed,
          steerAngleDeg = steerAngle,
          wheelSpinDeg = (v.wheelSpinDeg + speed * 110f * dt) % 360f,
          pitchDeg = lerp(v.pitchDeg, targetPitch, dt * 8f),
          rollDeg = lerp(v.rollDeg, targetRoll, dt * 8f),
          hornTimer = if (hornNow) 0.6f else max(0f, v.hornTimer - dt),
        )

        if (hornNow) {
          scareNpcsAround(v.position, 16f)
          if (wsClient.isConnected()) {
            val hornPos = v.position
            netExecutor.execute { wsClient.sendHorn(hornPos) }
          }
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

        v = v.copy(
          position = Vec3(v.position.x + sin(rad) * speed * dt, 0f, v.position.z + cos(rad) * speed * dt),
          yawDeg = yaw,
          speed = speed,
          wheelSpinDeg = (v.wheelSpinDeg + speed * 110f * dt) % 360f,
          currentWaypointIdx = wpIdx,
        )
      } else {
        // Parked car deceleration
        val speed = v.speed * (1f - 2.5f * dt).coerceAtLeast(0f)
        val rad = v.yawDeg * (PI.toFloat() / 180f)
        v = v.copy(
          position = Vec3(v.position.x + sin(rad) * speed * dt, 0f, v.position.z + cos(rad) * speed * dt),
          speed = if (abs(speed) < 0.05f) 0f else speed,
          pitchDeg = lerp(v.pitchDeg, 0f, dt * 6f),
          rollDeg = lerp(v.rollDeg, 0f, dt * 6f),
        )
      }

      vehicles[i] = v
    }
  }

  private fun scareNpcsAround(origin: Vec3, radius: Float) {
    for (i in npcs.indices) {
      val npc = npcs[i]
      if (npc.role == NpcRole.CLERK || npc.role == NpcRole.HOSTILE || npc.mood == NpcMood.RAGDOLL) continue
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

      if (npc.role == NpcRole.HOSTILE && npc.mood != NpcMood.RAGDOLL) {
        npcs[i] = updateHostileNpc(i, npc, dt)
        continue
      }

      // Check high-speed vehicle collision -> Atropelamento / Ragdoll!
      if (npc.mood != NpcMood.RAGDOLL) {
        for (v in vehicles) {
          val vSpeed = abs(v.speed)
          if (vSpeed > 4.8f && npc.position.xzDistanceTo(v.position) < 2.15f) {
            val vRad = v.yawDeg * (PI.toFloat() / 180f)
            val impactDirX = sin(vRad) + (npc.position.x - v.position.x) * 0.4f
            val impactDirZ = cos(vRad) + (npc.position.z - v.position.z) * 0.4f
            val norm = sqrt(impactDirX * impactDirX + impactDirZ * impactDirZ).coerceAtLeast(0.1f)
            val launchSpeed = (vSpeed * 0.85f).coerceIn(5f, 15f)

            npc = npc.copy(
              mood = NpcMood.RAGDOLL,
              ragdollTimer = 4.5f,
              health = max(0f, npc.health - (vSpeed * 3.2f)),
              velocity = Vec3((impactDirX / norm) * launchSpeed, clamp(vSpeed * 0.42f, 3.2f, 7.5f), (impactDirZ / norm) * launchSpeed),
              ragdollSpinX = 25f,
              ragdollSpinZ = 35f,
            )
            sfx.playImpactHit()
            if (v.isOccupiedByPlayer) {
              showToast("Atropelamento! (${(vSpeed * 3.6f).toInt()} km/h)")
            }
            break
          }
        }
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
          nx = clamp(nx, -54f, 54f)
          nz = clamp(nz, -54f, 54f)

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
          var nx = clamp(npc.position.x + npc.velocity.x * dt, -52f, 52f)
          var ny = npc.position.y + nextVy * dt
          var nz = clamp(npc.position.z + npc.velocity.z * dt, -52f, 52f)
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

  /**
   * Sexta Feira: revoltada e armada. Persegue e atira nos outros NPCs
   * nomeados e em jogadores, MENOS em quem se chama Redzin. Atendentes
   * das lojas sao poupados para as lojas continuarem funcionando.
   */
  private fun updateHostileNpc(index: Int, npc: NpcState, dt: Float): NpcState {
    var targetPos: Vec3? = null
    var targetNpcIndex = -1
    var targetIsLocalPlayer = false
    var bestDist = Float.MAX_VALUE

    for (j in npcs.indices) {
      if (j == index) continue
      val other = npcs[j]
      if (other.role != NpcRole.PEDESTRIAN || other.mood == NpcMood.RAGDOLL) continue
      val d = npc.position.xzDistanceTo(other.position)
      if (d < bestDist) {
        bestDist = d
        targetPos = other.position
        targetNpcIndex = j
        targetIsLocalPlayer = false
      }
    }
    if (!playerUsername.equals("Redzin", ignoreCase = true) && player.vehicleId == null) {
      val d = npc.position.xzDistanceTo(player.position)
      if (d < bestDist) {
        bestDist = d
        targetPos = player.position
        targetNpcIndex = -1
        targetIsLocalPlayer = true
      }
    }
    for (rp in remotePlayers.values) {
      if (rp.username.equals("Redzin", ignoreCase = true) || rp.isInVehicle) continue
      val d = npc.position.xzDistanceTo(rp.position)
      if (d < bestDist) {
        bestDist = d
        targetPos = rp.position
        targetNpcIndex = -1
        targetIsLocalPlayer = false
      }
    }

    val target = targetPos ?: return npc.copy(animTime = npc.animTime + dt)
    val dx = target.x - npc.position.x
    val dz = target.z - npc.position.z
    val dist = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
    val yaw = lerpAngleDeg(npc.yawDeg, atan2(dx, dz) * (180f / PI.toFloat()), dt * 10f)

    var nx = npc.position.x
    var nz = npc.position.z
    var vx = 0f
    var vz = 0f
    if (dist > 8f) {
      val chaseSpeed = 3.6f
      vx = (dx / dist) * chaseSpeed
      vz = (dz / dist) * chaseSpeed
      nx = clamp(nx + vx * dt, -52f, 52f)
      nz = clamp(nz + vz * dt, -52f, 52f)
      for (box in world.solidColliders) {
        val res = box.resolveCircleXZ(nx, nz, 0.35f, 0f, 1.7f)
        if (res != null) { nx = res.x; nz = res.y }
      }
    }

    var cooldown = npc.attackCooldown - dt
    if (dist <= 14f && cooldown <= 0f) {
      cooldown = 0.85f
      val from = Vec3(nx + (dx / dist) * 0.55f, npc.position.y + 1.35f, nz + (dz / dist) * 0.55f)
      val to = Vec3(target.x, target.y + 1.15f, target.z)
      tracers.add(TracerEffect(from = from, to = to, timer = 0.12f))
      sfx.playImpactHit()
      if (targetNpcIndex >= 0) {
        val victim = npcs[targetNpcIndex]
        val newHealth = victim.health - 34f
        npcs[targetNpcIndex] = if (newHealth <= 0f) {
          showToast("Sexta Feira derrubou ${victim.name}!")
          victim.copy(
            health = 0f,
            mood = NpcMood.RAGDOLL,
            ragdollTimer = 5f,
            velocity = Vec3((dx / dist) * 4f, 3.5f, (dz / dist) * 4f),
            ragdollSpinX = 30f,
            ragdollSpinZ = 40f,
          )
        } else {
          victim.copy(
            health = newHealth,
            mood = NpcMood.SCARED,
            scareTimer = 2.2f,
            velocity = Vec3((dx / dist) * 5.2f, 1.6f, (dz / dist) * 5.2f),
          )
        }
      } else if (targetIsLocalPlayer) {
        player = player.copy(health = max(0f, player.health - 9f))
        showToast("Sexta Feira esta atirando em voce!")
      }
    }

    return npc.copy(
      position = Vec3(nx, getGroundHeight(nx, nz), nz),
      velocity = Vec3(vx, 0f, vz),
      yawDeg = yaw,
      attackCooldown = cooldown,
      animTime = npc.animTime + dt,
    )
  }

  private fun updateHungerAndHealth(dt: Float) {
    val decayRate = when (player.posture) {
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
        player = player.copy(
          position = Vec3(0f, 0f, 15.5f),
          velocity = Vec3.ZERO,
          health = 100f,
          hunger = 65f,
          vehicleId = null,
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
    val isDriving = player.vehicleId != null
    val isSitting = player.benchId != null
    val focusHeight = when {
      isDriving -> 1.45f
      isSitting -> 1.15f
      player.isProne -> 0.50f
      player.isCrouching -> 1.05f
      else -> 1.45f
    }
    val desiredTarget = Vec3(player.position.x, player.position.y + focusHeight, player.position.z)
    val desiredArmDist = when {
      isDriving -> 6.8f
      isSitting -> 4.3f
      else -> 4.9f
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

    val desiredPos = desiredTarget + dir * clippedDist
    val safeY = max(desiredPos.y, 0.55f)
    val clampedPos = Vec3(desiredPos.x, safeY, desiredPos.z)

    val followSpeed = clamp(dt * 12f, 0.05f, 1f)
    smoothCamTarget = lerpVec3(smoothCamTarget, desiredTarget, followSpeed)
    smoothCamPos = lerpVec3(smoothCamPos, clampedPos, followSpeed)
  }

  private fun enterVehicleLocked(vehicleId: String) {
    val idx = vehicles.indexOfFirst { it.id == vehicleId }
    if (idx < 0) return
    val v = vehicles[idx].copy(isOccupiedByPlayer = true, isTraffic = false)
    vehicles[idx] = v
    player = player.copy(
      vehicleId = v.id,
      benchId = null,
      isCrouching = false,
      isProne = false,
      isSprinting = false,
      posture = PlayerPosture.DRIVING,
    )
    showToast("Entrou em ${v.displayName}")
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
      var exitX = clamp(bench.center.x + sin(rad) * 1.48f, -56f, 56f)
      var exitZ = clamp(bench.center.z + cos(rad) * 1.48f, -56f, 56f)
      val groundY = getGroundHeight(exitX, exitZ)
      for (box in world.solidColliders) {
        val resolved = box.resolveCircleXZ(exitX, exitZ, 0.44f, groundY, groundY + 1.75f)
        if (resolved != null) {
          exitX = resolved.x
          exitZ = resolved.y
        }
      }
      player = player.copy(
        position = Vec3(exitX, getGroundHeight(exitX, exitZ), exitZ),
        velocity = Vec3.ZERO,
        benchId = null,
        posture = PlayerPosture.IDLE,
      )
    } else {
      player = player.copy(benchId = null, posture = PlayerPosture.IDLE, velocity = Vec3.ZERO)
    }
  }

  private fun exitVehicleLocked() {
    val activeId = player.vehicleId ?: return
    val idx = vehicles.indexOfFirst { it.id == activeId }
    if (idx >= 0) {
      val v = vehicles[idx]
      vehicles[idx] = v.copy(isOccupiedByPlayer = false)
      val rad = v.yawDeg * (PI.toFloat() / 180f)
      // Step out on driver's left side
      val exitX = clamp(v.position.x - cos(rad) * 2.1f, -56f, 56f)
      val exitZ = clamp(v.position.z + sin(rad) * 2.1f, -56f, 56f)
      player = player.copy(
        position = Vec3(exitX, getGroundHeight(exitX, exitZ), exitZ),
        velocity = Vec3.ZERO,
        vehicleId = null,
        posture = PlayerPosture.IDLE,
      )
    } else {
      player = player.copy(vehicleId = null, posture = PlayerPosture.IDLE)
    }
  }

  private fun computeContextualAction(): ContextualAction {
    if (player.vehicleId != null) {
      return ContextualAction.ExitVehicle(player.vehicleId!!)
    }
    if (player.benchId != null) {
      return ContextualAction.StandUpFromBench(player.benchId!!)
    }

    // Check proximity to shop clerks (behind counter, within 4.4m)
    for (shop in world.shops) {
      val dist = player.position.xzDistanceTo(shop.clerkPosition)
      if (dist <= 4.4f) {
        return ContextualAction.TalkShopClerk(shop.id, shop.name, shop.clerkName)
      }
    }

    // Check proximity to nearest vehicle door (within 3.5m)
    var nearestVehicle: VehicleState? = null
    var bestDist = 3.5f
    for (v in vehicles) {
      val d = player.position.xzDistanceTo(v.position)
      if (d < bestDist) {
        bestDist = d
        nearestVehicle = v
      }
    }
    if (nearestVehicle != null) {
      return ContextualAction.EnterVehicle(nearestVehicle.id, nearestVehicle.displayName)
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
    for (shop in world.shops) {
      if (shop.interiorBounds.containsXZ(player.position.x, player.position.z)) {
        return shop.name
      }
    }
    val ax = abs(player.position.x)
    val az = abs(player.position.z)
    val px = player.position.x
    val pz = player.position.z
    return when {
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
    for (shop in world.shops) {
      markers += MinimapMarker(shop.doorPosition.x, shop.doorPosition.z, MarkerKind.SHOP)
    }
    for (v in vehicles) {
      if (!v.isOccupiedByPlayer) {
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
      vehicleName = activeVehicle?.displayName ?: "",
      vehicleSpeedKmh = activeVehicle?.let { (abs(it.speed) * 3.6f).toInt() } ?: 0,
      contextualAction = computeContextualAction(),
      currentAreaName = detectCurrentArea(),
      playerX = player.position.x,
      playerZ = player.position.z,
      playerYawDeg = player.yawDeg,
      cameraYawDeg = cameraYawDeg,
      minimapShops = markers.filter { it.kind == MarkerKind.SHOP || it.kind == MarkerKind.MONUMENT },
      minimapVehicles = markers.filter { it.kind == MarkerKind.VEHICLE },
      minimapNpcs = markers.filter { it.kind == MarkerKind.NPC },
      minimapRemotePlayers = markers.filter { it.kind == MarkerKind.REMOTE_PLAYER },
      inventory = inventory.toList(),
      graphicsPreset = graphicsPreset,
      fps = measuredFps,
      toastMessage = toastText,
      multiplayerStatus = multiplayerStatus,
      multiplayerStatusDetail = multiplayerStatusDetail,
      multiplayerPingMs = multiplayerPingMs,
      onlineCount = onlineCount,
      hostLanUrl = hostLanUrl,
      currentRoom = currentRoom,
      remotePlayers = remotePlayers.values.toList(),
      chatMessages = chatMessages.toList(),
    )
  }
}
