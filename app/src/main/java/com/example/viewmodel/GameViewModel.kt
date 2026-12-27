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
    private const val KEY_LAST_ROOM = "redgov_last_room"
    // 2.8: configurações gráficas (separadas do save do jogo)
    private const val KEY_GFX_PRESET = "redgov_gfx_preset"
    private const val KEY_GFX_AUTO = "redgov_gfx_auto"
    private const val KEY_GFX_MOTION_BLUR = "redgov_gfx_motion_blur"
    private const val KEY_GFX_MOTION_BLUR_INTENSITY = "redgov_gfx_motion_blur_intensity"
    // 2.4: save do jogo = mapa da simulacao gravado com este prefixo
    // (redgov_save_cash, redgov_save_bank, redgov_save_ownedCars, ...)
    private const val SAVE_PREFIX = "redgov_save_"
    private val SAVE_KEYS = listOf(
      "cash", "bank", "outfit", "weaponSkin", "ownedHouse", "skill",
      "ownedCars", "posX", "posY", "posZ", "yaw",
      "health", "hunger", "weapon", "ammo", "wanted",
    )
  }

  val world = GhostCityWorld()
  val soundEngine = SoundEffectsEngine()
  val simulation = GameSimulation(world, soundEngine)

  val hudState: StateFlow<HudSnapshot> = simulation.hudState
  val graphicsDiagnostics = simulation.graphicsDiagnostics
  val activeShop: StateFlow<ShopDefinition?> = simulation.activeShop
  val projectedNametags: StateFlow<List<ProjectedNametag>> = simulation.projectedNametags

  private val _activeModal = MutableStateFlow(ActiveModal.NONE)
  val activeModal: StateFlow<ActiveModal> = _activeModal.asStateFlow()

  private val _lastRoom = MutableStateFlow("")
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

    val savedRoom = sharedPrefs.getString(KEY_LAST_ROOM, null)
    if (!savedRoom.isNullOrBlank() && savedRoom.all { it.isDigit() }) {
      _lastRoom.value = savedRoom
    }

    // 2.4: restaura dinheiro/banco/roupa/casa/carros/posicao e liga o
    // salvamento automatico (compra, sono, salario chamam onPersist).
    if (sharedPrefs.contains(SAVE_PREFIX + "cash")) {
      val saved = SAVE_KEYS.mapNotNull { key ->
        sharedPrefs.getString(SAVE_PREFIX + key, null)?.let { key to it }
      }.toMap()
      simulation.loadState(saved)
    }
    simulation.onPersist = { saveGame() }

    // 2.8: restaura preset/automático/motion blur se o jogador já escolheu;
    // sem nada salvo, o padrão por RAM da MainActivity continua valendo.
    val savedPreset = GraphicsPreset.fromSavedName(sharedPrefs.getString(KEY_GFX_PRESET, null))
    if (savedPreset != null) {
      simulation.restoreGraphicsSettings(
        preset = savedPreset,
        auto = sharedPrefs.getBoolean(KEY_GFX_AUTO, true),
        motionBlur = sharedPrefs.getBoolean(KEY_GFX_MOTION_BLUR, true),
        motionBlurIntensityValue = sharedPrefs.getFloat(KEY_GFX_MOTION_BLUR_INTENSITY, 0.5f),
      )
    }
    simulation.onGraphicsSettingsChanged = { preset, auto, motionBlur, intensity ->
      prefs?.edit()
        ?.putString(KEY_GFX_PRESET, preset.name)
        ?.putBoolean(KEY_GFX_AUTO, auto)
        ?.putBoolean(KEY_GFX_MOTION_BLUR, motionBlur)
        ?.putFloat(KEY_GFX_MOTION_BLUR_INTENSITY, intensity)
        ?.apply()
    }
  }

  /** Grava o estado atual da simulacao nas SharedPreferences. */
  fun saveGame() {
    val target = prefs ?: return
    val editor = target.edit()
    for ((key, value) in simulation.saveState()) {
      editor.putString(SAVE_PREFIX + key, value)
    }
    editor.apply()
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
    saveGame()
  }

  fun saveUsername(rawName: String) {
    val clean = simulation.setUsername(rawName)
    prefs?.edit()?.putString(KEY_USERNAME, clean)?.apply()
    closeModals()
  }

  fun createOnlineRoom() {
    simulation.createOnlineRoom()
  }

  fun joinOnlineRoom(code: String) {
    val cleanCode = code.filter { it.isDigit() }.take(6)
    _lastRoom.value = cleanCode
    prefs?.edit()?.putString(KEY_LAST_ROOM, cleanCode)?.apply()
    simulation.joinOnlineRoom(cleanCode)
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

  fun setGraphicsAuto(auto: Boolean) {
    simulation.setGraphicsAuto(auto)
  }

  fun setMotionBlur(enabled: Boolean, intensity: Float) {
    simulation.setMotionBlur(enabled, intensity)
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
    saveGame()
    super.onCleared()
    simulation.disconnectMultiplayer()
  }
}
