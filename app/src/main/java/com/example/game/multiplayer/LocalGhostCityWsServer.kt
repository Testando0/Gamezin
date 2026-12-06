package com.example.game.multiplayer

import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Embedded RFC 6455 WebSocket Server for REDGOV / Redland LAN & Local Hosting.
 * Allows any device running REDGOV (or any standard WebSocket client) on the same Wi-Fi/LAN
 * to connect to ws://<host-ip>:8765 and play multiplayer in real time with zero external setup.
 */
class LocalGhostCityWsServer(
  private val port: Int = DEFAULT_PORT,
) {
  companion object {
    private const val TAG = "GhostCityWsServer"
    private const val WS_MAGIC_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    const val DEFAULT_PORT = 8765

    fun getLocalLanIpv4(): String {
      return try {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
        for (intf in interfaces) {
          if (!intf.isUp || intf.isLoopback) continue
          val addrs = intf.inetAddresses
          for (addr in addrs) {
            if (addr is Inet4Address && !addr.isLoopbackAddress) {
              val host = addr.hostAddress
              if (!host.isNullOrBlank()) return host
            }
          }
        }
        "127.0.0.1"
      } catch (_: Exception) {
        "127.0.0.1"
      }
    }
  }

  private class ClientSession(
    val socket: Socket,
    val out: OutputStream,
  ) {
    @Volatile var playerId: String? = null
    @Volatile var room: String = "REDLAND-1"
    @Volatile var username: String = "Player"
    val writeLock = Any()

    fun sendFrame(opcode: Int, payload: ByteArray) {
      synchronized(writeLock) {
        try {
          val len = payload.size
          val header = ByteArrayOutputStream(10)
          header.write(0x80 or (opcode and 0x0F)) // FIN + opcode
          when {
            len <= 125 -> header.write(len)
            len <= 65535 -> {
              header.write(126)
              header.write((len ushr 8) and 0xFF)
              header.write(len and 0xFF)
            }
            else -> {
              header.write(127)
              val l = len.toLong()
              for (shift in 56 downTo 0 step 8) {
                header.write(((l ushr shift) and 0xFFL).toInt())
              }
            }
          }
          out.write(header.toByteArray())
          out.write(payload)
          out.flush()
        } catch (_: IOException) {
          // Client disconnected
        }
      }
    }

    fun sendText(text: String) {
      sendFrame(0x1, text.toByteArray(Charsets.UTF_8))
    }
  }

  private val clients = CopyOnWriteArrayList<ClientSession>()
  private var serverSocket: ServerSocket? = null
  private val acceptExecutor = Executors.newSingleThreadExecutor()
  private val clientExecutor = Executors.newCachedThreadPool()

  @Volatile var isRunning: Boolean = false
    private set

  val boundPort: Int
    get() = serverSocket?.localPort ?: port

  fun start(): Boolean {
    if (isRunning) return true
    return try {
      val ss = ServerSocket(port).apply {
        reuseAddress = true
      }
      serverSocket = ss
      isRunning = true
      acceptExecutor.execute {
        while (isRunning && !ss.isClosed) {
          try {
            val socket = ss.accept()
            socket.tcpNoDelay = true
            clientExecutor.execute { handleClient(socket) }
          } catch (_: IOException) {
            if (isRunning) Log.d(TAG, "Server accept loop ended")
            break
          }
        }
      }
      true
    } catch (e: Exception) {
      Log.e(TAG, "Failed to start local WS server on port $port", e)
      isRunning = false
      false
    }
  }

  fun stop() {
    isRunning = false
    try {
      serverSocket?.close()
    } catch (_: Exception) {
    }
    serverSocket = null
    for (c in clients) {
      try {
        c.socket.close()
      } catch (_: Exception) {
      }
    }
    clients.clear()
  }

  private fun handleClient(socket: Socket) {
    var session: ClientSession? = null
    try {
      val input = BufferedInputStream(socket.getInputStream())
      val output = socket.getOutputStream()
      if (!performHandshake(input, output)) {
        socket.close()
        return
      }

      session = ClientSession(socket, output)
      clients.add(session)

      while (isRunning && !socket.isClosed) {
        val frame = readFrame(input) ?: break
        when (frame.opcode) {
          0x1 -> handleTextMessage(session, String(frame.payload, Charsets.UTF_8))
          0x8 -> {
            session.sendFrame(0x8, ByteArray(0))
            break
          }
          0x9 -> session.sendFrame(0xA, frame.payload) // Ping -> Pong
          0xA -> Unit
        }
      }
    } catch (_: Exception) {
      // Normal client disconnect
    } finally {
      if (session != null) {
        clients.remove(session)
        val pid = session.playerId
        if (!pid.isNullOrBlank()) {
          val leaveJson = JSONObject()
            .put("type", "leave")
            .put("id", pid)
            .toString()
          broadcastToRoom(session.room, leaveJson, exclude = session)
        }
      }
      try {
        socket.close()
      } catch (_: Exception) {
      }
    }
  }

  private fun handleTextMessage(sender: ClientSession, raw: String) {
    val json = try {
      JSONObject(raw)
    } catch (_: Exception) {
      return
    }
    when (json.optString("type")) {
      "join" -> {
        sender.playerId = json.optString("id")
        sender.username = json.optString("username", "Player")
        sender.room = json.optString("room", "REDLAND-1")
        val welcome = JSONObject()
          .put("type", "welcome")
          .put("id", sender.playerId)
          .put("room", sender.room)
          .put("onlineCount", clients.count { it.room == sender.room })
          .toString()
        sender.sendText(welcome)
        broadcastToRoom(sender.room, raw, exclude = sender)
      }
      "ping" -> {
        val pong = JSONObject()
          .put("type", "pong")
          .put("ts", json.optLong("ts"))
          .put("onlineCount", clients.count { it.room == sender.room })
          .toString()
        sender.sendText(pong)
      }
      "chat" -> {
        broadcastToRoom(sender.room, raw, exclude = null)
      }
      else -> {
        broadcastToRoom(sender.room, raw, exclude = sender)
      }
    }
  }

  private fun broadcastToRoom(room: String, text: String, exclude: ClientSession?) {
    for (c in clients) {
      if (c !== exclude && c.room == room) {
        c.sendText(text)
      }
    }
  }

  private fun performHandshake(input: InputStream, output: OutputStream): Boolean {
    val headers = HashMap<String, String>()
    while (true) {
      val line = readHttpLine(input) ?: return false
      if (line.isEmpty()) break
      val colon = line.indexOf(':')
      if (colon > 0) {
        headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
      }
    }
    val wsKey = headers["sec-websocket-key"] ?: return false
    val sha1 = MessageDigest.getInstance("SHA-1")
      .digest((wsKey + WS_MAGIC_GUID).toByteArray(Charsets.US_ASCII))
    val accept = Base64.encodeToString(sha1, Base64.NO_WRAP)

    val response = buildString {
      append("HTTP/1.1 101 Switching Protocols\r\n")
      append("Upgrade: websocket\r\n")
      append("Connection: Upgrade\r\n")
      append("Sec-WebSocket-Accept: ").append(accept).append("\r\n\r\n")
    }
    output.write(response.toByteArray(Charsets.US_ASCII))
    output.flush()
    return true
  }

  private fun readHttpLine(input: InputStream): String? {
    val sb = StringBuilder()
    while (true) {
      val b = input.read()
      if (b == -1) return null
      if (b == '\n'.code) break
      if (b != '\r'.code) sb.append(b.toChar())
      if (sb.length > 4096) return null
    }
    return sb.toString()
  }

  private data class WsFrame(val opcode: Int, val payload: ByteArray)

  private fun readFrame(input: InputStream): WsFrame? {
    val b1 = input.read()
    if (b1 == -1) return null
    val b2 = input.read()
    if (b2 == -1) return null

    val opcode = b1 and 0x0F
    val masked = (b2 and 0x80) != 0
    var len = (b2 and 0x7F).toLong()

    if (len == 126L) {
      val hi = input.read()
      val lo = input.read()
      if (hi == -1 || lo == -1) return null
      len = ((hi shl 8) or lo).toLong()
    } else if (len == 127L) {
      len = 0L
      for (i in 0 until 8) {
        val next = input.read()
        if (next == -1) return null
        len = (len shl 8) or next.toLong()
      }
    }

    if (len < 0L || len > 1_048_576L) return null
    val maskKey = if (masked) readFully(input, 4) else null
    val payload = readFully(input, len.toInt())
    if (maskKey != null) {
      for (i in payload.indices) {
        payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
      }
    }
    return WsFrame(opcode, payload)
  }

  private fun readFully(input: InputStream, size: Int): ByteArray {
    val out = ByteArray(size)
    var read = 0
    while (read < size) {
      val n = input.read(out, read, size - read)
      if (n <= 0) throw EOFException("Unexpected EOF")
      read += n
    }
    return out
  }
}
