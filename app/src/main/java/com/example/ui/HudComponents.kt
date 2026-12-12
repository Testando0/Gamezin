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
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocationOn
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
import androidx.compose.ui.graphics.luminance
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
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.RedgovCrimson
import com.example.ui.theme.RedgovCyan
import com.example.ui.theme.RedgovEmerald
import com.example.ui.theme.RedgovGold
import com.example.ui.theme.RedgovPink
import com.example.ui.theme.RioDeepTeal
import com.example.ui.theme.RioSand
import com.example.ui.theme.RioSea
import com.example.ui.theme.RioSun
import com.example.ui.theme.RioTeal
import kotlin.math.hypot
import kotlin.math.roundToInt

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
          color = if (tag.isHostile) Color(0xCC4A0E16) else RioDeepTeal.copy(alpha = 0.82f),
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier.border(1.5.dp, (if (tag.isHostile) Color(0xFFFF3B47) else RioSea).copy(alpha = 0.95f), RoundedCornerShape(999.dp)),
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

      // Center-top: area atual (pilula Rio) + toast logo abaixo
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = 2.dp),
      ) {
        Surface(
          color = RioDeepTeal.copy(alpha = 0.78f),
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier.border(1.5.dp, Color.White.copy(alpha = 0.75f), RoundedCornerShape(999.dp)),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.LocationOn,
              contentDescription = "Area atual",
              tint = RioSun,
              modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = hud.currentAreaName,
              color = Color.White,
              fontSize = 12.sp,
              fontWeight = FontWeight.ExtraBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        AnimatedVisibility(
          visible = hud.toastMessage != null,
          enter = fadeIn(),
          exit = fadeOut(),
        ) {
          Surface(
            color = RioTeal.copy(alpha = 0.92f),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
              .padding(top = 6.dp)
              .border(1.5.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(999.dp)),
          ) {
            Text(
              text = hud.toastMessage.orEmpty(),
              color = Color.White,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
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
      )
    }
  }
}

@Composable
private fun PlayerStatusCard(
  hud: HudSnapshot,
  onOpenUsername: () -> Unit,
) {
  val cardShape = RoundedCornerShape(28.dp)
  Box(
    modifier = Modifier
      .widthIn(min = 232.dp, max = 276.dp)
      .clip(cardShape)
      .background(
        Brush.linearGradient(
          listOf(RioDeepTeal.copy(alpha = 0.88f), RioTeal.copy(alpha = 0.72f)),
        ),
      )
      .border(1.5.dp, Color.White.copy(alpha = 0.75f), cardShape)
      .clickable(onClick = onOpenUsername)
      .testTag("edit_username_button"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Avatar circular teal -> turquesa com anel amarelo-sol
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(44.dp)
          .clip(CircleShape)
          .background(Brush.linearGradient(listOf(RioTeal, RioSea)))
          .border(2.dp, RioSun, CircleShape),
      ) {
        Icon(
          imageVector = Icons.Filled.Person,
          contentDescription = "Alterar Username",
          tint = Color.White,
          modifier = Modifier.size(27.dp),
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
              color = Color.White,
              fontSize = 13.sp,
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
          // Dinheiro em pilula amarela com texto escuro
          Surface(color = RioSun, shape = RoundedCornerShape(999.dp)) {
            Text(
              text = "R$ ${hud.cash}",
              color = Color(0xFF3A2A00),
              fontSize = 12.sp,
              fontWeight = FontWeight.ExtraBold,
              maxLines = 1,
              modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("player_cash_text"),
            )
          }
        }

        Spacer(modifier = Modifier.height(5.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = "Vida",
            tint = Color(0xFFFF8A92),
            modifier = Modifier.size(13.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          LinearProgressIndicator(
            progress = { (hud.health / 100f).coerceIn(0f, 1f) },
            color = RedgovEmerald,
            trackColor = Color(0x55FFFFFF),
            modifier = Modifier
              .weight(1f)
              .height(9.dp)
              .clip(RoundedCornerShape(999.dp)),
          )
        }

        Spacer(modifier = Modifier.height(5.dp))

        val hungerLow = hud.hunger < 22f
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Fastfood,
            contentDescription = "Fome",
            tint = if (hungerLow) RedgovCrimson else RioSun,
            modifier = Modifier.size(13.dp),
          )
          Spacer(modifier = Modifier.width(5.dp))
          LinearProgressIndicator(
            progress = { (hud.hunger / 100f).coerceIn(0f, 1f) },
            color = if (hungerLow) RedgovCrimson else RioSun,
            trackColor = Color(0x55FFFFFF),
            modifier = Modifier
              .weight(1f)
              .height(9.dp)
              .clip(RoundedCornerShape(999.dp)),
          )
          Spacer(modifier = Modifier.width(5.dp))
          Text(
            text = "${hud.hunger.toInt()}%",
            color = if (hungerLow) Color(0xFFFF8A92) else Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
          )
        }

        if (hud.hasWeapon) {
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "${hud.weaponName} \u2022 ${hud.ammo} balas",
            color = Color(0xFFFF8A92),
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
          )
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
      .background(
        Brush.radialGradient(listOf(Color(0xE60A6B74), Color(0xE6063A40))),
      )
      .border(3.dp, Color.White.copy(alpha = 0.9f), CircleShape),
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
          color = Color(0xFF2FA84F),
          topLeft = Offset(plazaCenter.x - plazaSize * 0.5f, plazaCenter.y - plazaSize * 0.5f),
          size = Size(plazaSize, plazaSize),
        )
        // Cross paths in plaza & Chafariz fountain dot
        val pathW = 7.4f * worldToMap
        drawRect(
          color = RioSand,
          topLeft = Offset(plazaCenter.x - pathW * 0.5f, plazaCenter.y - plazaSize * 0.5f),
          size = Size(pathW, plazaSize),
        )
        val crossTop = mapPt(0f, 3.8f).y - pathW * 0.5f
        drawRect(
          color = RioSand,
          topLeft = Offset(plazaCenter.x - plazaSize * 0.5f, crossTop),
          size = Size(plazaSize, pathW),
        )
        val fountainPt = mapPt(0f, 3.8f)
        drawCircle(color = Color.White, radius = 5.2f, center = fountainPt)
        drawCircle(color = RioSea, radius = 4.2f, center = fountainPt)

        // Shops & Monument markers
        for (m in hud.minimapShops) {
          val pt = mapPt(m.x, m.z)
          val col = if (m.kind == MarkerKind.MONUMENT) RedgovPink else RioSun
          val mr = if (m.kind == MarkerKind.MONUMENT) 4.5f else 3.8f
          drawCircle(color = Color.White, radius = mr + 1.4f, center = pt)
          drawCircle(color = col, radius = mr, center = pt)
        }

        // Vehicles
        for (v in hud.minimapVehicles) {
          val pt = mapPt(v.x, v.z)
          drawCircle(color = Color.White, radius = 4.0f, center = pt)
          drawCircle(color = RioSea, radius = 3.0f, center = pt)
        }

        // NPCs
        for (n in hud.minimapNpcs) {
          val pt = mapPt(n.x, n.z)
          drawCircle(color = RioDeepTeal, radius = 2.8f, center = pt)
          drawCircle(color = Color.White, radius = 2.0f, center = pt)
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
        drawPath(arrowPath, color = RioSun)
        drawPath(arrowPath, color = Color.White, style = Stroke(width = 1.6f))
      }

      // Outer compass ring
      drawCircle(color = RioTeal.copy(alpha = 0.9f), radius = radius - 4f, style = Stroke(width = 2.5f))
    }

    // Anel interno teal sobre o mapa (moldura dupla com o anel branco externo)
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(3.dp)
        .border(2.dp, RioTeal, CircleShape),
    )

    // North indicator & Redland time badge
    Text(
      text = "N",
      color = RioSun,
      fontSize = 11.sp,
      fontWeight = FontWeight.ExtraBold,
      modifier = Modifier
        .align(Alignment.TopCenter)
        .padding(top = 3.dp),
    )
    Surface(
      color = RioTeal.copy(alpha = 0.95f),
      shape = RoundedCornerShape(999.dp),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 5.dp),
    ) {
      Text(
        text = "REDLAND",
        color = RioSun,
        fontSize = 8.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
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
      .clip(CircleShape)
      .background(RioDeepTeal.copy(alpha = 0.72f))
      .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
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

        // Anel externo branco/teal translucido
        drawCircle(color = RioDeepTeal.copy(alpha = 0.45f), radius = r, center = center)
        drawCircle(color = Color.White.copy(alpha = 0.9f), radius = r, center = center, style = Stroke(width = 3f))
        drawCircle(color = RioTeal.copy(alpha = 0.85f), radius = r - 4f, center = center, style = Stroke(width = 2.5f))
        drawCircle(color = Color.White.copy(alpha = 0.45f), radius = r * 0.55f, center = center, style = Stroke(width = 1.5f))

        // Thumb amarelo-sol com anel teal
        val thumbCenter = center + thumbOffset * 0.42f
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(RioSand, RioSun, Color(0xFFF0A818)),
            center = thumbCenter,
            radius = 28f,
          ),
          radius = 26f,
          center = thumbCenter,
        )
        drawCircle(color = RioTeal, radius = 26f, center = thumbCenter, style = Stroke(width = 3f))
        drawCircle(color = Color.White.copy(alpha = 0.9f), radius = 22.5f, center = thumbCenter, style = Stroke(width = 1.5f))
      }
    }
    Text(
      text = "MOVER",
      color = Color.White,
      fontSize = 10.sp,
      fontWeight = FontWeight.ExtraBold,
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
        ContextualAction.None -> "AÇÃO"
      }
      val actionIcon = when (hud.contextualAction) {
        is ContextualAction.EnterVehicle -> Icons.Filled.DirectionsCar
        is ContextualAction.TalkShopClerk -> Icons.Filled.Storefront
        is ContextualAction.ExitVehicle -> Icons.Filled.ExitToApp
        is ContextualAction.SitOnBench -> Icons.Filled.EventSeat
        is ContextualAction.StandUpFromBench -> Icons.Filled.ArrowUpward
        ContextualAction.None -> Icons.Filled.TouchApp
      }
      val hasAction = hud.contextualAction != ContextualAction.None
      val actionAccent = when (hud.contextualAction) {
        is ContextualAction.TalkShopClerk -> RedgovPink
        is ContextualAction.SitOnBench -> RedgovEmerald
        is ContextualAction.StandUpFromBench -> RedgovCyan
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
) {
  var leftHeld by remember { mutableStateOf(false) }
  var rightHeld by remember { mutableStateOf(false) }
  var gasHeld by remember { mutableStateOf(false) }
  var brakeHeld by remember { mutableStateOf(false) }
  var handbrakeHeld by remember { mutableStateOf(false) }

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
      color = RioDeepTeal.copy(alpha = 0.85f),
      shape = RoundedCornerShape(999.dp),
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 8.dp)
        .border(1.5.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(999.dp)),
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
      ) {
        Text(
          text = "${hud.vehicleSpeedKmh} KM/H",
          color = RioSun,
          fontSize = 18.sp,
          fontWeight = FontWeight.ExtraBold,
        )
        Text(
          text = hud.vehicleName,
          color = Color.White,
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
        )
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
  val bgBrush = if (active) {
    Brush.linearGradient(listOf(accentColor, accentColor.copy(alpha = 0.72f)))
  } else {
    Brush.linearGradient(listOf(RioDeepTeal.copy(alpha = 0.72f), RioDeepTeal.copy(alpha = 0.55f)))
  }
  val contentColor = if (active && accentColor.luminance() > 0.45f) Color(0xFF063A40) else Color.White
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(sizeDp.dp)
      .clip(CircleShape)
      .background(bgBrush)
      .border(2.dp, Color.White.copy(alpha = if (active) 0.95f else 0.8f), CircleShape)
      .clickable(onClick = onClick)
      .testTag(testTag),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = contentColor,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = label,
        color = contentColor,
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

  val lit = isPressed || active
  val bgBrush = if (lit) {
    Brush.linearGradient(listOf(accentColor, accentColor.copy(alpha = 0.72f)))
  } else {
    Brush.linearGradient(listOf(RioDeepTeal.copy(alpha = 0.72f), RioDeepTeal.copy(alpha = 0.55f)))
  }

  val contentColor = if (lit && accentColor.luminance() > 0.45f) Color(0xFF063A40) else Color.White
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(sizeDp.dp)
      .clip(CircleShape)
      .background(bgBrush)
      .border(2.dp, Color.White.copy(alpha = if (lit) 0.95f else 0.8f), CircleShape)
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
        tint = contentColor,
        modifier = Modifier.size(21.dp),
      )
      Text(
        text = label,
        color = contentColor,
        fontSize = 8.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
      )
    }
  }
}
