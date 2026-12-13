package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.model.ContextualAction
import com.example.game.model.HudSnapshot
import com.example.game.model.MarkerKind
import com.example.game.model.ProjectedNametag
import com.example.game.multiplayer.MultiplayerStatus
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudSurfaceDark
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.RedgovCrimson
import com.example.ui.theme.RedgovCyan
import com.example.ui.theme.RedgovEmerald
import com.example.ui.theme.RedgovGold
import com.example.ui.theme.RedgovPink
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RemotePlayerNametagsOverlay(nametags: List<ProjectedNametag>) {
  if (nametags.isEmpty()) return
  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val wPx = constraints.maxWidth.toFloat()
    val hPx = constraints.maxHeight.toFloat()
    for (tag in nametags) {
      val xPx = (tag.normX * wPx).roundToInt()
      val yPx = (tag.normY * hPx).roundToInt()
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
          .widthIn(min = 60.dp, max = 180.dp)
          .layout { measurable, mConstraints ->
            val placeable = measurable.measure(mConstraints.copy(minWidth = 0, minHeight = 0))
            layout(0, 0) {
              placeable.placeRelative(
                x = xPx - placeable.width / 2,
                y = yPx - placeable.height,
              )
            }
          },
      ) {
        if (!tag.chatMessage.isNullOrBlank()) {
          Surface(
            color = Color(0xF0FFFFFF),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.padding(bottom = 3.dp),
          ) {
            Text(
              text = tag.chatMessage,
              color = Color(0xFF121622),
              fontSize = 10.sp,
              fontWeight = FontWeight.Medium,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
          }
        }
        Surface(
          color = Color(0xCC0D1119),
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier.border(1.dp, (if (tag.isHostile) Color(0xFFFF3B47) else RedgovCyan).copy(alpha = 0.9f), RoundedCornerShape(999.dp)),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          ) {
            Box(
              modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (tag.isHostile) Color(0xFFFF3B47) else RedgovEmerald),
            )
            Spacer(modifier = Modifier.width(5.dp))
            if (tag.isSpeaking) {
              Icon(
                imageVector = Icons.Filled.Mic,
                contentDescription = "Falando",
                tint = RedgovEmerald,
                modifier = Modifier.size(13.dp),
              )
              Spacer(modifier = Modifier.width(3.dp))
            }
            Text(
              text = tag.username,
              color = if (tag.isHostile) Color(0xFFFF8A92) else Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
fun HudOverlay(
  hud: HudSnapshot,
  onJoystickMove: (Float, Float) -> Unit,
  onSprintChanged: (Boolean) -> Unit,
  onJump: () -> Unit,
  onToggleCrouch: () -> Unit,
  onToggleProne: () -> Unit,
  onContextualAction: () -> Unit,
  onShoot: () -> Unit,
  onVehicleInput: (gas: Boolean, brake: Boolean, handbrake: Boolean, steer: Float) -> Unit,
  onHorn: () -> Unit,
  onOpenInventory: () -> Unit,
  onOpenGraphicsSettings: () -> Unit,
  onOpenPauseMenu: () -> Unit,
  onOpenUsername: () -> Unit,
  onOpenMultiplayer: () -> Unit,
  onOpenChat: () -> Unit,
  onCameraDrag: (Float, Float) -> Unit,
  onToggleVoiceMic: () -> Unit = {},
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      // Camera multi-toque: arrastar na area livre gira a camera MESMO com o
      // outro dedo no analogico/botoes. Passada Initial observa todos os
      // dedos sem roubar o toque dos controles (zonas excluidas abaixo).
      .pointerInput(Unit) {
        awaitPointerEventScope {
          val cameraPointers = mutableMapOf<Long, Offset>()
          while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            for (change in event.changes) {
              val id = change.id.value
              if (change.pressed) {
                val known = cameraPointers[id]
                if (known == null) {
                  val fx = change.position.x / size.width.coerceAtLeast(1)
                  val fy = change.position.y / size.height.coerceAtLeast(1)
                  val onJoystick = fx < 0.34f && fy > 0.52f
                  val onButtons = fx > 0.70f && fy > 0.40f
                  val onTopHud = fy < 0.20f
                  if (!onJoystick && !onButtons && !onTopHud) {
                    cameraPointers[id] = change.position
                  }
                } else {
                  val dx = change.position.x - known.x
                  val dy = change.position.y - known.y
                  if (dx != 0f || dy != 0f) {
                    onCameraDrag(dx, dy)
                    cameraPointers[id] = change.position
                  }
                }
              } else {
                cameraPointers.remove(id)
              }
            }
          }
        }
      }
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(horizontal = 14.dp, vertical = 10.dp)
  ) {
    // TOP ROW: Player Status Card (Left) + Minimap & System Buttons (Right)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.TopCenter),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.Top,
    ) {
      PlayerStatusCard(hud = hud, onOpenUsername = onOpenUsername)

      // Center-top toast zone (temporary feedback only)
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = 2.dp),
      ) {
        AnimatedVisibility(
          visible = hud.elevatorLabel != null || hud.isSwimming,
          enter = fadeIn(),
          exit = fadeOut(),
        ) {
          Surface(
            color = Color(0xE6101A26),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .padding(top = 4.dp)
              .border(1.dp, RedgovGold.copy(alpha = 0.75f), RoundedCornerShape(10.dp)),
          ) {
            Text(
              text = hud.elevatorLabel ?: "Nadando • vá até a margem para sair",
              color = RedgovGold,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
          }
        }
        AnimatedVisibility(
          visible = hud.multiplayerStatus == MultiplayerStatus.CONNECTED,
          enter = fadeIn(),
          exit = fadeOut(),
        ) {
          Surface(
            color = Color(0xE6101A26),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .padding(top = 4.dp)
              .border(
                1.dp,
                (if (hud.voiceMicOn) RedgovEmerald else RedgovCyan).copy(alpha = 0.75f),
                RoundedCornerShape(10.dp),
              ),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
              Icon(
                imageVector = if (hud.voiceMicOn) Icons.Filled.Mic else Icons.Filled.MicOff,
                contentDescription = null,
                tint = if (hud.voiceMicOn) RedgovEmerald else Color(0xFFFF8A92),
                modifier = Modifier.size(14.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = when {
                  hud.voiceUnavailable -> "Voz indisponivel neste aparelho"
                  hud.voiceNearbyCount > 0 ->
                    "Voz: ouvindo ${hud.voiceNearbyCount} perto" +
                      if (hud.voiceMicOn) " • mic ligado" else " • mic desligado"
                  else -> "Voz por proximidade: ninguem perto" +
                    if (hud.voiceMicOn) " • mic ligado" else ""
                },
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
        AnimatedVisibility(
          visible = hud.toastMessage != null,
          enter = fadeIn(),
          exit = fadeOut(),
        ) {
          Surface(
            color = Color(0xE6221325),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
              .padding(top = 4.dp)
              .border(1.dp, RedgovPink.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
          ) {
            Text(
              text = hud.toastMessage.orEmpty(),
              color = Color.White,
              fontSize = 12.sp,
              fontWeight = FontWeight.Medium,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
          }
        }
      }

      // Top-Right: Circular Minimap + 2x2 Quick System Icons
      Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CircularMinimap(hud = hud)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HudSystemIconButton(
              icon = Icons.Filled.Groups,
              contentDescription = "Multiplayer Online",
              testTag = "multiplayer_button",
              tint = if (hud.multiplayerStatus == MultiplayerStatus.CONNECTED) RedgovEmerald else Color.White,
              onClick = onOpenMultiplayer,
            )
            HudSystemIconButton(
              icon = Icons.AutoMirrored.Filled.Chat,
              contentDescription = "Chat da Cidade",
              testTag = "chat_button",
              tint = if (hud.chatMessages.isNotEmpty()) RedgovCyan else Color.White,
              onClick = onOpenChat,
            )
            HudSystemIconButton(
              icon = if (hud.voiceMicOn) Icons.Filled.Mic else Icons.Filled.MicOff,
              contentDescription = if (hud.voiceMicOn) "Desligar microfone" else "Ligar microfone (voz por proximidade)",
              testTag = "voice_mic_button",
              tint = when {
                hud.voiceUnavailable -> Color(0xFF8A8F98)
                hud.voiceMicOn -> RedgovEmerald
                else -> Color(0xFFFF8A92)
              },
              onClick = onToggleVoiceMic,
            )
          }

          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HudSystemIconButton(
              icon = Icons.Filled.Tune,
              contentDescription = "Configurações Gráficas",
              testTag = "graphics_settings_button",
              onClick = onOpenGraphicsSettings,
            )
            HudSystemIconButton(
              icon = Icons.Filled.Pause,
              contentDescription = "Menu e Pausa",
              testTag = "pause_menu_button",
              onClick = onOpenPauseMenu,
            )
          }
        }
      }
    }

    // BOTTOM ROW: Left Controls (Joystick / Steering) + Right Controls (Action / Driving)
    if (!hud.isInVehicle) {
      // ON FOOT CONTROLS
      Box(
        modifier = Modifier
          .align(Alignment.BottomStart)
          .padding(bottom = 4.dp, start = 4.dp)
      ) {
        VirtualJoystick(onMove = onJoystickMove)
      }

      OnFootActionCluster(
        hud = hud,
        onSprintChanged = onSprintChanged,
        onJump = onJump,
        onToggleCrouch = onToggleCrouch,
        onToggleProne = onToggleProne,
        onContextualAction = onContextualAction,
        onShoot = onShoot,
        onOpenInventory = onOpenInventory,
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(bottom = 4.dp, end = 4.dp),
      )
    } else {
      // VEHICLE DRIVING CONTROLS
      VehicleDrivingControls(
        hud = hud,
        onVehicleInput = onVehicleInput,
        onHorn = onHorn,
        onExitVehicle = onContextualAction,
        onNitroChanged = onSprintChanged,
      )
    }
  }
}

@Composable
private fun PlayerStatusCard(
  hud: HudSnapshot,
  onOpenUsername: () -> Unit,
) {
  Surface(
    color = HudSurfaceDark,
    shape = RoundedCornerShape(14.dp),
    modifier = Modifier
      .widthIn(min = 225.dp, max = 268.dp)
      .clip(RoundedCornerShape(14.dp))
      .border(1.dp, HudBorder, RoundedCornerShape(14.dp))
      .clickable(onClick = onOpenUsername)
      .testTag("edit_username_button"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Stylized Character Avatar Badge
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(42.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(
            Brush.linearGradient(listOf(Color(0xFF28344E), Color(0xFF1A2234)))
          )
          .border(1.5.dp, RedgovPink.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
      ) {
        Icon(
          imageVector = Icons.Filled.Person,
          contentDescription = "Alterar Username",
          tint = Color(0xFFF3C6A5),
          modifier = Modifier.size(26.dp),
        )
      }

      Spacer(modifier = Modifier.width(10.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
          ) {
            Text(
              text = hud.playerName,
              color = RedgovPink,
              fontSize = 12.sp,
              fontWeight = FontWeight.ExtraBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("player_username_text"),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = Icons.Filled.Edit,
              contentDescription = "Editar Nome",
              tint = HudTextSecondary,
              modifier = Modifier.size(11.dp),
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "R$ ${hud.cash}",
            color = RedgovGold,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag("player_cash_text"),
          )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Health bar
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = "Vida",
            tint = RedgovCrimson,
            modifier = Modifier.size(12.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          LinearProgressIndicator(
            progress = { (hud.health / 100f).coerceIn(0f, 1f) },
            color = RedgovEmerald,
            trackColor = Color(0x33FFFFFF),
            modifier = Modifier
              .weight(1f)
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp)),
          )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Hunger bar (Fome 0% - 100%)
        val hungerLow = hud.hunger < 22f
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Fastfood,
            contentDescription = "Fome",
            tint = if (hungerLow) RedgovCrimson else RedgovGold,
            modifier = Modifier.size(12.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          LinearProgressIndicator(
            progress = { (hud.hunger / 100f).coerceIn(0f, 1f) },
            color = if (hungerLow) RedgovCrimson else RedgovGold,
            trackColor = Color(0x33FFFFFF),
            modifier = Modifier
              .weight(1f)
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp)),
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = "${hud.hunger.toInt()}%",
            color = if (hungerLow) RedgovCrimson else HudTextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }

        if (hud.hasWeapon) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "${hud.weaponName} • ${hud.ammo} balas",
            color = RedgovCrimson,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
          )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.AccountBalance,
            contentDescription = "Banco",
            tint = RedgovCyan,
            modifier = Modifier.size(12.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = "Banco: R$ ${hud.bankBalance}",
            color = RedgovCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag("player_bank_text"),
          )
          hud.ownedHouseName?.let { houseName ->
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
              imageVector = Icons.Filled.Home,
              contentDescription = "Sua casa",
              tint = RedgovEmerald,
              modifier = Modifier.size(12.dp),
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
              text = houseName,
              color = RedgovEmerald,
              fontSize = 10.sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CircularMinimap(hud: HudSnapshot) {
  val arrowPath = remember { Path() }
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(106.dp)
      .clip(CircleShape)
      .background(Color(0xD815202B))
      .border(2.dp, Color(0x77FFFFFF), CircleShape),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val radius = size.minDimension * 0.5f
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val worldToMap = radius / 88f

      // Rotate radar relative to camera yaw so up = camera look direction
      rotate(degrees = hud.cameraYawDeg, pivot = Offset(cx, cy)) {
        fun mapPt(wx: Float, wz: Float): Offset {
          val dx = (wx - hud.playerX) * worldToMap
          val dz = (wz - hud.playerZ) * worldToMap
          return Offset(cx + dx, cy + dz)
        }

        // Streets background grid
        val plazaCenter = mapPt(0f, 0f)
        val plazaSize = 48f * worldToMap
        drawRect(
          color = Color(0xFF2E5C3E),
          topLeft = Offset(plazaCenter.x - plazaSize * 0.5f, plazaCenter.y - plazaSize * 0.5f),
          size = Size(plazaSize, plazaSize),
        )
        // Cross paths in plaza & Chafariz fountain dot
        val pathW = 7.4f * worldToMap
        drawRect(
          color = Color(0xFF7B8B9C),
          topLeft = Offset(plazaCenter.x - pathW * 0.5f, plazaCenter.y - plazaSize * 0.5f),
          size = Size(pathW, plazaSize),
        )
        val crossTop = mapPt(0f, 3.8f).y - pathW * 0.5f
        drawRect(
          color = Color(0xFF7B8B9C),
          topLeft = Offset(plazaCenter.x - plazaSize * 0.5f, crossTop),
          size = Size(plazaSize, pathW),
        )
        val fountainPt = mapPt(0f, 3.8f)
        drawCircle(color = RedgovCyan.copy(alpha = 0.75f), radius = 4.2f, center = fountainPt)

        // Shops, Monument & city markers (cidades longe grudam na borda)
        for (m in hud.minimapShops) {
          var pt = mapPt(m.x, m.z)
          if (m.kind == MarkerKind.CITY || m.kind == MarkerKind.HOME ||
            m.kind == MarkerKind.HOUSE || m.kind == MarkerKind.DEALERSHIP
          ) {
            val dx = pt.x - cx
            val dy = pt.y - cy
            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
            val maxDist = radius - 7f
            if (dist > maxDist && dist > 0f) {
              pt = Offset(cx + dx / dist * maxDist, cy + dy / dist * maxDist)
            }
          }
          val col = when (m.kind) {
            MarkerKind.MONUMENT -> RedgovPink
            MarkerKind.CITY -> RedgovEmerald
            MarkerKind.HOME -> RedgovEmerald
            MarkerKind.HOUSE -> Color(0xFFFF9F43)
            MarkerKind.DEALERSHIP -> RedgovCyan
            else -> RedgovGold
          }
          val markerRadius = when (m.kind) {
            MarkerKind.HOME, MarkerKind.DEALERSHIP -> 5.2f
            MarkerKind.SHOP -> 3.8f
            else -> 4.5f
          }
          drawCircle(color = col, radius = markerRadius, center = pt)
          if (m.kind == MarkerKind.HOME) {
            drawCircle(color = Color.White, radius = 2.0f, center = pt)
          }
        }

        // Vehicles
        for (v in hud.minimapVehicles) {
          val pt = mapPt(v.x, v.z)
          drawCircle(color = RedgovCyan, radius = 3.0f, center = pt)
        }

        // NPCs
        for (n in hud.minimapNpcs) {
          val pt = mapPt(n.x, n.z)
          drawCircle(color = Color(0xAAFFFFFF), radius = 2.0f, center = pt)
        }

        // Remote Multiplayer Players
        for (rp in hud.minimapRemotePlayers) {
          val pt = mapPt(rp.x, rp.z)
          drawCircle(color = Color.White, radius = 4.6f, center = pt)
          drawCircle(color = RedgovPink, radius = 3.2f, center = pt)
        }
      }

      // Center player directional arrow
      val playerRelYaw = -hud.playerYawDeg + hud.cameraYawDeg + 180f
      rotate(degrees = playerRelYaw, pivot = Offset(cx, cy)) {
        arrowPath.reset()
        arrowPath.moveTo(cx, cy - 8f)
        arrowPath.lineTo(cx + 5.5f, cy + 6f)
        arrowPath.lineTo(cx, cy + 2.5f)
        arrowPath.lineTo(cx - 5.5f, cy + 6f)
        arrowPath.close()
        drawPath(arrowPath, color = Color.White)
      }

      // Outer compass ring
      drawCircle(color = Color(0x44FFFFFF), radius = radius - 1f, style = Stroke(width = 2f))
    }

    // North indicator & Redland time badge
    Text(
      text = "N",
      color = RedgovEmerald,
      fontSize = 10.sp,
      fontWeight = FontWeight.Bold,
      modifier = Modifier
        .align(Alignment.TopCenter)
        .padding(top = 3.dp),
    )
    Surface(
      color = Color(0xCC0D1119),
      shape = RoundedCornerShape(6.dp),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 5.dp),
    ) {
      Text(
        text = "REDLAND",
        color = Color.White,
        fontSize = 8.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
      )
    }
  }
}

@Composable
private fun HudSystemIconButton(
  icon: ImageVector,
  contentDescription: String,
  testTag: String,
  tint: Color = Color.White,
  onClick: () -> Unit,
) {
  IconButton(
    onClick = onClick,
    modifier = Modifier
      .size(48.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(HudSurfaceDark)
      .border(1.dp, HudBorder, RoundedCornerShape(12.dp))
      .testTag(testTag),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = contentDescription,
      tint = tint,
      modifier = Modifier.size(22.dp),
    )
  }
}

@Composable
fun VirtualJoystick(
  onMove: (Float, Float) -> Unit,
) {
  var thumbOffset by remember { mutableStateOf(Offset.Zero) }
  val maxRadiusPx = 115f

  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .size(124.dp)
        .testTag("virtual_joystick")
        .pointerInput(Unit) {
          detectDragGestures(
            onDragEnd = {
              thumbOffset = Offset.Zero
              onMove(0f, 0f)
            },
            onDragCancel = {
              thumbOffset = Offset.Zero
              onMove(0f, 0f)
            },
            onDrag = { change, dragAmount ->
              change.consume()
              val next = thumbOffset + dragAmount
              val dist = hypot(next.x, next.y)
              val clamped = if (dist > maxRadiusPx) {
                Offset(next.x / dist * maxRadiusPx, next.y / dist * maxRadiusPx)
              } else {
                next
              }
              thumbOffset = clamped
              // Convert screen Y down to game forward Y up
              onMove(clamped.x / maxRadiusPx, -clamped.y / maxRadiusPx)
            },
          )
        },
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val r = size.minDimension * 0.46f

        // Outer dark ring
        drawCircle(color = Color(0x88141A24), radius = r, center = center)
        drawCircle(color = Color(0x55FFFFFF), radius = r, center = center, style = Stroke(width = 2.5f))
        drawCircle(color = Color(0x33FFFFFF), radius = r * 0.55f, center = center, style = Stroke(width = 1.5f))

        // Glowing golden thumbstick (matches Redland screenshot!)
        val thumbCenter = center + thumbOffset * 0.42f
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFE58F), RedgovGold, Color(0xFFD4921D)),
            center = thumbCenter,
            radius = 28f,
          ),
          radius = 26f,
          center = thumbCenter,
        )
        drawCircle(color = Color.White.copy(alpha = 0.85f), radius = 26f, center = thumbCenter, style = Stroke(width = 2f))
      }
    }
    Text(
      text = "MOVER",
      color = Color(0xCCFFFFFF),
      fontSize = 10.sp,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
private fun OnFootActionCluster(
  hud: HudSnapshot,
  onSprintChanged: (Boolean) -> Unit,
  onJump: () -> Unit,
  onToggleCrouch: () -> Unit,
  onToggleProne: () -> Unit,
  onContextualAction: () -> Unit,
  onShoot: () -> Unit,
  onOpenInventory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.End,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Botao ATIRAR (arma comprada na Loja de Armas)
    Row(
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ActionCircleButton(
        icon = Icons.Filled.MyLocation,
        label = if (hud.hasWeapon) "ATIRAR ${hud.ammo}" else "ATIRAR",
        active = hud.hasWeapon,
        accentColor = RedgovCrimson,
        sizeDp = 66,
        testTag = "shoot_button",
        onClick = onShoot,
      )
    }

    // Top row: Backpack, Contextual Action (glowing when active!), Jump
    Row(
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ActionCircleButton(
        icon = Icons.Filled.Backpack,
        label = if (hud.inventory.isEmpty()) "MOCHILA" else "BOLSA (${hud.inventory.sumOf { it.quantity }})",
        active = hud.inventory.isNotEmpty(),
        accentColor = RedgovCyan,
        testTag = "inventory_button",
        onClick = onOpenInventory,
      )

      val actionLabel = when (hud.contextualAction) {
        is ContextualAction.EnterVehicle -> "ENTRAR"
        is ContextualAction.TalkShopClerk -> "COMPRAR"
        is ContextualAction.ExitVehicle -> "SAIR"
        is ContextualAction.SitOnBench -> "SENTAR"
        is ContextualAction.StandUpFromBench -> "LEVANTAR"
        is ContextualAction.UseInteractPoint -> (hud.contextualAction as ContextualAction.UseInteractPoint).label
        ContextualAction.None -> "AÇÃO"
      }
      val actionIcon = when (hud.contextualAction) {
        is ContextualAction.EnterVehicle -> Icons.Filled.DirectionsCar
        is ContextualAction.TalkShopClerk -> Icons.Filled.Storefront
        is ContextualAction.ExitVehicle -> Icons.Filled.ExitToApp
        is ContextualAction.SitOnBench -> Icons.Filled.EventSeat
        is ContextualAction.StandUpFromBench -> Icons.Filled.ArrowUpward
        is ContextualAction.UseInteractPoint -> Icons.Filled.TouchApp
        ContextualAction.None -> Icons.Filled.TouchApp
      }
      val hasAction = hud.contextualAction != ContextualAction.None
      val actionAccent = when (hud.contextualAction) {
        is ContextualAction.TalkShopClerk -> RedgovPink
        is ContextualAction.SitOnBench -> RedgovEmerald
        is ContextualAction.StandUpFromBench -> RedgovCyan
        is ContextualAction.UseInteractPoint -> RedgovEmerald
        else -> RedgovGold
      }

      ActionCircleButton(
        icon = actionIcon,
        label = actionLabel,
        active = hasAction,
        accentColor = actionAccent,
        sizeDp = 62,
        testTag = "contextual_action_button",
        onClick = onContextualAction,
      )

      ActionCircleButton(
        icon = Icons.Filled.ArrowUpward,
        label = "PULAR",
        active = false,
        accentColor = Color.White,
        testTag = "jump_button",
        onClick = onJump,
      )
    }

    // Bottom row: Prone, Crouch, Sprint (hold)
    Row(
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ActionCircleButton(
        icon = Icons.Filled.Hotel,
        label = "DEITAR",
        active = hud.isProne,
        accentColor = RedgovCyan,
        testTag = "prone_button",
        onClick = onToggleProne,
      )

      ActionCircleButton(
        icon = Icons.Filled.KeyboardDoubleArrowDown,
        label = "AGACHAR",
        active = hud.isCrouching,
        accentColor = RedgovGold,
        testTag = "crouch_button",
        onClick = onToggleCrouch,
      )

      HoldCircleButton(
        icon = Icons.AutoMirrored.Filled.DirectionsRun,
        label = "CORRER",
        active = hud.isSprinting,
        accentColor = RedgovEmerald,
        testTag = "sprint_button",
        onHoldChanged = onSprintChanged,
      )
    }
  }
}

