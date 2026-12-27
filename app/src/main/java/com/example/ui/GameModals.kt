package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.graphics.EnvironmentCycle
import com.example.engine.graphics.GraphicsDiagnostics
import com.example.engine.graphics.GraphicsPreset
import com.example.game.model.HudSnapshot
import com.example.game.model.InventoryItem
import com.example.game.model.ShopAction
import com.example.game.model.ShopDefinition
import com.example.game.model.ShopItem
import com.example.game.multiplayer.MultiplayerStatus
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudSurfaceElevated
import com.example.ui.theme.HudTextPrimary
import com.example.ui.theme.HudTextSecondary
import com.example.ui.theme.RedgovCrimson
import com.example.ui.theme.RedgovCyan
import com.example.ui.theme.RedgovEmerald
import com.example.ui.theme.RedgovGold
import com.example.ui.theme.RedgovPink

@Composable
fun ShopModal(
  shop: ShopDefinition,
  playerCash: Int,
  playerHunger: Float,
  bankBalance: Int = 0,
  outfitId: String = "casual",
  weaponSkinId: String = "padrao",
  ownedHouseId: String? = null,
  ownedCarIds: Set<String> = emptySet(),
  skillLevel: Int = 0,
  onBuy: (ShopItem, Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalScrim(onDismiss = onDismiss) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 560.dp)
        .fillMaxWidth(0.9f)
        .border(1.5.dp, RedgovPink.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Storefront, contentDescription = null, tint = RedgovPink, modifier = Modifier.size(26.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(shop.name, color = HudTextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
              Text("${shop.clerkName} • ${shop.subtitle}", color = HudTextSecondary, fontSize = 12.sp)
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(color = Color(0x33F6C453), shape = RoundedCornerShape(8.dp)) {
              Text(
                text = "Bolso R$ $playerCash • Banco R$ $bankBalance",
                color = RedgovGold,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
              Icon(Icons.Filled.Close, contentDescription = "Fechar Loja", tint = HudTextPrimary)
            }
          }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "\"${shop.clerkGreeting}\"",
          color = Color(0xFFE5E7EB),
          fontSize = 12.sp,
        )
        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.height(230.dp),
        ) {
          items(shop.items, key = { it.id }) { item ->
            val isAction = item.action != ShopAction.NONE
            val ownedCar = item.action == ShopAction.CAR && ownedCarIds.contains(item.targetId)
            val ownedHouse = item.action == ShopAction.HOUSE && ownedHouseId == item.targetId
            val equipped = (item.action == ShopAction.CLOTHES && outfitId == item.targetId) ||
              (item.action == ShopAction.WEAPON_SKIN && weaponSkinId == item.targetId)
            val amount = when {
              item.amount > 0 -> item.amount
              item.price > 0 -> item.price
              else -> 100
            }
            val canAfford = when (item.action) {
              ShopAction.BANK_DEPOSIT -> playerCash > 0
              ShopAction.BANK_WITHDRAW -> bankBalance > 0
              ShopAction.CAR -> ownedCar || playerCash >= item.price
              ShopAction.HOUSE -> ownedHouse || playerCash >= item.price
              else -> playerCash >= item.price
            }
            val buttonLabel = when (item.action) {
              ShopAction.BANK_DEPOSIT -> "Depositar R$ $amount"
              ShopAction.BANK_WITHDRAW -> "Sacar R$ $amount"
              ShopAction.HEAL -> "Curar R$ ${item.price}"
              ShopAction.COURSE -> "Matricular R$ ${item.price}"
              ShopAction.HOTEL_SLEEP -> "Dormir R$ ${item.price}"
              ShopAction.FUEL -> "Abastecer R$ ${item.price}"
              ShopAction.REPAIR -> "Consertar R$ ${item.price}"
              ShopAction.CLOTHES -> if (equipped) "Vestindo" else "Vestir R$ ${item.price}"
              ShopAction.WEAPON_SKIN -> if (equipped) "Equipada" else "Equipar R$ ${item.price}"
              ShopAction.CAR -> if (ownedCar) {
                "Vender R$ ${(item.price * 0.6f).toInt()}"
              } else {
                "Comprar R$ ${item.price}"
              }
              ShopAction.HOUSE -> if (ownedHouse) {
                "Vender R$ ${(item.price * 0.7f).toInt()}"
              } else {
                "Comprar R$ ${item.price}"
              }
              ShopAction.FINE -> "Pagar multa R$ ${item.price}"
              ShopAction.NONE -> when {
                item.weapon != com.example.game.model.WeaponKind.NONE || item.ammoPack > 0 ->
                  "Comprar R$ ${item.price}"
                else -> "Comer R$ ${item.price}"
              }
            }
            val detail = when (item.action) {
              ShopAction.BANK_DEPOSIT -> "Bolso R$ $playerCash → Banco R$ $bankBalance • rende 1% ao dormir"
              ShopAction.BANK_WITHDRAW -> "Banco R$ $bankBalance → Bolso R$ $playerCash"
              ShopAction.HEAL -> "Restaura sua vida"
              ShopAction.COURSE -> "Habilidade nível $skillLevel → ${skillLevel + 1} • salário +25% por nível"
              ShopAction.HOTEL_SLEEP -> "Dorme, cura, salva e rende juros do banco"
              ShopAction.FUEL -> "Enche o tanque do carro próximo"
              ShopAction.REPAIR -> "Zera a avaria do carro próximo"
              ShopAction.CLOTHES -> if (equipped) "Você está vestindo esta roupa" else "Troca sua roupa na hora"
              ShopAction.WEAPON_SKIN -> if (equipped) "Skin equipada na sua arma" else "Skin para sua arma"
              ShopAction.CAR -> if (ownedCar) {
                "Seu carro • vender devolve 60%"
              } else {
                "Entregue no pátio • tanque cheio • nitro"
              }
              ShopAction.HOUSE -> if (ownedHouse) {
                "Sua casa • vender devolve 70%"
              } else {
                "Cama p/ dormir e salvar • garagem"
              }
              ShopAction.FINE -> "Limpa suas multas com a polícia"
              ShopAction.NONE -> when {
                item.weapon != com.example.game.model.WeaponKind.NONE ->
                  "Dano ${item.weapon.damage.toInt()} • Alcance ${item.weapon.rangeM.toInt()}m • +${item.ammoPack} balas"
                item.ammoPack > 0 -> "+${item.ammoPack} balas"
                else -> "+${item.hungerRestore.toInt()}% Fome" +
                  if (item.healthRestore > 0f) " • +${item.healthRestore.toInt()} Vida" else ""
              }
            }
            val icon = when (item.action) {
              ShopAction.BANK_DEPOSIT, ShopAction.BANK_WITHDRAW -> Icons.Filled.AccountBalance
              ShopAction.HEAL -> Icons.Filled.Favorite
              ShopAction.COURSE -> Icons.Filled.School
              ShopAction.HOTEL_SLEEP -> Icons.Filled.Hotel
              ShopAction.FUEL -> Icons.Filled.LocalGasStation
              ShopAction.REPAIR -> Icons.Filled.Build
              ShopAction.CLOTHES -> Icons.Filled.Checkroom
              ShopAction.WEAPON_SKIN -> Icons.Filled.Palette
              ShopAction.CAR -> Icons.Filled.DirectionsCar
              ShopAction.HOUSE -> Icons.Filled.Home
              ShopAction.FINE -> Icons.Filled.Gavel
              ShopAction.NONE -> if (item.isDrink) Icons.Filled.LocalDrink else Icons.Filled.Fastfood
            }
            Surface(
              color = Color(0xFF131722),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .border(
                  1.dp,
                  if (ownedCar || ownedHouse || equipped) RedgovEmerald else HudBorder,
                  RoundedCornerShape(12.dp),
                ),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = icon,
                  contentDescription = item.name,
                  tint = if (item.isDrink) RedgovCyan else RedgovGold,
                  modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, color = HudTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (ownedCar || ownedHouse || equipped) {
                      Spacer(modifier = Modifier.width(6.dp))
                      Surface(color = Color(0x332ECC71), shape = RoundedCornerShape(6.dp)) {
                        Text(
                          text = if (equipped) "EQUIPADO" else "SEU",
                          color = RedgovEmerald,
                          fontSize = 9.sp,
                          fontWeight = FontWeight.ExtraBold,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                      }
                    }
                  }
                  Text(item.description, color = HudTextSecondary, fontSize = 11.sp)
                  Text(
                    text = detail,
                    color = RedgovEmerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                  )
                  if (!canAfford && !ownedCar && !ownedHouse) {
                    Text(
                      text = if (bankBalance > 0) {
                        "Falta dinheiro no bolso — saque R$ $bankBalance do banco"
                      } else {
                        "Sem dinheiro suficiente no bolso"
                      },
                      color = RedgovCrimson,
                      fontSize = 10.sp,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                }

                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Button(
                    onClick = { onBuy(item, true) },
                    enabled = canAfford && !equipped,
                    colors = ButtonDefaults.buttonColors(containerColor = RedgovPink),
                    modifier = Modifier.height(36.dp).testTag("buy_eat_${item.id}"),
                  ) {
                    Text(buttonLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                  }
                  if (!isAction && item.weapon == com.example.game.model.WeaponKind.NONE && item.ammoPack == 0) {
                    OutlinedButton(
                      onClick = { onBuy(item, false) },
                      enabled = canAfford,
                      modifier = Modifier.height(34.dp).testTag("buy_bag_${item.id}"),
                    ) {
                      Text("Guardar", fontSize = 11.sp, color = HudTextPrimary)
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun InventoryModal(
  items: List<InventoryItem>,
  hunger: Float,
  onConsume: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalScrim(onDismiss = onDismiss) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 460.dp)
        .fillMaxWidth(0.85f)
        .border(1.5.dp, RedgovCyan.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Backpack, contentDescription = null, tint = RedgovCyan)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Mochila • Fome ${hunger.toInt()}%", color = HudTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
          }
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Fechar Mochila", tint = HudTextPrimary)
          }
        }

        Spacer(modifier = Modifier.height(8.dp))
        if (items.isEmpty()) {
          Text(
            text = "Sua mochila está vazia. Visite o Café & Burger, Mercado Central ou Açaí & Drinks ao redor da praça!",
            color = HudTextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(vertical = 24.dp),
          )
        } else {
          LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(190.dp),
          ) {
            items(items, key = { it.item.id }) { entry ->
              Surface(
                color = Color(0xFF131722),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, HudBorder, RoundedCornerShape(12.dp)),
              ) {
                Row(
                  modifier = Modifier.padding(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text("${entry.item.name} (x${entry.quantity})", color = HudTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("+${entry.item.hungerRestore.toInt()}% Fome", color = RedgovEmerald, fontSize = 11.sp)
                  }
                  Button(
                    onClick = { onConsume(entry.item.id) },
                    colors = ButtonDefaults.buttonColors(containerColor = RedgovEmerald),
                  ) {
                    Text("Consumir", color = Color(0xFF0A140E), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun GraphicsSettingsModal(
  currentPreset: GraphicsPreset,
  fps: Int,
  autoQuality: Boolean = true,
  motionBlurEnabled: Boolean = true,
  motionBlurIntensity: Float = 0.5f,
  diagnostics: GraphicsDiagnostics = GraphicsDiagnostics(),
  onSelectPreset: (GraphicsPreset) -> Unit,
  onToggleAuto: (Boolean) -> Unit = {},
  onMotionBlurChanged: (Boolean, Float) -> Unit = { _, _ -> },
  onDismiss: () -> Unit,
) {
  ModalScrim(onDismiss = onDismiss) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 520.dp)
        .fillMaxWidth(0.88f)
        .border(1.5.dp, RedgovGold.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
    ) {
      Column(
        modifier = Modifier
          .padding(16.dp)
          .heightIn(max = 640.dp)
          .verticalScroll(rememberScrollState()),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Tune, contentDescription = null, tint = RedgovGold)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Qualidade Gráfica • $fps FPS", color = HudTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
          }
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Fechar Gráficos", tint = HudTextPrimary)
          }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Modo Automático: governador adaptativo com teto no preset escolhido
        Surface(
          color = if (autoQuality) RedgovPink.copy(alpha = 0.18f) else Color(0xFF131722),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, if (autoQuality) RedgovPink else HudBorder, RoundedCornerShape(12.dp))
            .clickable { onToggleAuto(!autoQuality) }
            .testTag("preset_auto"),
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text(
              text = "AUTOMÁTICO" + if (autoQuality) " (ATIVO)" else "",
              color = if (autoQuality) RedgovPink else HudTextPrimary,
              fontSize = 14.sp,
              fontWeight = FontWeight.ExtraBold,
            )
            Text(
              "Ajusta preset e resolução sozinho p/ manter o FPS. Teto atual: " +
                "${currentPreset.title} • rodando em ${diagnostics.effectivePreset.title}",
              color = HudTextSecondary,
              fontSize = 11.sp,
            )
          }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          for (preset in GraphicsPreset.entries) {
            val selected = preset == currentPreset
            Surface(
              color = if (selected) RedgovPink.copy(alpha = 0.18f) else Color(0xFF131722),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.5.dp, if (selected) RedgovPink else HudBorder, RoundedCornerShape(12.dp))
                .clickable { onSelectPreset(preset) }
                .testTag("preset_${preset.name.lowercase()}"),
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = preset.title + when {
                      selected && autoQuality -> " (TETO)"
                      selected -> " (ATIVO)"
                      else -> ""
                    },
                    color = if (selected) RedgovPink else HudTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                  )
                  Text(preset.subtitle, color = HudTextSecondary, fontSize = 11.sp)
                }
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Motion blur opcional (só ALTO/ULTRA têm folga p/ ele)
        val motionBlurAvailable = diagnostics.effectivePreset.motionBlurAllowed
        Surface(
          color = Color(0xFF131722),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, HudBorder, RoundedCornerShape(12.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  "Motion blur de câmera",
                  color = HudTextPrimary,
                  fontSize = 14.sp,
                  fontWeight = FontWeight.ExtraBold,
                )
                Text(
                  if (motionBlurAvailable) {
                    "Borra só o mundo ao girar a câmera; o HUD nunca borra."
                  } else {
                    "Disponível no ALTO/ULTRA (preset atual: ${diagnostics.effectivePreset.title})."
                  },
                  color = HudTextSecondary,
                  fontSize = 11.sp,
                )
              }
              Button(
                onClick = { onMotionBlurChanged(!motionBlurEnabled, motionBlurIntensity) },
                colors = ButtonDefaults.buttonColors(
                  containerColor = if (motionBlurEnabled) RedgovPink else Color(0xFF2A3040),
                ),
                modifier = Modifier.testTag("motion_blur_toggle"),
              ) {
                Text(if (motionBlurEnabled) "LIGADO" else "DESLIGADO", fontSize = 12.sp)
              }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              for (level in listOf(0.25f, 0.5f, 0.75f, 1.0f)) {
                val isLevel = motionBlurIntensity == level
                OutlinedButton(
                  onClick = { onMotionBlurChanged(true, level) },
                  modifier = Modifier.weight(1f).testTag("motion_blur_${(level * 100).toInt()}"),
                  colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (isLevel) RedgovPink.copy(alpha = 0.25f) else Color.Transparent,
                  ),
                ) {
                  Text("${(level * 100).toInt()}%", fontSize = 12.sp, color = HudTextPrimary)
                }
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Diagnóstico real do renderer (atualiza ~2x/s)
        Surface(
          color = Color(0xFF0D1017),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, HudBorder, RoundedCornerShape(12.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text(
              "DIAGNÓSTICO",
              color = RedgovGold,
              fontSize = 13.sp,
              fontWeight = FontWeight.ExtraBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            val diagLines = listOf(
              "FPS ${diagnostics.fps} • frame ${"%.1f".format(diagnostics.frameMsAvg)}ms" +
                " • p95 ${"%.1f".format(diagnostics.frameMsP95)}ms",
              "Draw calls ${diagnostics.drawCalls} • triângulos ${diagnostics.triangles}",
              "Chunks modelo ${diagnostics.modelChunksDrawn}/${diagnostics.modelChunksTotal}" +
                " • mundo ${diagnostics.staticChunksDrawn}/${diagnostics.staticChunksTotal}",
              "Preset efetivo ${diagnostics.effectivePreset.title}" +
                if (diagnostics.autoQuality) " (automático)" else " (manual)",
              "Resolução de renderização ${(diagnostics.resolutionScale * 100).toInt()}%",
              "Memória Java ${diagnostics.javaHeapMb}MB • nativa ${diagnostics.nativeHeapMb}MB",
              "Hora no jogo ${EnvironmentCycle.formatHour(diagnostics.timeOfDayHours)}" +
                " (ciclo dia/noite de 12 min)",
            )
            for (line in diagLines) {
              Text(line, color = HudTextSecondary, fontSize = 12.sp)
            }
          }
        }
      }
    }
  }
}

@Composable
fun PauseMenuModal(
  onResume: () -> Unit,
  onOpenMultiplayer: () -> Unit,
  onOpenUsername: () -> Unit,
  onOpenGraphics: () -> Unit,
  onOpenGlbGuide: () -> Unit,
) {
  ModalScrim(onDismiss = onResume) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 390.dp)
        .fillMaxWidth(0.84f)
        .border(1.5.dp, HudBorder, RoundedCornerShape(18.dp)),
    ) {
      Column(
        modifier = Modifier
          .padding(18.dp)
          .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("REDGOV • REDLAND", color = RedgovPink, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text("Roleplay Urbano • OpenGL ES 3.2 • Online", color = HudTextSecondary, fontSize = 12.sp)

        Button(
          onClick = onResume,
          colors = ButtonDefaults.buttonColors(containerColor = RedgovPink),
          modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Text("Continuar Jogo", fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
          onClick = onOpenMultiplayer,
          modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Icon(Icons.Filled.Groups, contentDescription = null, tint = RedgovEmerald)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Multiplayer Online (código de sala)", color = HudTextPrimary)
        }
        OutlinedButton(
          onClick = onOpenUsername,
          modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Icon(Icons.Filled.Person, contentDescription = null, tint = RedgovPink)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Escolher Username", color = HudTextPrimary)
        }
        OutlinedButton(
          onClick = onOpenGraphics,
          modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Icon(Icons.Filled.Tune, contentDescription = null, tint = RedgovGold)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Configurações Gráficas (Automático + 4 Perfis)", color = HudTextPrimary)
        }
        OutlinedButton(
          onClick = onOpenGlbGuide,
          modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
          Icon(Icons.Filled.Layers, contentDescription = null, tint = RedgovCyan)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Guia de Assets 3D (.GLB / .GLTF)", color = HudTextPrimary)
        }
      }
    }
  }
}

@Composable
fun UsernameModal(
  currentUsername: String,
  onSave: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var nameInput by remember(currentUsername) {
    mutableStateOf(if (currentUsername == "RedPlayer") "" else currentUsername)
  }
  val suggestions = listOf("RedRider", "CariocaRP", "MaverickBR", "ShadowRJ")

  ModalScrim(onDismiss = onDismiss) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 460.dp)
        .fillMaxWidth(0.88f)
        .border(1.5.dp, RedgovPink.copy(alpha = 0.7f), RoundedCornerShape(18.dp)),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Person, contentDescription = null, tint = RedgovPink)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Seu Username em Redland", color = HudTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
          }
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Fechar Username", tint = HudTextPrimary)
          }
        }

        Text(
          text = "Esse nome aparece no seu HUD, no chat e flutuando sobre sua cabeça no Multiplayer.",
          color = HudTextSecondary,
          fontSize = 12.sp,
        )

        OutlinedTextField(
          value = nameInput,
          onValueChange = { raw ->
            nameInput = raw.replace(Regex("[^A-Za-z0-9_.-]"), "").take(16)
          },
          label = { Text("Username (3 a 16 caracteres)") },
          placeholder = { Text("Ex: CariocaRP") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
          keyboardActions = KeyboardActions(
            onDone = {
              if (nameInput.length >= 3) onSave(nameInput)
            }
          ),
          colors = darkFieldColors(RedgovPink),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("username_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          for (presetName in suggestions) {
            Surface(
              color = Color(0xFF131722),
              shape = RoundedCornerShape(999.dp),
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .border(1.dp, HudBorder, RoundedCornerShape(999.dp))
                .clickable { nameInput = presetName },
            ) {
              Text(
                text = presetName,
                color = RedgovCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }

        Button(
          onClick = { onSave(nameInput.ifBlank { currentUsername }) },
          enabled = nameInput.isBlank() || nameInput.length >= 3,
          colors = ButtonDefaults.buttonColors(containerColor = RedgovPink),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("save_username_button"),
        ) {
          Text("Confirmar Username", fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}

@Composable
fun MultiplayerModal(
  hud: HudSnapshot,
  initialRoom: String,
  onCreateRoom: () -> Unit,
  onJoinRoom: (code: String) -> Unit,
  onDisconnect: () -> Unit,
  onOpenUsername: () -> Unit,
  onOpenChat: () -> Unit,
  onDismiss: () -> Unit,
) {
  var codeInput by remember(initialRoom) { mutableStateOf(initialRoom.filter { it.isDigit() }.take(6)) }
  var copiedBadge by remember { mutableStateOf(false) }
  @Suppress("DEPRECATION")
  val clipboard = LocalClipboardManager.current
  val connected = hud.multiplayerStatus == MultiplayerStatus.CONNECTED
  val connecting = hud.multiplayerStatus == MultiplayerStatus.CONNECTING

  ModalScrim(onDismiss = onDismiss) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 580.dp)
        .fillMaxWidth(0.92f)
        .border(1.5.dp, RedgovEmerald.copy(alpha = 0.65f), RoundedCornerShape(18.dp)),
    ) {
      Column(
        modifier = Modifier
          .padding(16.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Groups, contentDescription = null, tint = RedgovEmerald)
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text("Multiplayer Online • Redland", color = HudTextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
              val statusText = when (hud.multiplayerStatus) {
                MultiplayerStatus.CONNECTED -> "Online na sala ${hud.roomCode ?: ""} (${hud.onlineCount} jogador(es) • ${hud.multiplayerPingMs}ms)"
                MultiplayerStatus.CONNECTING -> hud.multiplayerStatusDetail ?: "Conectando..."
                MultiplayerStatus.ERROR -> hud.multiplayerStatusDetail ?: "Erro de conexão"
                MultiplayerStatus.DISCONNECTED -> "Offline • Crie uma sala ou entre com um código"
              }
              Text(
                text = statusText,
                color = if (connected) RedgovEmerald else if (hud.multiplayerStatus == MultiplayerStatus.ERROR) RedgovCrimson else HudTextSecondary,
                fontSize = 11.sp,
              )
            }
          }
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Fechar Multiplayer", tint = HudTextPrimary)
          }
        }

        Surface(
          color = Color(0xFF131722),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, HudBorder, RoundedCornerShape(12.dp)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column {
              Text("Seu Username", color = HudTextSecondary, fontSize = 10.sp)
              Text(hud.playerName, color = RedgovPink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            }
            OutlinedButton(onClick = onOpenUsername, modifier = Modifier.height(40.dp)) {
              Text("Alterar Nome", fontSize = 12.sp, color = HudTextPrimary)
            }
          }
        }

        // Criar sala: o servidor gera o codigo de 6 digitos
        Surface(
          color = Color(0xFF131722),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, RedgovEmerald.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Filled.WifiTethering, contentDescription = null, tint = RedgovEmerald)
              Spacer(modifier = Modifier.width(8.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text("Criar Sala Online", color = HudTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text("Você recebe um código de 6 dígitos. Seu amigo digita o código e entra, de qualquer lugar.", color = HudTextSecondary, fontSize = 11.sp)
              }
            }

            if (!hud.roomCode.isNullOrBlank()) {
              Surface(
                color = Color(0x222CE59B),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column {
                    Text("Código da sala", color = HudTextSecondary, fontSize = 10.sp)
                    Text(
                      text = hud.roomCode,
                      color = RedgovEmerald,
                      fontSize = 26.sp,
                      fontFamily = FontFamily.Monospace,
                      fontWeight = FontWeight.ExtraBold,
                    )
                  }
                  IconButton(
                    onClick = {
                      clipboard.setText(AnnotatedString(hud.roomCode))
                      copiedBadge = true
                    },
                    modifier = Modifier.size(40.dp),
                  ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar código", tint = RedgovEmerald, modifier = Modifier.size(20.dp))
                  }
                }
              }
              if (copiedBadge) {
                Text("Código copiado! Manda pro seu amigo.", color = RedgovEmerald, fontSize = 11.sp)
              }
            }

            Button(
              onClick = onCreateRoom,
              enabled = !connecting,
              colors = ButtonDefaults.buttonColors(containerColor = RedgovEmerald),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("create_room_button"),
            ) {
              Text(
                if (connecting) "Conectando..." else "Criar Sala e Gerar Código",
                color = Color(0xFF0A140E),
                fontWeight = FontWeight.ExtraBold,
              )
            }
          }
        }

        // Entrar com codigo
        Surface(
          color = Color(0xFF131722),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, RedgovCyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Entrar com Código", color = HudTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
              value = codeInput,
              onValueChange = { codeInput = it.filter { ch -> ch.isDigit() }.take(6) },
              label = { Text("Código de 6 dígitos") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
              colors = darkFieldColors(RedgovCyan),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("room_code_input"),
            )
            Button(
              onClick = { onJoinRoom(codeInput) },
              enabled = !connecting && codeInput.length == 6,
              colors = ButtonDefaults.buttonColors(containerColor = RedgovCyan),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("join_room_button"),
            ) {
              Text("Entrar na Sala", color = Color(0xFF08141D), fontWeight = FontWeight.ExtraBold)
            }
          }
        }

        if (connected || connecting) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = onOpenChat,
              modifier = Modifier.weight(1f).height(48.dp),
            ) {
              Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, tint = RedgovCyan)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Abrir Chat", color = HudTextPrimary)
            }
            Button(
              onClick = onDisconnect,
              colors = ButtonDefaults.buttonColors(containerColor = RedgovCrimson),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("disconnect_multiplayer_button"),
            ) {
              Text("Desconectar", fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }
}

