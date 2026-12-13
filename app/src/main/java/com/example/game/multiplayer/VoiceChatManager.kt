package com.example.game.multiplayer

import android.content.Context
import android.media.AudioManager
import android.util.Log
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Chat de voz por proximidade estilo Rio Rise (REDGOV 2.5).
 *
 * Audio 100% P2P (WebRTC/Opus) entre os celulares: o servidor da sala so
 * repassa a sinalizacao (offer/answer/ICE) para o peer certo. Cada jogador
 * perto vira uma PeerConnection (mesh, teto de [MAX_PEERS] mais proximos);
 * o volume de cada um cai com a distancia (cheio ate 6 m, zero aos 25 m)
 * e conexoes so existem ate ~60 m, para nao gastar bateria/rede a toa.
 *
 * Microfone comeca DESLIGADO: ouvir funciona sem permissao (transceiver
 * recvonly); ligar o mic pede RECORD_AUDIO (fluxo na MainActivity) e so
 * entao a track local entra nas conexoes. Desligar desabilita a track.
 *
 * Limitacao honesta: so STUN (sem TURN). Na maioria das redes o P2P fecha;
 * em NAT muito restrito a voz pode nao conectar entre dois jogadores.
 */
class VoiceChatManager(
  private val sendSignal: (type: String, toPeerId: String, payload: JSONObject) -> Unit,
  private val onStateChanged: () -> Unit,
) {
  companion object {
    private const val TAG = "RedgovVoice"
    const val MAX_PEERS = 8
    const val CONNECT_RANGE_M = 60f
    const val DISCONNECT_RANGE_M = 72f
    const val FULL_VOLUME_RANGE_M = 6f
    const val ZERO_VOLUME_RANGE_M = 25f
    private const val STUN_URL = "stun:stun.l.google.com:19302"
  }

  /** Estado exposto ao HUD. */
  data class VoiceUiState(
    val micOn: Boolean = false,
    val nearbyCount: Int = 0,
    val connectedCount: Int = 0,
    val speakingPeerIds: Set<String> = emptySet(),
    val unavailable: Boolean = false,
  )

  private class PeerSession(
    val peerId: String,
    val pc: PeerConnection,
    val initiator: Boolean,
  ) {
    var remoteAudioTrack: AudioTrack? = null
    var hasLocalTrack: Boolean = false
    var remoteDescriptionSet: Boolean = false
    val pendingIce = ArrayList<IceCandidate>()
    var iceRestarts: Int = 0
    var connected: Boolean = false
    var speaking: Boolean = false
    var lastVolume: Double = -1.0
  }

  private val executor = Executors.newSingleThreadExecutor()
  private val lock = Any()

  @Volatile private var appContext: Context? = null
  @Volatile private var localPeerId: String = ""
  @Volatile private var inRoom: Boolean = false
  @Volatile private var micOn: Boolean = false
  @Volatile private var unavailable: Boolean = false

  // Tudo abaixo so e tocado na thread do executor (WebRTC gosta de ordem).
  private var factory: PeerConnectionFactory? = null
  private var audioSource: AudioSource? = null
  private var localAudioTrack: AudioTrack? = null
  private val peers = LinkedHashMap<String, PeerSession>()
  private var lastNearbyCount: Int = 0
  private var statsTick: Int = 0

  fun attachContext(context: Context) {
    appContext = context.applicationContext
  }

  // Snapshot volatil: HUD le sem pegar o lock (evita inversao de locks
  // com o stateLock da simulacao).
  @Volatile private var uiSnapshot = VoiceUiState()

  fun uiState(): VoiceUiState = uiSnapshot.copy(micOn = micOn, unavailable = unavailable)

  private fun notifyChangedLocked() {
    // synchronized e reentrante: seguro chamar com ou sem o lock.
    synchronized(lock) {
    uiSnapshot = VoiceUiState(
      micOn = micOn,
      nearbyCount = lastNearbyCount,
      connectedCount = peers.values.count { it.connected },
      speakingPeerIds = peers.values.filter { it.speaking }.map { it.peerId }.toSet(),
      unavailable = unavailable,
    )
    }
    onStateChanged()
  }

  /** Entrou na sala: voz (ouvir) fica disponivel; mic continua desligado. */
  fun onRoomJoined(peerId: String) {
    localPeerId = peerId
    inRoom = true
    executor.execute {
      if (ensureFactoryLocked()) {
        // Anuncia presenca de voz para quem ja esta perto conectar de volta.
        // (O destino real e decidido por proximidade no syncPeers.)
        notifyChangedLocked()
      }
    }
  }

  /** Saiu da sala / desconectou / app em background: fecha tudo, libera mic. */
  fun shutdown() {
    inRoom = false
    micOn = false
    executor.execute {
      synchronized(lock) {
        for (session in peers.values) {
          sendSignal("voice_leave", session.peerId, JSONObject())
          closeSessionLocked(session)
        }
        peers.clear()
        lastNearbyCount = 0
        releaseLocalAudioLocked()
        restoreAudioModeLocked()
      }
      notifyChangedLocked()
    }
  }

  /**
   * Liga/desliga o microfone. Ligar exige RECORD_AUDIO ja concedido
   * (a MainActivity pede antes de chamar com true).
   */
  fun setMicOn(on: Boolean) {
    if (on && !inRoom) return
    micOn = on
    executor.execute {
      synchronized(lock) {
        if (on) {
          if (!ensureFactoryLocked() || !ensureLocalAudioLocked()) {
            micOn = false
            unavailable = true
            notifyChangedLocked()
            return@execute
          }
          localAudioTrack?.setEnabled(true)
          // Track nova entra em todas as conexoes: renegocia (offer de novo).
          for (session in peers.values) {
            if (!session.hasLocalTrack) {
              addLocalTrackLocked(session)
              if (session.initiator) createOfferLocked(session, iceRestart = false)
              else sendSignal("voice_join", session.peerId, JSONObject().put("mic", true))
            }
          }
        } else {
          // Mute de verdade: a track para de enviar audio.
          localAudioTrack?.setEnabled(false)
        }
      }
      notifyChangedLocked()
    }
  }

  fun isMicOn(): Boolean = micOn

  /**
   * Chamado pela simulacao (~2x/s) com a distancia de cada jogador remoto.
   * Conecta nos mais proximos (teto [MAX_PEERS]), ajusta volume por
   * distancia e derruba quem ficou longe demais.
   */
  fun syncPeers(distances: Map<String, Float>) {
    if (!inRoom) return
    val snapshot = HashMap(distances)
    executor.execute {
      var changed = false
      synchronized(lock) {
        if (!inRoom) return@execute
        if (!ensureFactoryLocked()) return@execute
        val nearby = snapshot.entries
          .filter { it.value <= CONNECT_RANGE_M }
          .sortedBy { it.value }
          .take(MAX_PEERS)
        val newNearby = nearby.count { it.value <= ZERO_VOLUME_RANGE_M }
        if (newNearby != lastNearbyCount) changed = true
        lastNearbyCount = newNearby
        val wanted = nearby.map { it.key }.toSet()

        // Derruba quem saiu do alcance (com histerese) ou da sala.
        val toClose = peers.values.filter { session ->
          val d = snapshot[session.peerId]
          d == null || d > DISCONNECT_RANGE_M || (session.peerId !in wanted && peers.size > MAX_PEERS)
        }
        for (session in toClose) {
          sendSignal("voice_leave", session.peerId, JSONObject())
          closeSessionLocked(session)
          peers.remove(session.peerId)
          changed = true
        }

        for ((peerId, dist) in nearby) {
          var session = peers[peerId]
          if (session == null) {
            session = createSessionLocked(peerId) ?: continue
            peers[peerId] = session
            changed = true
            if (session.initiator) {
              createOfferLocked(session, iceRestart = false)
            } else {
              // Nao-iniciador avisa que esta perto; o outro lado manda offer.
              sendSignal("voice_join", peerId, JSONObject().put("mic", micOn))
            }
          }
          applyVolumeLocked(session, dist)
        }

        // Indicador de fala via stats, ~1x/s.
        statsTick++
        if (statsTick % 2 == 0) pollSpeakingLocked()
      }
      if (changed) notifyChangedLocked()
    }
  }

  /** Sinalizacao recebida do servidor (ja validada: peer da mesma sala). */
  fun onSignal(fromPeerId: String, type: String, payload: JSONObject) {
    if (!inRoom || fromPeerId == localPeerId) return
    executor.execute {
      synchronized(lock) {
        if (!inRoom) return@execute
        when (type) {
          "voice_leave" -> {
            peers.remove(fromPeerId)?.let { closeSessionLocked(it) }
            notifyChangedLocked()
          }
          "voice_join" -> {
            // Peer perto quer voz: se somos o iniciador, manda offer.
            if (!ensureFactoryLocked()) return@execute
            var session = peers[fromPeerId]
            if (session == null) {
              if (peers.size >= MAX_PEERS) return@execute
              session = createSessionLocked(fromPeerId) ?: return@execute
              peers[fromPeerId] = session
            }
            if (session.initiator) createOfferLocked(session, iceRestart = false)
          }
          "voice_offer" -> {
            if (!ensureFactoryLocked()) return@execute
            var session = peers[fromPeerId]
            if (session == null) {
              if (peers.size >= MAX_PEERS) return@execute
              session = createSessionLocked(fromPeerId) ?: return@execute
              peers[fromPeerId] = session
            }
            val sdp = payload.optString("sdp")
            if (sdp.isBlank()) return@execute
            val target = session
            target.pc.setRemoteDescription(
              object : SdpObserver {
                override fun onCreateSuccess(desc: SessionDescription?) {}
                override fun onSetSuccess() {
                  executor.execute {
                    synchronized(lock) {
                      target.remoteDescriptionSet = true
                      flushIceLocked(target)
                      createAnswerLocked(target)
                    }
                  }
                }
                override fun onCreateFailure(error: String?) {}
                override fun onSetFailure(error: String?) {
                  Log.w(TAG, "setRemote(offer) falhou: $error")
                }
              },
              SessionDescription(SessionDescription.Type.OFFER, sdp),
            )
          }
          "voice_answer" -> {
            val session = peers[fromPeerId] ?: return@execute
            val sdp = payload.optString("sdp")
            if (sdp.isBlank()) return@execute
            session.pc.setRemoteDescription(
              object : SdpObserver {
                override fun onCreateSuccess(desc: SessionDescription?) {}
                override fun onSetSuccess() {
                  executor.execute {
                    synchronized(lock) {
                      session.remoteDescriptionSet = true
                      flushIceLocked(session)
                    }
                  }
                }
                override fun onCreateFailure(error: String?) {}
                override fun onSetFailure(error: String?) {
                  Log.w(TAG, "setRemote(answer) falhou: $error")
                }
              },
              SessionDescription(SessionDescription.Type.ANSWER, sdp),
            )
          }
          "voice_ice" -> {
            val session = peers[fromPeerId] ?: return@execute
            val c = payload.optJSONObject("candidate") ?: return@execute
            val candidate = IceCandidate(
              c.optString("sdpMid"),
              c.optInt("sdpMLineIndex", 0),
              c.optString("candidate"),
            )
            if (candidate.sdp.isBlank()) return@execute
            if (session.remoteDescriptionSet) {
              session.pc.addIceCandidate(candidate)
            } else {
              session.pendingIce.add(candidate)
            }
          }
        }
      }
    }
  }

  // -------------------------------------------------------------------------
  // Internals (thread do executor + lock)
  // -------------------------------------------------------------------------

  private fun ensureFactoryLocked(): Boolean {
    if (factory != null) return true
    val ctx = appContext ?: return false
    return try {
      PeerConnectionFactory.initialize(
        PeerConnectionFactory.InitializationOptions.builder(ctx)
          .createInitializationOptions()
      )
      factory = PeerConnectionFactory.builder()
        .setOptions(PeerConnectionFactory.Options())
        .createPeerConnectionFactory()
      unavailable = false
      true
    } catch (e: Throwable) {
      Log.w(TAG, "WebRTC indisponivel: ${e.message}")
      unavailable = true
      false
    }
  }

  private fun ensureLocalAudioLocked(): Boolean {
    if (localAudioTrack != null) return true
    val f = factory ?: return false
    return try {
      val constraints = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
      }
      audioSource = f.createAudioSource(constraints)
      localAudioTrack = f.createAudioTrack("redgov-mic", audioSource)
      localAudioTrack?.setEnabled(micOn)
      // Rota de chamada: alto-falante ligado, modo comunicacao (eco tratado).
      val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
      am?.mode = AudioManager.MODE_IN_COMMUNICATION
      @Suppress("DEPRECATION")
      am?.isSpeakerphoneOn = true
      true
    } catch (e: Throwable) {
      Log.w(TAG, "Mic indisponivel: ${e.message}")
      false
    }
  }

  private fun releaseLocalAudioLocked() {
    try {
      localAudioTrack?.setEnabled(false)
      localAudioTrack?.dispose()
    } catch (_: Throwable) {
    }
    try {
      audioSource?.dispose()
    } catch (_: Throwable) {
    }
    localAudioTrack = null
    audioSource = null
  }

  private fun restoreAudioModeLocked() {
    try {
      val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
      if (am != null && am.mode == AudioManager.MODE_IN_COMMUNICATION) {
        am.mode = AudioManager.MODE_NORMAL
      }
    } catch (_: Throwable) {
    }
  }

  private fun createSessionLocked(peerId: String): PeerSession? {
    val f = factory ?: return null
    val config = PeerConnection.RTCConfiguration(
      listOf(PeerConnection.IceServer.builder(STUN_URL).createIceServer())
    ).apply {
      sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
      continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
    }
    // Iniciador deterministico (menor id) evita glare de offers simultaneos.
    val initiator = localPeerId < peerId
    lateinit var session: PeerSession
    val pc = f.createPeerConnection(config, object : PeerConnection.Observer {
      override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
      override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
        executor.execute {
          synchronized(lock) {
            when (state) {
              PeerConnection.IceConnectionState.CONNECTED,
              PeerConnection.IceConnectionState.COMPLETED -> {
                session.connected = true
                session.iceRestarts = 0
                notifyChangedLocked()
              }
              PeerConnection.IceConnectionState.FAILED -> {
                session.connected = false
                // Retry limitado com ICE restart (so o iniciador re-oferta).
                if (session.initiator && session.iceRestarts < 2 && peers[peerId] === session) {
                  session.iceRestarts++
                  createOfferLocked(session, iceRestart = true)
                }
                notifyChangedLocked()
              }
              PeerConnection.IceConnectionState.DISCONNECTED,
              PeerConnection.IceConnectionState.CLOSED -> {
                session.connected = false
                session.speaking = false
                notifyChangedLocked()
              }
              else -> {}
            }
          }
        }
      }
      override fun onIceConnectionReceivingChange(receiving: Boolean) {}
      override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}
      override fun onIceCandidate(candidate: IceCandidate?) {
        candidate ?: return
        val payload = JSONObject().put(
          "candidate",
          JSONObject()
            .put("candidate", candidate.sdp)
            .put("sdpMid", candidate.sdpMid ?: "")
            .put("sdpMLineIndex", candidate.sdpMLineIndex),
        )
        sendSignal("voice_ice", peerId, payload)
      }
      override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
      override fun onAddStream(stream: MediaStream?) {}
      override fun onRemoveStream(stream: MediaStream?) {}
      override fun onDataChannel(channel: DataChannel?) {}
      override fun onRenegotiationNeeded() {}
      override fun onTrack(transceiver: RtpTransceiver?) {
        val track = transceiver?.receiver?.track() as? AudioTrack ?: return
        executor.execute {
          synchronized(lock) {
            session.remoteAudioTrack = track
            track.setEnabled(true)
            if (session.lastVolume >= 0.0) track.setVolume(session.lastVolume)
          }
        }
      }
      override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
        val track = receiver?.track() as? AudioTrack ?: return
        executor.execute {
          synchronized(lock) {
            if (session.remoteAudioTrack == null) {
              session.remoteAudioTrack = track
              track.setEnabled(true)
              if (session.lastVolume >= 0.0) track.setVolume(session.lastVolume)
            }
          }
        }
      }
    }) ?: return null
    session = PeerSession(peerId, pc, initiator)
    if (micOn && localAudioTrack != null) {
      addLocalTrackLocked(session)
    } else {
      // So ouvir: transceiver recvonly, sem tocar no microfone.
      try {
        pc.addTransceiver(
          MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,
          RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY),
        )
      } catch (e: Throwable) {
        Log.w(TAG, "addTransceiver falhou: ${e.message}")
      }
    }
    return session
  }

  private fun addLocalTrackLocked(session: PeerSession) {
    val track = localAudioTrack ?: return
    try {
      session.pc.addTrack(track, listOf("redgov-voice"))
      session.hasLocalTrack = true
    } catch (e: Throwable) {
      Log.w(TAG, "addTrack falhou: ${e.message}")
    }
  }

  private fun audioConstraints(iceRestart: Boolean): MediaConstraints {
    return MediaConstraints().apply {
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
      mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
      if (iceRestart) {
        mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
      }
    }
  }

  private fun createOfferLocked(session: PeerSession, iceRestart: Boolean) {
    session.pc.createOffer(object : SdpObserver {
      override fun onCreateSuccess(desc: SessionDescription?) {
        desc ?: return
        session.pc.setLocalDescription(object : SdpObserver {
          override fun onCreateSuccess(d: SessionDescription?) {}
          override fun onSetSuccess() {
            sendSignal(
              "voice_offer", session.peerId,
              JSONObject().put("sdp", desc.description),
            )
          }
          override fun onCreateFailure(error: String?) {}
          override fun onSetFailure(error: String?) {
            Log.w(TAG, "setLocal(offer) falhou: $error")
          }
        }, desc)
      }
      override fun onSetSuccess() {}
      override fun onCreateFailure(error: String?) {
        Log.w(TAG, "createOffer falhou: $error")
      }
      override fun onSetFailure(error: String?) {}
    }, audioConstraints(iceRestart))
  }

  private fun createAnswerLocked(session: PeerSession) {
    // Se o mic ja estava ligado, garante a track local antes de responder.
    if (micOn && localAudioTrack != null && !session.hasLocalTrack) {
      addLocalTrackLocked(session)
    }
    session.pc.createAnswer(object : SdpObserver {
      override fun onCreateSuccess(desc: SessionDescription?) {
        desc ?: return
        session.pc.setLocalDescription(object : SdpObserver {
          override fun onCreateSuccess(d: SessionDescription?) {}
          override fun onSetSuccess() {
            sendSignal(
              "voice_answer", session.peerId,
              JSONObject().put("sdp", desc.description),
            )
          }
          override fun onCreateFailure(error: String?) {}
          override fun onSetFailure(error: String?) {
            Log.w(TAG, "setLocal(answer) falhou: $error")
          }
        }, desc)
      }
      override fun onSetSuccess() {}
      override fun onCreateFailure(error: String?) {
        Log.w(TAG, "createAnswer falhou: $error")
      }
      override fun onSetFailure(error: String?) {}
    }, audioConstraints(iceRestart = false))
  }

  private fun flushIceLocked(session: PeerSession) {
    for (candidate in session.pendingIce) {
      try {
        session.pc.addIceCandidate(candidate)
      } catch (_: Throwable) {
      }
    }
    session.pendingIce.clear()
  }

  /** Volume por proximidade: cheio ate 6 m, some aos 25 m (curva suave). */
  private fun applyVolumeLocked(session: PeerSession, distanceM: Float) {
    val volume = when {
      distanceM <= FULL_VOLUME_RANGE_M -> 1.0
      distanceM >= ZERO_VOLUME_RANGE_M -> 0.0
      else -> {
        val t = (distanceM - FULL_VOLUME_RANGE_M) /
          (ZERO_VOLUME_RANGE_M - FULL_VOLUME_RANGE_M)
        val linear = 1.0 - t.toDouble()
        linear * linear // cai mais rapido no fim, igual voz real
      }
    }
    if (session.lastVolume >= 0.0 && kotlin.math.abs(volume - session.lastVolume) < 0.02) {
      return
    }
    session.lastVolume = volume
    try {
      session.remoteAudioTrack?.setVolume(volume)
    } catch (_: Throwable) {
    }
  }

  private fun pollSpeakingLocked() {
    for (session in peers.values) {
      if (!session.connected) continue
      try {
        session.pc.getStats { report ->
          var level = 0.0
          for (stats in report.statsMap.values) {
            if (stats.type == "inbound-rtp") {
              val v = stats.members["audioLevel"]
              if (v is Number) level = max(level, v.toDouble())
            }
          }
          val speaking = level > 0.02 && session.lastVolume > 0.0
          if (speaking != session.speaking) {
            session.speaking = speaking
            notifyChangedLocked()
          }
        }
      } catch (_: Throwable) {
      }
    }
  }

  private fun closeSessionLocked(session: PeerSession) {
    try {
      session.remoteAudioTrack?.setEnabled(false)
    } catch (_: Throwable) {
    }
    try {
      session.pc.close()
    } catch (_: Throwable) {
    }
    try {
      session.pc.dispose()
    } catch (_: Throwable) {
    }
    session.connected = false
    session.speaking = false
  }
}