@Composable
private fun VehicleDrivingControls(
  hud: HudSnapshot,
  onVehicleInput: (gas: Boolean, brake: Boolean, handbrake: Boolean, steer: Float) -> Unit,
  onHorn: () -> Unit,
  onExitVehicle: () -> Unit,
  onNitroChanged: (Boolean) -> Unit,
) {
  var leftHeld by remember { mutableStateOf(false) }
  var rightHeld by remember { mutableStateOf(false) }
  var gasHeld by remember { mutableStateOf(false) }
  var brakeHeld by remember { mutableStateOf(false) }
  var handbrakeHeld by remember { mutableStateOf(false) }
  var nitroHeld by remember { mutableStateOf(false) }

  LaunchedEffect(leftHeld, rightHeld, gasHeld, brakeHeld, handbrakeHeld) {
    val steer = (if (rightHeld) 1f else 0f) - (if (leftHeld) 1f else 0f)
    onVehicleInput(gasHeld, brakeHeld, handbrakeHeld, steer)
  }

  Box(modifier = Modifier.fillMaxSize()) {
    // Bottom-Left: Steering Left / Right pads
    Row(
      modifier = Modifier
        .align(Alignment.BottomStart)
        .padding(start = 6.dp, bottom = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      HoldCircleButton(
        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
        label = "ESQ",
        active = leftHeld,
        accentColor = RedgovCyan,
        sizeDp = 64,
        testTag = "steer_left_button",
        onHoldChanged = { leftHeld = it },
      )
      HoldCircleButton(
        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        label = "DIR",
        active = rightHeld,
        accentColor = RedgovCyan,
        sizeDp = 64,
        testTag = "steer_right_button",
        onHoldChanged = { rightHeld = it },
      )
    }

    // Bottom-Center: Digital Speedometer
    Surface(
      color = HudSurfaceDark,
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 8.dp)
        .border(1.dp, HudBorder, RoundedCornerShape(14.dp)),
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
      ) {
        Text(
          text = "${hud.vehicleSpeedKmh} KM/H",
          color = RedgovGold,
          fontSize = 18.sp,
          fontWeight = FontWeight.ExtraBold,
        )
        Text(
          text = hud.vehicleName,
          color = HudTextSecondary,
          fontSize = 10.sp,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.LocalGasStation,
            contentDescription = "Combustível",
            tint = if (hud.vehicleFuel < 15f) RedgovCrimson else RedgovGold,
            modifier = Modifier.size(12.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          LinearProgressIndicator(
            progress = { (hud.vehicleFuel / 100f).coerceIn(0f, 1f) },
            color = if (hud.vehicleFuel < 15f) RedgovCrimson else RedgovGold,
            trackColor = Color(0x33FFFFFF),
            modifier = Modifier
              .width(92.dp)
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp)),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = "${hud.vehicleFuel.toInt()}%",
            color = HudTextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
          )
        }
        if (hud.isSportsCar) {
          Spacer(modifier = Modifier.height(3.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Bolt,
              contentDescription = "Nitro",
              tint = RedgovCyan,
              modifier = Modifier.size(12.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            LinearProgressIndicator(
              progress = { (hud.vehicleNitro / 100f).coerceIn(0f, 1f) },
              color = RedgovCyan,
              trackColor = Color(0x33FFFFFF),
              modifier = Modifier
                .width(92.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "NITRO",
              color = RedgovCyan,
              fontSize = 9.sp,
              fontWeight = FontWeight.ExtraBold,
            )
          }
        }
        if (hud.vehicleDamage > 5f) {
          Spacer(modifier = Modifier.height(3.dp))
          Text(
            text = "Avaria ${hud.vehicleDamage.toInt()}% — oficina conserta",
            color = RedgovCrimson,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }

    // Bottom-Right: Horn, Exit, Handbrake, Brake/Reverse, Accelerate
    Column(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(end = 6.dp, bottom = 6.dp),
      horizontalAlignment = Alignment.End,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (hud.isSportsCar) {
          HoldCircleButton(
            icon = Icons.Filled.Bolt,
            label = "NITRO",
            active = nitroHeld,
            accentColor = RedgovCyan,
            sizeDp = 58,
            testTag = "nitro_button",
            onHoldChanged = {
              nitroHeld = it
              onNitroChanged(it)
            },
          )
        }
        ActionCircleButton(
          icon = Icons.Filled.Campaign,
          label = "BUZINA",
          active = false,
          accentColor = RedgovGold,
          testTag = "horn_button",
          onClick = onHorn,
        )
        ActionCircleButton(
          icon = Icons.Filled.ExitToApp,
          label = "SAIR",
          active = true,
          accentColor = RedgovPink,
          testTag = "exit_vehicle_button",
          onClick = onExitVehicle,
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HoldCircleButton(
          icon = Icons.Filled.GraphicEq,
          label = "MÃO",
          active = handbrakeHeld,
          accentColor = RedgovCrimson,
          sizeDp = 54,
          testTag = "handbrake_button",
          onHoldChanged = { handbrakeHeld = it },
        )
        HoldCircleButton(
          icon = Icons.Filled.ArrowDownward,
          label = "FREAR/RÉ",
          active = brakeHeld,
          accentColor = RedgovCrimson,
          sizeDp = 58,
          testTag = "brake_button",
          onHoldChanged = { brakeHeld = it },
        )
        HoldCircleButton(
          icon = Icons.Filled.ArrowUpward,
          label = "ACELERAR",
          active = gasHeld,
          accentColor = RedgovEmerald,
          sizeDp = 64,
          testTag = "gas_button",
          onHoldChanged = { gasHeld = it },
        )
      }
    }
  }
}

@Composable
private fun ActionCircleButton(
  icon: ImageVector,
  label: String,
  active: Boolean,
  accentColor: Color,
  sizeDp: Int = 54,
  testTag: String,
  onClick: () -> Unit,
) {
  val bg = if (active) accentColor.copy(alpha = 0.30f) else HudSurfaceDark
  val border = if (active) accentColor else HudBorder
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(sizeDp.dp)
      .clip(CircleShape)
      .background(bg)
      .border(1.5.dp, border, CircleShape)
      .clickable(onClick = onClick)
      .testTag(testTag),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (active) accentColor else Color.White,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = label,
        color = Color.White,
        fontSize = 8.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun HoldCircleButton(
  icon: ImageVector,
  label: String,
  active: Boolean,
  accentColor: Color,
  sizeDp: Int = 54,
  testTag: String,
  onHoldChanged: (Boolean) -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()

  LaunchedEffect(isPressed) {
    onHoldChanged(isPressed)
  }
  DisposableEffect(Unit) {
    onDispose { onHoldChanged(false) }
  }

  val lit = isPressed || active
  val bg = if (lit) accentColor.copy(alpha = 0.34f) else HudSurfaceDark
  val border = if (lit) accentColor else HudBorder

  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(sizeDp.dp)
      .clip(CircleShape)
      .background(bg)
      .border(1.5.dp, border, CircleShape)
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = {},
      )
      .testTag(testTag),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (lit) accentColor else Color.White,
        modifier = Modifier.size(21.dp),
      )
      Text(
        text = label,
        color = Color.White,
        fontSize = 8.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
      )
    }
  }
}