@Composable
fun ChatModal(
  hud: HudSnapshot,
  onSendMessage: (String) -> Unit,
  onOpenMultiplayer: () -> Unit,
  onDismiss: () -> Unit,
) {
  var messageInput by remember { mutableStateOf("") }

  ModalScrim(onDismiss = onDismiss) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 520.dp)
        .fillMaxWidth(0.9f)
        .border(1.5.dp, RedgovCyan.copy(alpha = 0.65f), RoundedCornerShape(18.dp)),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, tint = RedgovCyan)
            Spacer(modifier = Modifier.width(8.dp))
            Column {
              Text("Chat Redland (${hud.playerName})", color = HudTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
              Text(
                text = if (hud.multiplayerStatus == MultiplayerStatus.CONNECTED) "Online • ${hud.onlineCount} jogador(es)" else "Chat Local (conecte no Multiplayer para falar com todos)",
                color = if (hud.multiplayerStatus == MultiplayerStatus.CONNECTED) RedgovEmerald else HudTextSecondary,
                fontSize = 11.sp,
              )
            }
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (hud.multiplayerStatus != MultiplayerStatus.CONNECTED) {
              OutlinedButton(onClick = onOpenMultiplayer, modifier = Modifier.height(38.dp)) {
                Text("Conectar", fontSize = 11.sp, color = RedgovEmerald)
              }
              Spacer(modifier = Modifier.width(6.dp))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
              Icon(Icons.Filled.Close, contentDescription = "Fechar Chat", tint = HudTextPrimary)
            }
          }
        }

        Surface(
          color = Color(0xFF10141F),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(170.dp)
            .border(1.dp, HudBorder, RoundedCornerShape(12.dp)),
        ) {
          if (hud.chatMessages.isEmpty()) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(12.dp)) {
              Text(
                text = "Nenhuma mensagem ainda. Envie uma saudação para a Praça Central!",
                color = HudTextSecondary,
                fontSize = 12.sp,
              )
            }
          } else {
            LazyColumn(
              modifier = Modifier.fillMaxSize().padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              items(hud.chatMessages, key = { it.id }) { msg ->
                Row(verticalAlignment = Alignment.Top) {
                  Text(
                    text = "${msg.senderName}: ",
                    color = if (msg.isSystem) RedgovPink else RedgovCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = msg.text,
                    color = if (msg.isSystem) Color(0xFFD6DBE8) else Color.White,
                    fontSize = 12.sp,
                  )
                }
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = messageInput,
            onValueChange = { messageInput = it.take(120) },
            placeholder = { Text("Digite sua mensagem...") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
              onSend = {
                if (messageInput.isNotBlank()) {
                  onSendMessage(messageInput)
                  messageInput = ""
                }
              }
            ),
            colors = darkFieldColors(RedgovCyan),
            modifier = Modifier
              .weight(1f)
              .testTag("chat_input"),
          )
          IconButton(
            onClick = {
              if (messageInput.isNotBlank()) {
                onSendMessage(messageInput)
                messageInput = ""
              }
            },
            modifier = Modifier
              .size(48.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(RedgovCyan)
              .testTag("send_chat_button"),
          ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar Mensagem", tint = Color(0xFF08141D))
          }
        }
      }
    }
  }
}

