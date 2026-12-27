package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
    gameViewModel.simulation.attachVoiceContext(applicationContext)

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
        val graphicsDiagnostics by gameViewModel.graphicsDiagnostics.collectAsStateWithLifecycle()
        val lastRoom by gameViewModel.lastRoom.collectAsStateWithLifecycle()
        var showCover by remember { mutableStateOf(true) }

        // Voz por proximidade (2.5): mic so liga com permissao; negar nao
        // quebra nada (continua ouvindo quem esta perto).
        val micPermissionLauncher = rememberLauncherForActivityResult(
          ActivityResultContracts.RequestPermission()
        ) { granted ->
          if (granted) {
            gameViewModel.simulation.setVoiceMic(true)
          } else {
            gameViewModel.simulation.onVoicePermissionDenied()
          }
        }
        val onToggleVoiceMic: () -> Unit = {
          if (gameViewModel.simulation.isVoiceMicOn()) {
            gameViewModel.simulation.setVoiceMic(false)
          } else if (
            ContextCompat.checkSelfPermission(
              context, Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
          ) {
            gameViewModel.simulation.setVoiceMic(true)
          } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
          }
        }

        val glSurfaceView = remember {
          GhostCitySurfaceView(context, gameViewModel.world, gameViewModel.simulation)
        }

        DisposableEffect(lifecycleOwner, glSurfaceView) {
          val observer = LifecycleEventObserver { _, event ->
            when (event) {
              Lifecycle.Event.ON_RESUME -> glSurfaceView.onResume()
              Lifecycle.Event.ON_PAUSE -> {
                glSurfaceView.onPause()
                gameViewModel.simulation.shutdownVoice() // 2.5: libera mic em background
                gameViewModel.simulation.stopAmbientAudio() // 2.8: ambiente/motor param em background
                gameViewModel.saveGame() // 2.4: salva ao sair/minimizar
              }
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
            onToggleVoiceMic = onToggleVoiceMic,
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
              bankBalance = hud.bankBalance,
              outfitId = hud.outfitId,
              weaponSkinId = gameViewModel.simulation.currentWeaponSkinId(),
              ownedHouseId = gameViewModel.simulation.currentOwnedHouseId(),
              ownedCarIds = gameViewModel.simulation.ownedCarCatalogIdSet(),
              skillLevel = gameViewModel.simulation.currentSkillLevel(),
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
              autoQuality = hud.graphicsAuto,
              motionBlurEnabled = hud.motionBlurEnabled,
              motionBlurIntensity = hud.motionBlurIntensity,
              diagnostics = graphicsDiagnostics,
              onSelectPreset = gameViewModel::setGraphicsPreset,
              onToggleAuto = gameViewModel::setGraphicsAuto,
              onMotionBlurChanged = gameViewModel::setMotionBlur,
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
