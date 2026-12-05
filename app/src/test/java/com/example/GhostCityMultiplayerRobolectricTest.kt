package com.example

import com.example.engine.math.Vec3
import com.example.game.model.PlayerPosture
import com.example.game.multiplayer.GhostCityWebSocketClient
import com.example.game.multiplayer.LocalGhostCityWsServer
import com.example.game.multiplayer.MultiplayerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GhostCityMultiplayerRobolectricTest {

  @Test
  fun localWebSocketServerSyncsPlayerStateChatAndLeaveBetweenTwoClients() {
    val server = LocalGhostCityWsServer(port = 0)
    assertTrue("WebSocket server should start", server.start())
    val url = "ws://127.0.0.1:${server.boundPort}"

    val bothConnected = CountDownLatch(2)
    val stateReceived = CountDownLatch(1)
    val chatReceived = CountDownLatch(1)
    val leaveReceived = CountDownLatch(1)

    var receivedRemoteName = ""
    var receivedRemoteX = 0f
    var receivedChat = ""
    var leftPlayerId = ""

    val client1 = GhostCityWebSocketClient(
      object : GhostCityWebSocketClient.Listener {
        override fun onStatusChanged(status: MultiplayerStatus, detail: String?) {
          if (status == MultiplayerStatus.CONNECTED) bothConnected.countDown()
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
          if (playerId == "p2") {
            receivedRemoteName = username
            receivedRemoteX = pos.x
            stateReceived.countDown()
          }
        }
        override fun onRemoteLeave(playerId: String) {
          leftPlayerId = playerId
          leaveReceived.countDown()
        }
        override fun onRemoteHorn(pos: Vec3) = Unit
        override fun onChatMessage(senderId: String, username: String, message: String) {
          if (senderId == "p2") {
            receivedChat = "$username:$message"
            chatReceived.countDown()
          }
        }
        override fun onMetricsUpdated(pingMs: Int, onlineCount: Int) = Unit
      }
    )

    val client2 = GhostCityWebSocketClient(
      object : GhostCityWebSocketClient.Listener {
        override fun onStatusChanged(status: MultiplayerStatus, detail: String?) {
          if (status == MultiplayerStatus.CONNECTED) bothConnected.countDown()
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
        ) = Unit
        override fun onRemoteLeave(playerId: String) = Unit
        override fun onRemoteHorn(pos: Vec3) = Unit
        override fun onChatMessage(senderId: String, username: String, message: String) = Unit
        override fun onMetricsUpdated(pingMs: Int, onlineCount: Int) = Unit
      }
    )

    try {
      client1.connect(url, "p1", "CariocaRP", "GHOST-1", floatArrayOf(0.2f, 0.4f, 0.8f))
      client2.connect(url, "p2", "MaverickBR", "GHOST-1", floatArrayOf(0.8f, 0.2f, 0.4f))

      assertTrue("Both clients should connect to local WS server", bothConnected.await(5, TimeUnit.SECONDS))

      client2.sendPlayerState(
        pos = Vec3(12.5f, 0.14f, -3.0f),
        yawDeg = 90f,
        posture = PlayerPosture.RUN,
        isInVehicle = false,
        vehicleColor = floatArrayOf(1f, 1f, 0f),
        shirtColor = floatArrayOf(0.8f, 0.2f, 0.4f),
      )
      client2.sendChat("Salve GhostCity!")

      assertTrue("Client 1 should receive state from Client 2", stateReceived.await(5, TimeUnit.SECONDS))
      assertEquals("MaverickBR", receivedRemoteName)
      assertEquals(12.5f, receivedRemoteX, 0.01f)

      assertTrue("Client 1 should receive chat from Client 2", chatReceived.await(5, TimeUnit.SECONDS))
      assertEquals("MaverickBR:Salve GhostCity!", receivedChat)

      client2.disconnect()
      assertTrue("Client 1 should receive leave event when Client 2 disconnects", leaveReceived.await(5, TimeUnit.SECONDS))
      assertEquals("p2", leftPlayerId)
    } finally {
      client1.disconnect()
      client2.disconnect()
      server.stop()
    }
  }
}