@Composable
private fun darkFieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
  focusedTextColor = HudTextPrimary,
  unfocusedTextColor = HudTextPrimary,
  focusedBorderColor = accent,
  unfocusedBorderColor = HudBorder,
  focusedLabelColor = accent,
  unfocusedLabelColor = HudTextSecondary,
  cursorColor = accent,
)

@Composable
fun GlbImportGuideModal(onDismiss: () -> Unit) {
  ModalScrim(onDismiss = onDismiss) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 560.dp)
        .fillMaxWidth(0.9f)
        .border(1.5.dp, RedgovCyan.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
    ) {
      Column(modifier = Modifier.padding(16.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Importação de Modelos 3D (.GLB / .GLTF)", color = RedgovCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
          IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Fechar Guia", tint = HudTextPrimary)
          }
        }
        Column(
          modifier = Modifier
            .height(220.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "O REDGOV já inclui a classe GlbAssetLoader.kt com parser glTF 2.0 binário (.glb) nativo para OpenGL ES 3.2.",
            color = HudTextPrimary,
            fontSize = 12.sp,
          )
          Text(
            text = "1. Exporte do Blender em File -> Export -> glTF 2.0 (.glb) com Normals, UVs e +Y Up ativados.\n" +
              "2. Crie a pasta app/src/main/assets/models/ no Android Studio.\n" +
              "3. Adicione os arquivos:\n" +
              "   • redland_plaza.glb (Praça Central e Prédios)\n" +
              "   • protagonist.glb (Personagem principal)\n" +
              "   • car_sedan.glb (Lataria do veículo)\n" +
              "4. O GhostCityRenderer carrega automaticamente os .glb se existirem e aplica os shaders dos 3 perfis gráficos (LEVE / MÉDIO / MÁXIMO).",
            color = HudTextSecondary,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
          )
        }
      }
    }
  }
}

