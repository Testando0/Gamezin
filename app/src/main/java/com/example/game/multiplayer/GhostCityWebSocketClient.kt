package com.example.game.multiplayer

import com.example.engine.math.Vec3
import com.example.game.model.PlayerPosture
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
    )
    fun onRemoteLeave(playerId: String)
    fun onRemoteHorn(pos: Vec3)
    fun onChatMessage(senderId: String, username: String, message: String)
    fun onMetricsUpdated(pingMs: Int, onlineCount: Int)
  }

  private val client = OkHttpClient.Builder()
    .connectTimeout(6, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS)
    .pingInterval(15, TimeUnit.SECONDS)
    .build()

  private var webSocket: WebSocket? = null
  @Volatile private var connected = false
  @Volatile private var currentPlayerId = ""
  @Volatile private var currentUsername = "GhostPlayer"
  @Volatile private var currentRoom = "GHOST-1"

  fun connect(url: String, playerId: String, username: String, room: String, shirtColor: FloatArray) {
    disconnect()
    currentPlayerId = playerId
    currentUsername = username
    currentRoom = room

    val cleanUrl = url.trim()
    if (!cleanUrl.startsWith("ws://") && !cleanUrl.startsWith("wss://")) {
      listener.onStatusChanged(MultiplayerStatus.ERROR, "URL inválida (use ws:// ou wss://)")
      return
    }

    listener.onStatusChanged(MultiplayerStatus.CONNECTING, "Conectando a $cleanUrl...")
    val request = try {
      Request.Builder().url(cleanUrl).build()
    } catch (e: Exception) {
      listener.onStatusChanged(MultiplayerStatus.ERROR, e.message ?: "URL inválida")
      return
    }

    webSocket = client.newWebSocket(
      request,
      object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          connected = true
          listener.onStatusChanged(MultiplayerStatus.CONNECTED, "Conectado na sala $currentRoom")
          val joinMsg = JSONObject()
            .put("type", "join")
            .put("id", currentPlayerId)
            .put("username", currentUsername)
            .put("room", currentRoom)
            .put("shirt", JSONArray(listOf(shirtColor[0], shirtColor[1], shirtColor[2])))
            .toString()
          webSocket.send(joinMsg)
          sendPing()
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
          parseMessage(text)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          connected = false
          listener.onStatusChanged(MultiplayerStatus.ERROR, t.message ?: "Falha na conexão WebSocket")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          connected = false
          listener.onStatusChanged(MultiplayerStatus.DISCONNECTED, null)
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
      "welcome" -> {
        val count = json.optInt("onlineCount", 1)
        listener.onMetricsUpdated(pingMs = 0, onlineCount = count)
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
        listener.onRemoteState(pid, uname, pos, yaw, posture, inCar, carCol, shirtCol)
      }
      "join" -> {
        val pid = json.optString("id")
        if (pid.isBlank() || pid == currentPlayerId) return
        val uname = json.optString("username", "Jogador")
        listener.onChatMessage("system", "GhostCity", "$uname entrou na sala!")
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
      "horn" -> {
        val pid = json.optString("id")
        if (pid != currentPlayerId) {
          listener.onRemoteHorn(Vec3(json.optDouble("x", 0.0).toFloat(), 0f, json.optDouble("z", 0.0).toFloat()))
        }
      }
    }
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
