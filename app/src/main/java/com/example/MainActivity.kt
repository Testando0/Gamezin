package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.ChatModal
import com.example.ui.ElevatorModal
import com.example.ui.CoverScreen
import com.example.ui.GhostCitySurfaceView
import com.example.ui.GlbImportGuideModal
import com.example.ui.GraphicsSettingsModal
import com.example.ui.HudOverlay
import com.example.ui.InventoryModal
import com.example.ui.MultiplayerModal
import com.example.ui.PauseMenuModal
import com.example.ui.RemotePlayerNametagsOverlay
import com.example.ui.ShopModal
import com.example.ui.UsernameModal
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.GameViewModel

class MainActivity : ComponentActivity() {
  private val gameViewModel: GameViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    gameViewModel.bindPreferences(getPreferences(MODE_PRIVATE))

    val am = getSystemService(ACTIVITY_SERVICE) as? android.app.ActivityManager
    if (am != null) {
      val memInfo = android.app.ActivityManager.MemoryInfo()
      am.getMemoryInfo(memInfo)
      val totalRamMb = memInfo.totalMem / (1024L * 1024L)
      gameViewModel.simulation.initDefaultPresetIfNeeded(totalRamMb)
    }

    setContent {
      MyApplicationTheme {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val hud by gameViewModel.hudState.collectAsStateWithLifecycle()
        val activeShop by gameViewModel.activeShop.collectAsStateWithLifecycle()
        val activeModal by gameViewModel.activeModal.collectAsStateWithLifecycle()
        val nametags by gameViewModel.projectedNametags.collectAsStateWithLifecycle()
        val lastRoom by gameViewModel.lastRoom.collectAsStateWithLifecycle()
        var showCover by remember { mutableStateOf(true) }

        val glSurfaceView = remember {
          GhostCitySurfaceView(context, gameViewModel.world, gameViewModel.simulation)
        }

        DisposableEffect(lifecycleOwner, glSurfaceView) {
          val observer = LifecycleEventObserver { _, event ->
            when (event) {
              Lifecycle.Event.ON_RESUME -> glSurfaceView.onResume()
              Lifecycle.Event.ON_PAUSE -> glSurfaceView.onPause()
              else -> Unit
            }
          }
          lifecycleOwner.lifecycle.addObserver(observer)
          onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        BackHandler(enabled = activeShop != null || activeModal != ActiveModal.NONE) {
          gameViewModel.closeModals()
        }

        Box(modifier = Modifier.fillMaxSize()) {
          AndroidView(
            factory = { glSurfaceView },
            modifier = Modifier.fillMaxSize(),
          )

          RemotePlayerNametagsOverlay(nametags = nametags)

          HudOverlay(
            hud = hud,
            onJoystickMove = gameViewModel.simulation::setJoystick,
            onSprintChanged = gameViewModel.simulation::setSprint,
            onJump = gameViewModel.simulation::queueJump,
            onToggleCrouch = gameViewModel.simulation::toggleCrouch,
            onToggleProne = gameViewModel.simulation::toggleProne,
            onContextualAction = gameViewModel.simulation::triggerContextualAction,
            onShoot = gameViewModel.simulation::shootWeapon,
            onVehicleInput = gameViewModel.simulation::setVehicleControls,
            onHorn = gameViewModel.simulation::triggerHorn,
            onOpenInventory = { gameViewModel.openModal(ActiveModal.INVENTORY) },
            onOpenGraphicsSettings = { gameViewModel.openModal(ActiveModal.GRAPHICS_SETTINGS) },
            onOpenPauseMenu = { gameViewModel.openModal(ActiveModal.PAUSE_MENU) },
            onOpenUsername = { gameViewModel.openModal(ActiveModal.USERNAME) },
            onOpenMultiplayer = { gameViewModel.openModal(ActiveModal.MULTIPLAYER) },
            onOpenChat = { gameViewModel.openModal(ActiveModal.CHAT) },
            onCameraDrag = gameViewModel.simulation::orbitCamera,
          )

          if (hud.elevatorPanelOpen) {
            ElevatorModal(
              currentFloor = hud.elevatorFloor,
              onSelectFloor = gameViewModel.simulation::chooseElevatorFloor,
              onDismiss = gameViewModel.simulation::closeElevatorPanel,
            )
          }

          activeShop?.let { shop ->
            ShopModal(
              shop = shop,
              playerCash = hud.cash,
              playerHunger = hud.hunger,
              onBuy = gameViewModel::buyItem,
              onDismiss = gameViewModel::closeShop,
            )
          }

          when (activeModal) {
            ActiveModal.INVENTORY -> InventoryModal(
              items = hud.inventory,
              hunger = hud.hunger,
              onConsume = gameViewModel::consumeInventoryItem,
              onDismiss = gameViewModel::closeModals,
            )

            ActiveModal.GRAPHICS_SETTINGS -> GraphicsSettingsModal(
              currentPreset = hud.graphicsPreset,
              fps = hud.fps,
              onSelectPreset = gameViewModel::setGraphicsPreset,
              onDismiss = gameViewModel::closeModals,
            )

            ActiveModal.PAUSE_MENU -> PauseMenuModal(
              onResume = gameViewModel::closeModals,
              onOpenMultiplayer = { gameViewModel.openModal(ActiveModal.MULTIPLAYER) },
              onOpenUsername = { gameViewModel.openModal(ActiveModal.USERNAME) },
              onOpenGraphics = { gameViewModel.openModal(ActiveModal.GRAPHICS_SETTINGS) },
              onOpenGlbGuide = { gameViewModel.openModal(ActiveModal.GLB_IMPORT_GUIDE) },
            )

            ActiveModal.GLB_IMPORT_GUIDE -> GlbImportGuideModal(
              onDismiss = { gameViewModel.openModal(ActiveModal.PAUSE_MENU) },
            )

            ActiveModal.USERNAME -> UsernameModal(
              currentUsername = hud.playerName,
              onSave = gameViewModel::saveUsername,
              onDismiss = gameViewModel::closeModals,
            )

            ActiveModal.MULTIPLAYER -> MultiplayerModal(
              hud = hud,
              initialRoom = lastRoom,
              onCreateRoom = gameViewModel::createOnlineRoom,
              onJoinRoom = gameViewModel::joinOnlineRoom,
              onDisconnect = gameViewModel::disconnectMultiplayer,
              onOpenUsername = { gameViewModel.openModal(ActiveModal.USERNAME) },
              onOpenChat = { gameViewModel.openModal(ActiveModal.CHAT) },
              onDismiss = gameViewModel::closeModals,
            )

            ActiveModal.CHAT -> ChatModal(
              hud = hud,
              onSendMessage = gameViewModel::sendChatMessage,
              onOpenMultiplayer = { gameViewModel.openModal(ActiveModal.MULTIPLAYER) },
              onDismiss = gameViewModel::closeModals,
            )

            ActiveModal.NONE -> Unit
          }

          if (showCover) {
            CoverScreen(onEnter = { showCover = false })
          }
        }
      }
    }
  }

  override fun onDestroy() {
    if (isFinishing) {
      gameViewModel.disconnectMultiplayer()
    }
    super.onDestroy()
  }
}