/** Painel do elevador: escolher andar de dentro da cabine (2.2). */
@Composable
fun ElevatorModal(
  currentFloor: Int,
  onSelectFloor: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  ModalScrim(onDismiss = onDismiss) {
    Surface(
      color = HudSurfaceElevated,
      shape = RoundedCornerShape(18.dp),
      modifier = Modifier
        .widthIn(max = 380.dp)
        .fillMaxWidth(0.88f)
        .border(1.5.dp, RedgovGold.copy(alpha = 0.65f), RoundedCornerShape(18.dp)),
    ) {
      Column(modifier = Modifier.padding(18.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text("Elevador", color = HudTextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("Residencial Redland", color = HudTextSecondary, fontSize = 12.sp)
          }
          Surface(color = Color(0xFF10131C), shape = RoundedCornerShape(10.dp)) {
            Text(
              text = if (currentFloor == 0) "T" else currentFloor.toString(),
              color = RedgovGold,
              fontSize = 24.sp,
              fontWeight = FontWeight.ExtraBold,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
          }
        }
        Spacer(modifier = Modifier.height(14.dp))
        val floors = listOf(
          5 to "5º andar — Seu apartamento",
          3 to "3º andar — Corredor",
          0 to "Térreo — Lobby e portaria",
        )
        for ((floor, label) in floors) {
          val isCurrent = floor == currentFloor
          Button(
            onClick = { onSelectFloor(floor) },
            enabled = !isCurrent,
            colors = ButtonDefaults.buttonColors(
              containerColor = if (isCurrent) Color(0xFF2A3040) else RedgovGold,
              disabledContainerColor = Color(0xFF2A3040),
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(52.dp)
              .testTag("elevator_floor_$floor"),
          ) {
            Text(
              text = if (isCurrent) "$label • você está aqui" else label,
              color = if (isCurrent) HudTextSecondary else Color(0xFF1A1405),
              fontSize = 14.sp,
              fontWeight = FontWeight.Bold,
            )
          }
          Spacer(modifier = Modifier.height(9.dp))
        }
        OutlinedButton(
          onClick = onDismiss,
          modifier = Modifier.fillMaxWidth().height(44.dp),
        ) {
          Text("Fechar painel", color = HudTextPrimary, fontSize = 13.sp)
        }
      }
    }
  }
}

@Composable
private fun ModalScrim(
  onDismiss: () -> Unit,
  content: @Composable () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .fillMaxSize()
      .background(Color(0x9906080D))
      .clickable(onClick = onDismiss),
  ) {
    Box(modifier = Modifier.clickable(enabled = false, onClick = {})) {
      content()
    }
  }
}
