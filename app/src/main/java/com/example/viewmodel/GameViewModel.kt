package com.example.viewmodel

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import com.example.engine.graphics.GraphicsPreset
import com.example.game.audio.SoundEffectsEngine
import com.example.game.model.HudSnapshot
import com.example.game.model.ProjectedNametag
import com.example.game.model.ShopDefinition
import com.example.game.model.ShopItem
import com.example.game.simulation.GameSimulation
import com.example.game.world.GhostCityWorld
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ActiveModal {
  NONE,
  INVENTORY,
  GRAPHICS_SETTINGS,
  PAUSE_MENU,
  GLB_IMPORT_GUIDE,
  MULTIPLAYER,
  CHAT,
  USERNAME,
}

class GameViewModel : ViewModel() {
  companion object {
    private const val KEY_USERNAME = "redgov_username"
    private const val KEY_LAST_WS_URL = "redgov_last_ws_url"
    private const val KEY_LAST_ROOM = "redgov_last_room"
  }

  val world = GhostCityWorld()
  val soundEngine = SoundEffectsEngine()
  val simulation = GameSimulation(world, soundEngine)

  val hudState: StateFlow<HudSnapshot> = simulation.hudState
  val activeShop: StateFlow<ShopDefinition?> = simulation.activeShop
  val projectedNametags: StateFlow<List<ProjectedNametag>> = simulation.projectedNametags

  private val _activeModal = MutableStateFlow(ActiveModal.NONE)
  val activeModal: StateFlow<ActiveModal> = _activeModal.asStateFlow()

  private val _lastWsUrl = MutableStateFlow("ws://192.168.1.10:8765")
  val lastWsUrl: StateFlow<String> = _lastWsUrl.asStateFlow()

  private val _lastRoom = MutableStateFlow("REDLAND-1")
  val lastRoom: StateFlow<String> = _lastRoom.asStateFlow()

  private var prefs: SharedPreferences? = null
  private var prefsBound = false

  fun bindPreferences(sharedPrefs: SharedPreferences) {
    if (prefsBound) return
    prefsBound = true
    prefs = sharedPrefs

    val savedName = sharedPrefs.getString(KEY_USERNAME, null)
    if (!savedName.isNullOrBlank()) {
      simulation.setUsername(savedName)
    } else {
      openModal(ActiveModal.USERNAME)
    }

    val savedUrl = sharedPrefs.getString(KEY_LAST_WS_URL, null)
    if (!savedUrl.isNullOrBlank()) {
      _lastWsUrl.value = savedUrl
    }

    val savedRoom = sharedPrefs.getString(KEY_LAST_ROOM, null)
    if (!savedRoom.isNullOrBlank()) {
      _lastRoom.value = savedRoom
    }
  }

  fun openModal(modal: ActiveModal) {
    _activeModal.value = modal
    // Keep simulation unpaused for chat/multiplayer so online world stays live
    val shouldPause = modal == ActiveModal.PAUSE_MENU ||
      modal == ActiveModal.GRAPHICS_SETTINGS ||
      modal == ActiveModal.GLB_IMPORT_GUIDE ||
      modal == ActiveModal.INVENTORY
    simulation.setPaused(shouldPause)
  }

  fun closeModals() {
    _activeModal.value = ActiveModal.NONE
    simulation.closeShop()
    simulation.setPaused(false)
  }

  fun saveUsername(rawName: String) {
    val clean = simulation.setUsername(rawName)
    prefs?.edit()?.putString(KEY_USERNAME, clean)?.apply()
    closeModals()
  }

  fun hostLocalMultiplayer(room: String) {
    val cleanRoom = room.trim().ifBlank { "REDLAND-1" }.take(20)
    _lastRoom.value = cleanRoom
    prefs?.edit()?.putString(KEY_LAST_ROOM, cleanRoom)?.apply()
    simulation.hostLocalMultiplayer(cleanRoom)
  }

  fun joinMultiplayer(url: String, room: String) {
    val cleanUrl = url.trim()
    val cleanRoom = room.trim().ifBlank { "REDLAND-1" }.take(20)
    _lastWsUrl.value = cleanUrl
    _lastRoom.value = cleanRoom
    prefs?.edit()
      ?.putString(KEY_LAST_WS_URL, cleanUrl)
      ?.putString(KEY_LAST_ROOM, cleanRoom)
      ?.apply()
    simulation.joinMultiplayer(cleanUrl, cleanRoom)
  }

  fun disconnectMultiplayer() {
    simulation.disconnectMultiplayer()
  }

  fun sendChatMessage(text: String) {
    simulation.sendChatMessage(text)
  }

  fun setGraphicsPreset(preset: GraphicsPreset) {
    simulation.setGraphicsPreset(preset)
  }

  fun buyItem(item: ShopItem, consumeImmediately: Boolean) {
    simulation.buyShopItem(item, consumeImmediately)
  }

  fun consumeInventoryItem(itemId: String) {
    simulation.consumeFromInventory(itemId)
  }

  fun closeShop() {
    simulation.closeShop()
  }

  override fun onCleared() {
    super.onCleared()
    simulation.disconnectMultiplayer()
  }
}
