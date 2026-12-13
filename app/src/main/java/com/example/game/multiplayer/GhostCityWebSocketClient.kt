package com.example.game.multiplayer

import com.example.engine.math.Vec3
import com.example.game.model.PlayerPosture
import com.example.game.model.VehicleKind
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class MultiplayerStatus {
  DISCONNECTED,
  CONNECTING,
  CONNECTED,
  ERROR,
}

data class ChatMessage(
  val id: String,
  val senderName: String,
  val text: String,
  val isSystem: Boolean = false,
)

class GhostCityWebSocketClient(
  private val listener: Listener,
) {
  interface Listener {
    fun onStatusChanged(status: MultiplayerStatus, detail: String?)
    fun onRemoteState(
      playerId: String,
      username: String,
      pos: Vec3,
      yawDeg: Float,
      posture: PlayerPosture,
      isInVehicle: Boolean,
      vehicleColorRgb: FloatArray,
      shirtColorRgb: FloatArray,
      // 2.6: carro/banco reivindicado (null/-1 = a pe ou cliente antigo)
      vehicleId: String?,
      vehicleSeat: Int,
      vehicleKind: VehicleKind?,
      vehicleSpeed: Float,
    )
    fun onRemoteLeave(playerId: String)
    fun onRemoteHorn(pos: Vec3)
    fun onChatMessage(senderId: String, username: String, message: String)
    fun onMetricsUpdated(pingMs: Int, onlineCount: Int)
    fun onRoomReady(roomCode: String, created: Boolean)
    /** Servidor recusou o banco (outro jogador ja estava nele) — 2.6. */
    fun onSeatDenied(vehicleId: String, seat: Int) = Unit
    /** Sinalizacao WebRTC (voice_offer/answer/ice/join/leave) de um peer da sala. */
    fun onVoiceSignal(fromPeerId: String, type: String, payload: JSONObject) = Unit
  }

  private val client = OkHttpClient.Builder()
    .connectTimeout(60, TimeUnit.SECONDS) // servidor gratuito pode demorar a acordar
    .readTimeout(0, TimeUnit.MILLISECONDS)
    .pingInterval(15, TimeUnit.SECONDS)
    .build()

  private var webSocket: WebSocket? = null
  @Volatile private var connected = false
  @Volatile private var currentPlayerId = ""
  @Volatile private var currentUsername = "RedPlayer"
  @Volatile private var currentRoom = ""
  @Volatile private var pendingCreate = false
  @Volatile private var pendingCode = ""

  /**
   * Conecta no servidor online fixo do REDGOV. O jogador nunca ve link:
   * ou cria uma sala (servidor gera o codigo de 6 digitos) ou entra
   * digitando o codigo que um amigo passou.
   */
  fun connectOnline(create: Boolean, code: String, playerId: String, username: String, shirtColor: FloatArray) {
    disconnect()
    currentPlayerId = playerId
    currentUsername = username
    pendingCreate = create
    pendingCode = code.trim()
    currentRoom = if (create) "" else pendingCode

    listener.onStatusChanged(
      MultiplayerStatus.CONNECTING,
      if (create) "Criando sala online... (o servidor pode demorar a acordar)"
      else "Entrando na sala $pendingCode... (o servidor pode demorar a acordar)",
    )
    val request = Request.Builder().url(ONLINE_SERVER_URL).build()
    webSocket = client.newWebSocket(
      request,
      object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          val msg = JSONObject()
            .put("type", if (pendingCreate) "create_room" else "join_room")
            .put("id", currentPlayerId)
            .put("username", currentUsername)
            .put("shirt", JSONArray(listOf(shirtColor[0], shirtColor[1], shirtColor[2])))
          if (!pendingCreate) msg.put("room", pendingCode)
          webSocket.send(msg.toString())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
          parseMessage(text)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          connected = false
          listener.onStatusChanged(MultiplayerStatus.ERROR, "Nao foi possivel conectar. Tente de novo.")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          val wasConnected = connected
          connected = false
          if (wasConnected) listener.onStatusChanged(MultiplayerStatus.DISCONNECTED, null)
        }
      },
    )
  }

  fun disconnect() {
    connected = false
    try {
      webSocket?.close(1000, "Desconectado")
    } catch (_: Exception) {
    }
    webSocket = null
    listener.onStatusChanged(MultiplayerStatus.DISCONNECTED, null)
  }

  fun isConnected(): Boolean = connected

  fun updateUsername(username: String) {
    currentUsername = username
  }

  fun sendPlayerState(
    pos: Vec3,
    yawDeg: Float,
    posture: PlayerPosture,
    isInVehicle: Boolean,
    vehicleColor: FloatArray,
    shirtColor: FloatArray,
    // 2.6 (aditivo, clientes antigos ignoram): carro + banco + tipo + veloc.
    vehicleId: String? = null,
    vehicleSeat: Int = -1,
    vehicleKind: VehicleKind? = null,
    vehicleSpeed: Float = 0f,
  ) {
    val ws = webSocket ?: return
    if (!connected) return
    val json = JSONObject()
      .put("type", "state")
      .put("id", currentPlayerId)
      .put("u", currentUsername)
      .put("x", pos.x.toDouble())
      .put("y", pos.y.toDouble())
      .put("z", pos.z.toDouble())
      .put("yaw", yawDeg.toDouble())
      .put("posture", posture.name)
      .put("inCar", isInVehicle)
      .put("carCol", JSONArray(listOf(vehicleColor[0], vehicleColor[1], vehicleColor[2])))
      .put("shirt", JSONArray(listOf(shirtColor[0], shirtColor[1], shirtColor[2])))
      .put("veh", vehicleId ?: "")
      .put("seat", if (isInVehicle) vehicleSeat else -1)
      .put("vehKind", vehicleKind?.name ?: "")
      .put("spd", vehicleSpeed.toDouble())
      .toString()
    ws.send(json)
  }

  fun sendChat(message: String) {
    val ws = webSocket ?: return
    if (!connected || message.isBlank()) return
    val json = JSONObject()
      .put("type", "chat")
      .put("id", currentPlayerId)
      .put("username", currentUsername)
      .put("msg", message.trim().take(120))
      .toString()
    ws.send(json)
  }

  fun sendHorn(pos: Vec3) {
    val ws = webSocket ?: return
    if (!connected) return
    val json = JSONObject()
      .put("type", "horn")
      .put("id", currentPlayerId)
      .put("x", pos.x.toDouble())
      .put("z", pos.z.toDouble())
      .toString()
    ws.send(json)
  }

  /**
   * Envia sinalizacao de voz WebRTC para UM peer da sala (o servidor
   * repassa so para ele e reescreve o "from"). O audio e P2P, nunca
   * passa pelo servidor.
   */
  fun sendVoiceSignal(type: String, toPeerId: String, payload: JSONObject) {
    val ws = webSocket ?: return
    if (!connected || toPeerId.isBlank()) return
    val json = JSONObject(payload.toString())
      .put("type", type)
      .put("to", toPeerId)
    ws.send(json.toString())
  }

  fun sendPing() {
    val ws = webSocket ?: return
    if (!connected) return
    val json = JSONObject()
      .put("type", "ping")
      .put("ts", System.currentTimeMillis())
      .toString()
    ws.send(json)
  }

  private fun parseMessage(raw: String) {
    val json = try {
      JSONObject(raw)
    } catch (_: Exception) {
      return
    }

    when (json.optString("type")) {
      "room_created", "welcome" -> {
        val code = json.optString("room", pendingCode)
        currentRoom = code
        connected = true
        listener.onRoomReady(code, json.optString("type") == "room_created")
        listener.onMetricsUpdated(pingMs = 0, onlineCount = json.optInt("onlineCount", 1))
        sendPing()
      }
      "error" -> {
        connected = false
        listener.onStatusChanged(
          MultiplayerStatus.ERROR,
          json.optString("message", "Erro ao entrar na sala."),
        )
      }
      "pong" -> {
        val ts = json.optLong("ts", 0L)
        val ping = if (ts > 0L) (System.currentTimeMillis() - ts).toInt().coerceIn(1, 999) else 1
        val count = json.optInt("onlineCount", 1)
        listener.onMetricsUpdated(ping, count)
      }
      "state" -> {
        val pid = json.optString("id")
        if (pid.isBlank() || pid == currentPlayerId) return
        val uname = json.optString("u", "Jogador")
        val pos = Vec3(
          json.optDouble("x", 0.0).toFloat(),
          json.optDouble("y", 0.0).toFloat(),
          json.optDouble("z", 0.0).toFloat(),
        )
        val yaw = json.optDouble("yaw", 0.0).toFloat()
        val postureName = json.optString("posture", PlayerPosture.IDLE.name)
        val posture = PlayerPosture.entries.firstOrNull { it.name == postureName } ?: PlayerPosture.IDLE
        val inCar = json.optBoolean("inCar", false)
        val carCol = parseColorArray(json.optJSONArray("carCol"), floatArrayOf(0.95f, 0.78f, 0.18f))
        val shirtCol = parseColorArray(json.optJSONArray("shirt"), floatArrayOf(0.24f, 0.56f, 0.86f))
        // 2.6: campos aditivos; cliente antigo nao manda -> null/-1 (fantasma)
        val vehId = json.optString("veh", "").takeIf { it.isNotBlank() && inCar }
        val seat = if (vehId != null) json.optInt("seat", -1) else -1
        val vehKind = VehicleKind.entries.firstOrNull { it.name == json.optString("vehKind", "") }
        val vehSpeed = json.optDouble("spd", 0.0).toFloat()
        listener.onRemoteState(
          pid, uname, pos, yaw, posture, inCar, carCol, shirtCol,
          vehId, seat, vehKind, vehSpeed,
        )
      }
      "join" -> {
        val pid = json.optString("id")
        if (pid.isBlank() || pid == currentPlayerId) return
        val uname = json.optString("username", "Jogador")
        listener.onChatMessage("system", "Redland", "$uname entrou na sala!")
      }
      "leave" -> {
        val pid = json.optString("id")
        if (pid.isNotBlank() && pid != currentPlayerId) {
          listener.onRemoteLeave(pid)
        }
      }
      "chat" -> {
        val pid = json.optString("id")
        val uname = json.optString("username", "Jogador")
        val msg = json.optString("msg", "")
        if (msg.isNotBlank()) {
          listener.onChatMessage(pid, uname, msg)
        }
      }
      "voice_offer", "voice_answer", "voice_ice", "voice_join", "voice_leave" -> {
        val from = json.optString("from")
        if (from.isNotBlank() && from != currentPlayerId) {
          listener.onVoiceSignal(from, json.optString("type"), json)
        }
      }
      "seat_denied" -> {
        listener.onSeatDenied(json.optString("veh", ""), json.optInt("seat", -1))
      }
      "horn" -> {
        val pid = json.optString("id")
        if (pid != currentPlayerId) {
          listener.onRemoteHorn(Vec3(json.optDouble("x", 0.0).toFloat(), 0f, json.optDouble("z", 0.0).toFloat()))
        }
      }
    }
  }

  companion object {
    const val ONLINE_SERVER_URL = "wss://redgov-online.onrender.com"
  }

  private fun parseColorArray(arr: JSONArray?, fallback: FloatArray): FloatArray {
    if (arr == null || arr.length() < 3) return fallback
    return floatArrayOf(
      arr.optDouble(0, fallback[0].toDouble()).toFloat().coerceIn(0f, 1f),
      arr.optDouble(1, fallback[1].toDouble()).toFloat().coerceIn(0f, 1f),
      arr.optDouble(2, fallback[2].toDouble()).toFloat().coerceIn(0f, 1f),
    )
  }
}
