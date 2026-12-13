package com.example.game.world

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.game.model.InteractKind
import com.example.game.model.InteractPoint
import com.example.game.model.MaterialKind
import com.example.game.model.NpcRole
import com.example.game.model.NpcState
import com.example.game.model.ShopCategory
import com.example.game.model.ShopDefinition
import com.example.game.model.ShopItem

/**
 * REDGOV 2.1: interiores entraveis em Redland.
 * - Restaurante Sabor de Redland (leste): mesas, balcao, cardapio funcional.
 * - Empresa RedCorp (leste): recepcao, mesas com computador, emprego.
 * - Residencial Redland (sul): lobby com elevador funcional e apartamento
 *   mobiliado (cama para dormir/salvar, sofa, TV, cozinha, banheiro).
 * Paredes com colisor exato, porta aberta, camera bloqueada pelas paredes.
 */
fun GhostCityWorld.buildRedlandInteriors() {
  val wall = floatArrayOf(0.92f, 0.89f, 0.84f)
  val wallAccent = floatArrayOf(0.72f, 0.30f, 0.24f)
  val floorWood = floatArrayOf(0.62f, 0.44f, 0.28f)
  val floorTile = floatArrayOf(0.80f, 0.81f, 0.83f)
  val ceiling = floatArrayOf(0.94f, 0.93f, 0.90f)
  val glass = floatArrayOf(0.55f, 0.76f, 0.90f)
  val woodDark = floatArrayOf(0.40f, 0.25f, 0.15f)
  val woodLight = floatArrayOf(0.74f, 0.55f, 0.34f)
  val metal = floatArrayOf(0.55f, 0.58f, 0.63f)
  val dark = floatArrayOf(0.14f, 0.15f, 0.19f)
  val white = floatArrayOf(0.95f, 0.95f, 0.96f)
  val red = floatArrayOf(0.82f, 0.16f, 0.24f)
  val teal = floatArrayOf(0.12f, 0.55f, 0.58f)
  val cream = floatArrayOf(0.93f, 0.86f, 0.72f)

  fun box(
    x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
    color: FloatArray, mat: MaterialKind = MaterialKind.MATTE_PLASTER,
    collide: Boolean = true, emissive: Float = 0f,
  ) {
    addBox(x, y, z, sx, sy, sz, color, mat, emissive = emissive, hasCollider = collide, blocksCamera = collide)
  }

  /** Sala retangular com piso, teto, paredes e porta (gap) numa parede. */
  fun room(
    cx: Float, cz: Float, w: Float, d: Float, h: Float,
    floorColor: FloatArray, wallColor: FloatArray,
    doorSide: String, doorCenter: Float, doorWidth: Float = 3.2f,
    extraDoorSide: String? = null, extraDoorCenter: Float = 0f, extraDoorWidth: Float = 2.9f,
  ) {
    val x0 = cx - w / 2f
    val x1 = cx + w / 2f
    val z0 = cz - d / 2f
    val z1 = cz + d / 2f
    box(cx, 0.07f, cz, w, 0.1f, d, floorColor, MaterialKind.PLAZA_TILE, collide = false)
    box(cx, h + 0.15f, cz, w + 0.4f, 0.3f, d + 0.4f, ceiling, collide = false)
    // Paredes norte/sul (ao longo de X)
    for ((wz, side) in listOf(z0 to "north", z1 to "south")) {
      val openCenter = when (side) {
        doorSide -> doorCenter
        extraDoorSide -> extraDoorCenter
        else -> null
      }
      val openWidth = if (side == doorSide) doorWidth else extraDoorWidth
      if (openCenter != null) {
        val leftW = (openCenter - openWidth / 2f) - x0
        val rightW = x1 - (openCenter + openWidth / 2f)
        if (leftW > 0.2f) box(x0 + leftW / 2f, h / 2f, wz, leftW, h, 0.45f, wallColor)
        if (rightW > 0.2f) box(x1 - rightW / 2f, h / 2f, wz, rightW, h, 0.45f, wallColor)
        box(openCenter, h - 0.45f, wz, openWidth, 0.9f, 0.45f, wallColor, collide = false)
      } else {
        box(cx, h / 2f, wz, w, h, 0.45f, wallColor)
      }
    }
    // Paredes oeste/leste (ao longo de Z)
    for ((wx, side) in listOf(x0 to "west", x1 to "east")) {
      val openCenter = when (side) {
        doorSide -> doorCenter
        extraDoorSide -> extraDoorCenter
        else -> null
      }
      val openWidth = if (side == doorSide) doorWidth else extraDoorWidth
      if (openCenter != null) {
        val leftD = (openCenter - openWidth / 2f) - z0
        val rightD = z1 - (openCenter + openWidth / 2f)
        if (leftD > 0.2f) box(wx, h / 2f, z0 + leftD / 2f, 0.45f, h, leftD, wallColor)
        if (rightD > 0.2f) box(wx, h / 2f, z1 - rightD / 2f, 0.45f, h, rightD, wallColor)
        box(wx, h - 0.45f, openCenter, 0.45f, 0.9f, openWidth, wallColor, collide = false)
      } else {
        box(wx, h / 2f, cz, 0.45f, h, d, wallColor)
      }
    }
    // Luminarias de teto
    for (lx in listOf(cx - w / 4f, cx + w / 4f)) {
      box(lx, h - 0.12f, cz, 1.6f, 0.12f, 0.5f, white, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.85f)
    }
  }

  fun tableSet(x: Float, z: Float) {
    box(x, 0.78f, z, 1.7f, 0.1f, 1.1f, woodLight, MaterialKind.WOOD_BARK)
    box(x, 0.38f, z, 0.18f, 0.76f, 0.18f, woodDark, MaterialKind.WOOD_BARK, collide = false)
    box(x - 0.4f, 0.88f, z, 0.42f, 0.08f, 0.42f, white, collide = false)
    box(x + 0.45f, 0.88f, z + 0.2f, 0.42f, 0.08f, 0.42f, white, collide = false)
    for ((chx, chz) in listOf(x - 1.25f to z, x + 1.25f to z, x to z - 0.95f, x to z + 0.95f)) {
      box(chx, 0.48f, chz, 0.55f, 0.1f, 0.55f, red, collide = false)
      box(chx, 0.24f, chz, 0.12f, 0.48f, 0.12f, dark, collide = false)
    }
  }

  fun deskSet(x: Float, z: Float, facingWest: Boolean) {
    box(x, 0.76f, z, 1.9f, 0.1f, 0.95f, woodLight, MaterialKind.WOOD_BARK)
    box(x - 0.85f, 0.38f, z, 0.12f, 0.76f, 0.85f, metal, collide = false)
    box(x + 0.85f, 0.38f, z, 0.12f, 0.76f, 0.85f, metal, collide = false)
    val screenX = if (facingWest) x + 0.55f else x - 0.55f
    box(screenX, 1.18f, z, 0.08f, 0.62f, 0.95f, dark, collide = false)
    box(screenX + if (facingWest) -0.06f else 0.06f, 1.18f, z, 0.03f, 0.52f, 0.85f, teal, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.7f)
    box(x, 0.84f, z, 0.5f, 0.05f, 0.75f, dark, collide = false)
    val chairX = if (facingWest) x - 1.45f else x + 1.45f
    box(chairX, 0.5f, z, 0.6f, 0.12f, 0.6f, dark, collide = false)
    box(chairX + if (facingWest) -0.3f else 0.3f, 0.95f, z, 0.12f, 0.9f, 0.6f, dark, collide = false)
  }

  fun elevatorVisual(x: Float, z: Float, facingWest: Boolean) {
    val dir = if (facingWest) -1f else 1f
    box(x, 1.7f, z, 0.5f, 3.4f, 2.6f, metal, MaterialKind.CAR_METALLIC)
    box(x + dir * 0.28f, 1.45f, z - 0.55f, 0.08f, 2.7f, 1.05f, floatArrayOf(0.72f, 0.75f, 0.80f), MaterialKind.CAR_METALLIC, collide = false)
    box(x + dir * 0.28f, 1.45f, z + 0.55f, 0.08f, 2.7f, 1.05f, floatArrayOf(0.66f, 0.69f, 0.75f), MaterialKind.CAR_METALLIC, collide = false)
    box(x + dir * 0.3f, 3.15f, z, 0.08f, 0.35f, 1.2f, dark, collide = false)
    box(x + dir * 0.35f, 3.15f, z, 0.04f, 0.22f, 0.5f, red, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.9f)
    box(x + dir * 0.32f, 1.5f, z + 1.55f, 0.1f, 0.5f, 0.3f, dark, collide = false)
  }

  /** Poco fixo do elevador: paredes laterais/fundo, teto e moldura da porta. */
  fun elevatorShaft(cx: Float) {
    val shaftWall = floatArrayOf(0.42f, 0.45f, 0.50f)
    val steel = floatArrayOf(0.68f, 0.71f, 0.76f)
    box(cx, 0.06f, 46f, 3.7f, 0.12f, 3.7f, floorTile, MaterialKind.PLAZA_TILE, collide = false)
    box(cx, 1.8f, 44.22f, 3.7f, 3.6f, 0.36f, shaftWall, MaterialKind.CAR_METALLIC)
    box(cx, 1.8f, 47.78f, 3.7f, 3.6f, 0.36f, shaftWall, MaterialKind.CAR_METALLIC)
    box(cx + 1.78f, 1.8f, 46f, 0.36f, 3.6f, 3.9f, shaftWall, MaterialKind.CAR_METALLIC)
    box(cx, 3.78f, 46f, 4.0f, 0.32f, 4.2f, dark, collide = false)
    // Moldura de aco escovado da entrada (oeste)
    box(cx - 1.62f, 1.8f, 44.32f, 0.34f, 3.6f, 0.52f, steel, MaterialKind.CAR_METALLIC)
    box(cx - 1.62f, 1.8f, 47.68f, 0.34f, 3.6f, 0.52f, steel, MaterialKind.CAR_METALLIC)
    box(cx - 1.62f, 3.42f, 46f, 0.34f, 0.55f, 3.9f, steel, MaterialKind.CAR_METALLIC, collide = false)
    box(cx - 1.82f, 3.42f, 46f, 0.08f, 0.34f, 1.5f, dark, collide = false)
  }

  // ================= RESTAURANTE SABOR DE REDLAND (leste) =================
  // Sala x 36..48, z -24..-6, porta oeste em z=-15
  room(42f, -15f, 12f, 18f, 4.4f, floorWood, wall, "west", -15f)
  // Fachada: vidro, toldo, letreiro e torre modelo sobre o restaurante
  box(35.7f, 1.6f, -20.5f, 0.25f, 3.2f, 6.5f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
  box(35.7f, 1.6f, -9.5f, 0.25f, 3.2f, 6.5f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
  box(35.2f, 3.6f, -15f, 1.8f, 0.25f, 13f, red, collide = false)
  box(35.4f, 4.35f, -15f, 0.5f, 0.9f, 10f, dark, collide = false)
  box(35.1f, 4.35f, -15f, 0.15f, 0.45f, 8.5f, floatArrayOf(1f, 0.55f, 0.2f), MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.95f)
  addPlacement(ModelPlacement("kc-predio-misto.rgm", 42f, -15f, yawDeg = 270f, chunk = "redland-leste", collide = false, y = 4.7f))
  // Balcao + cozinha ao fundo (leste)
  box(46.2f, 0.6f, -15f, 1.1f, 1.2f, 9f, woodDark, MaterialKind.WOOD_BARK)
  box(46.2f, 1.28f, -15f, 1.35f, 0.14f, 9.4f, cream, collide = false)
  box(47.4f, 1.1f, -20f, 0.8f, 2.2f, 3.4f, metal, MaterialKind.CAR_METALLIC)
  box(47.4f, 1.0f, -10f, 0.8f, 2.0f, 3.0f, white)
  for (mz in listOf(-20f, -15f, -10f)) {
    box(46.2f, 2.9f, mz, 0.15f, 1.1f, 2.6f, dark, collide = false)
    box(46.05f, 2.9f, mz, 0.06f, 0.8f, 2.2f, floatArrayOf(1f, 0.72f, 0.3f), MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.55f)
  }
  // Mesas do salao
  for ((tx, tz) in listOf(39.5f to -20f, 39.5f to -15f, 39.5f to -10f, 42.5f to -20f, 42.5f to -10f)) {
    tableSet(tx, tz)
  }
  box(42f, 0.5f, -23f, 5f, 1.0f, 0.7f, teal)
  shops += ShopDefinition(
    id = "shop_restaurante_sabor",
    name = "Restaurante Sabor de Redland",
    subtitle = "Comida brasileira • Zona Leste",
    category = ShopCategory.RESTAURANT,
    clerkName = "Dona Cida (Chef)",
    clerkGreeting = "Entra, meu filho! Hoje tem feijoada, parmegiana e suco natural.",
    doorPosition = Vec3(36f, 0f, -15f),
    clerkPosition = Vec3(45f, 0f, -15f),
    interiorBounds = AABB(36f, 0f, -24f, 48f, 5f, -6f),
    items = listOf(
      ShopItem("feijoada", "Feijoada Completa", "Feijoada com arroz, couve, laranja e farofa.", 32, 75f, 18f),
      ShopItem("parmegiana", "Filé à Parmegiana", "Filé empanado, molho de tomate e queijo gratinado.", 38, 68f, 16f),
      ShopItem("prato_feito", "Prato Feito Redland", "Arroz, feijão, bife, ovo e fritas.", 24, 60f, 12f),
      ShopItem("salada_grill", "Salada com Frango Grelhado", "Leve e saudável.", 20, 38f, 14f),
      ShopItem("pudim", "Pudim de Leite", "Sobremesa clássica da Dona Cida.", 10, 18f, 6f),
      ShopItem("suco_maracuja", "Suco de Maracujá", "Natural, geladinho.", 9, 20f, 5f, isDrink = true),
    ),
  )
  interactPoints += InteractPoint(
    "mesa_restaurante", "COMER NA MESA", InteractKind.EAT_TABLE, Vec3(39.5f, 0f, -15f), 2.8f,
  )

  // ================= EMPRESA REDCORP (leste) =================
  // Sala x 36..48, z 2..22, porta oeste em z=12
  room(42f, 12f, 12f, 20f, 4.4f, floorTile, floatArrayOf(0.88f, 0.90f, 0.94f), "west", 12f)
  box(35.7f, 1.6f, 6f, 0.25f, 3.2f, 7f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
  box(35.7f, 1.6f, 18f, 0.25f, 3.2f, 7f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
  box(35.4f, 4.35f, 12f, 0.5f, 0.9f, 11f, dark, collide = false)
  box(35.1f, 4.35f, 12f, 0.15f, 0.45f, 9f, teal, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.95f)
  addPlacement(ModelPlacement("kc-escritorio.rgm", 42f, 12f, yawDeg = 270f, chunk = "redland-leste", collide = false, y = 4.7f))
  // Recepcao
  box(40f, 0.6f, 12f, 1.2f, 1.2f, 5.5f, woodDark, MaterialKind.WOOD_BARK)
  box(40f, 1.28f, 12f, 1.45f, 0.14f, 5.9f, cream, collide = false)
  box(40.4f, 1.75f, 10.6f, 0.08f, 0.6f, 0.95f, dark, collide = false)
  box(40.32f, 1.75f, 10.6f, 0.03f, 0.5f, 0.85f, teal, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.7f)
  // Fileiras de mesas de escritorio
  for (dz in listOf(5.5f, 8.5f, 15.5f, 18.5f)) {
    deskSet(44.5f, dz, facingWest = true)
  }
  // Sala de reuniao (mesa grande) + sofa de espera + elevador visual
  box(38.5f, 0.78f, 19.5f, 3.4f, 0.12f, 1.8f, woodLight, MaterialKind.WOOD_BARK)
  box(37.2f, 0.5f, 5f, 1.0f, 0.7f, 3.2f, teal)
  box(37.2f, 1.0f, 5f, 0.35f, 0.9f, 3.2f, teal, collide = false)
  elevatorVisual(47.4f, 12f, facingWest = true)
  box(47.6f, 2.2f, 6f, 0.2f, 2.4f, 4f, wallAccent, collide = false)
  extraNpcs += NpcState(
    id = "npc_redcorp_recepcionista",
    name = "Beatriz (Recepção RedCorp)",
    role = NpcRole.CLERK,
    position = Vec3(41.2f, 0f, 12f),
    yawDeg = 270f,
    shirtColor = teal,
    pantsColor = dark,
    hairColor = floatArrayOf(0.20f, 0.12f, 0.08f),
  )
  extraNpcs += NpcState(
    id = "npc_redcorp_funcionario",
    name = "Caio (RedCorp)",
    role = NpcRole.CLERK,
    position = Vec3(43f, 0f, 8.5f),
    yawDeg = 90f,
    shirtColor = white,
    pantsColor = floatArrayOf(0.18f, 0.22f, 0.38f),
    hairColor = floatArrayOf(0.10f, 0.09f, 0.10f),
  )
  interactPoints += InteractPoint(
    "emprego_redcorp", "TRABALHAR", InteractKind.JOB_DESK, Vec3(38.6f, 0f, 12f), 3.0f,
  )

  // ================= RESIDENCIAL REDLAND (sul): lobby + apartamento =================
  // Lobby x -8..8, z 40..52, porta norte em x=0
  room(0f, 46f, 16f, 12f, 4.4f, floorTile, cream, "north", 0f, extraDoorSide = "east", extraDoorCenter = 46f)
  box(-4.5f, 1.6f, 39.7f, 6f, 3.2f, 0.25f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
  box(4.5f, 1.6f, 39.7f, 6f, 3.2f, 0.25f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
  box(0f, 4.35f, 39.6f, 11f, 0.9f, 0.5f, dark, collide = false)
  box(0f, 4.35f, 39.3f, 9f, 0.45f, 0.15f, floatArrayOf(0.95f, 0.72f, 0.25f), MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.9f)
  addPlacement(ModelPlacement("br-predio-apartamentos.rgm", 0f, 46f, yawDeg = 180f, chunk = "redland-sul", collide = false, y = 4.7f, scale = 1.35f))
  // Balcao da portaria, sofa, plantas, elevador
  box(-5f, 0.6f, 49.5f, 4.5f, 1.2f, 1.1f, woodDark, MaterialKind.WOOD_BARK)
  box(5f, 0.5f, 43f, 3.4f, 0.7f, 1.1f, red)
  box(5f, 1.0f, 43.55f, 3.4f, 0.9f, 0.35f, red, collide = false)
  box(-6.5f, 0.5f, 42f, 0.9f, 1.0f, 0.9f, floatArrayOf(0.55f, 0.32f, 0.20f))
  box(-6.5f, 1.5f, 42f, 1.3f, 1.1f, 1.3f, floatArrayOf(0.22f, 0.55f, 0.30f), MaterialKind.GRASS_FOLIAGE, collide = false)
  elevatorShaft(9.6f)
  extraNpcs += NpcState(
    id = "npc_porteiro",
    name = "Seu Jorge (Porteiro)",
    role = NpcRole.CLERK,
    position = Vec3(-5f, 0f, 50.6f),
    yawDeg = 180f,
    shirtColor = floatArrayOf(0.20f, 0.28f, 0.52f),
    pantsColor = dark,
    hairColor = floatArrayOf(0.55f, 0.55f, 0.58f),
  )
  interactPoints += InteractPoint(
    "elevador_chamar_terreo", "CHAMAR ELEVADOR", InteractKind.ELEVATOR_CALL, Vec3(7.1f, 0f, 43.8f), 2.6f,
  )

  // Apartamento mobiliado x 13..31, z 38..50 (acesso so pelo elevador)
  room(22f, 44f, 18f, 12f, 4.2f, floorWood, wall, "none", 0f, extraDoorSide = "east", extraDoorCenter = 46f)
  // Fachada norte com janelas (sem porta: entra pelo elevador)
  for (wx in listOf(16.5f, 22f, 27.5f)) {
    box(wx, 2.2f, 37.7f, 3.2f, 1.9f, 0.2f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
    box(wx, 2.2f, 37.55f, 3.5f, 0.18f, 0.15f, white, collide = false)
  }
  box(22f, 4.5f, 37.8f, 12f, 0.8f, 0.5f, dark, collide = false)
  addPlacement(ModelPlacement("kc-casa-terraco.rgm", 22f, 44f, yawDeg = 180f, chunk = "redland-sul", collide = false, y = 4.5f, scale = 1.25f))
  // Quarto: cama, guarda-roupa, criado
  box(15.8f, 0.45f, 41f, 2.2f, 0.55f, 3.4f, white)
  box(15.8f, 0.78f, 41.5f, 2.3f, 0.18f, 2.4f, teal, collide = false)
  box(15.8f, 0.85f, 39.9f, 1.7f, 0.25f, 0.7f, white, collide = false)
  box(15.8f, 0.8f, 39.3f, 2.3f, 1.6f, 0.25f, woodDark, MaterialKind.WOOD_BARK, collide = false)
  box(14f, 1.15f, 46f, 0.8f, 2.3f, 3.6f, woodLight, MaterialKind.WOOD_BARK)
  box(17.6f, 0.4f, 39.8f, 0.7f, 0.8f, 0.7f, woodDark, MaterialKind.WOOD_BARK)
  // Sala: sofa, TV, tapete, mesa de centro
  box(22f, 0.08f, 43f, 5.5f, 0.06f, 4f, red, collide = false)
  box(22f, 0.55f, 45.2f, 3.8f, 0.75f, 1.2f, floatArrayOf(0.30f, 0.34f, 0.48f))
  box(22f, 1.1f, 45.85f, 3.8f, 0.95f, 0.35f, floatArrayOf(0.30f, 0.34f, 0.48f), collide = false)
  box(22f, 0.42f, 43.2f, 1.9f, 0.12f, 0.95f, woodDark, MaterialKind.WOOD_BARK)
  box(22f, 0.75f, 40.6f, 3.4f, 0.9f, 0.6f, woodDark, MaterialKind.WOOD_BARK)
  box(22f, 1.85f, 40.45f, 3.1f, 1.75f, 0.12f, dark, collide = false)
  box(22f, 1.85f, 40.36f, 2.9f, 1.55f, 0.05f, floatArrayOf(0.25f, 0.55f, 0.95f), MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.8f)
  // Cozinha: bancada, fogao, geladeira, mesa de jantar
  box(29.8f, 0.55f, 41f, 1.2f, 1.1f, 4f, cream)
  box(29.8f, 1.16f, 41f, 1.35f, 0.12f, 4.2f, dark, collide = false)
  box(29.8f, 0.55f, 39.8f, 1.1f, 1.1f, 1.1f, metal, MaterialKind.CAR_METALLIC)
  box(29.8f, 1.05f, 48.9f, 1.2f, 2.1f, 1.2f, white)
  tableSet(25.5f, 48.3f)
  // Banheiro: box, vaso, pia (canto sudoeste)
  box(14.6f, 0.5f, 48.8f, 2.4f, 1.0f, 1.6f, white)
  box(17.2f, 0.45f, 49f, 0.75f, 0.9f, 0.9f, white)
  box(19f, 0.55f, 49.2f, 1.3f, 1.1f, 0.8f, white)
  box(19f, 1.7f, 49.6f, 1.1f, 1.1f, 0.1f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
  // Elevador do apartamento: poco a leste, entrada pela parede leste
  elevatorShaft(32.6f)
  interactPoints += InteractPoint(
    "elevador_chamar_5", "CHAMAR ELEVADOR", InteractKind.ELEVATOR_CALL, Vec3(30.1f, 0f, 43.8f), 2.6f,
  )
  interactPoints += InteractPoint(
    "cama_apartamento", "DORMIR / SALVAR", InteractKind.SLEEP_BED, Vec3(17.8f, 0f, 41f), 2.8f,
  )

  // ================= RESIDENCIAL REDLAND: CORREDOR 3o ANDAR =================
  // Sala x 40..54, z 40..52 (acesso so pelo elevador, cabine no fundo leste)
  room(45.5f, 45.5f, 11f, 11f, 4.2f, floorTile, cream, "none", 0f)
  box(45.5f, 0.09f, 46f, 9.5f, 0.05f, 3.2f, red, collide = false)
  box(47f, 4.5f, 39.8f, 11f, 0.8f, 0.5f, dark, collide = false)
  // Portas dos apartamentos 301/302/303 (norte) e 304/305 (sul)
  for (dx in listOf(42.5f, 45.5f, 48.5f)) {
    box(dx, 1.45f, 40.38f, 1.7f, 2.9f, 0.16f, woodDark, MaterialKind.WOOD_BARK, collide = false)
    box(dx, 1.35f, 40.52f, 1.35f, 2.6f, 0.10f, woodLight, MaterialKind.WOOD_BARK, collide = false)
    box(dx + 0.5f, 1.35f, 40.62f, 0.12f, 0.12f, 0.12f, floatArrayOf(0.92f, 0.75f, 0.30f), MaterialKind.CAR_METALLIC, collide = false)
    box(dx, 2.95f, 40.55f, 0.55f, 0.28f, 0.08f, dark, collide = false)
  }
  for (dx in listOf(43f, 47f)) {
    box(dx, 1.45f, 51.62f, 1.7f, 2.9f, 0.16f, woodDark, MaterialKind.WOOD_BARK, collide = false)
    box(dx, 1.35f, 51.48f, 1.35f, 2.6f, 0.10f, teal, MaterialKind.WOOD_BARK, collide = false)
    box(dx - 0.5f, 1.35f, 51.38f, 0.12f, 0.12f, 0.12f, floatArrayOf(0.92f, 0.75f, 0.30f), MaterialKind.CAR_METALLIC, collide = false)
  }
  // Janela sul, plantas, banco e quadro do corredor
  box(51f, 2.3f, 51.7f, 3.2f, 1.8f, 0.2f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
  box(41.2f, 0.5f, 41.2f, 0.9f, 1.0f, 0.9f, floatArrayOf(0.55f, 0.32f, 0.20f))
  box(41.2f, 1.5f, 41.2f, 1.3f, 1.1f, 1.3f, floatArrayOf(0.22f, 0.55f, 0.30f), MaterialKind.GRASS_FOLIAGE, collide = false)
  box(45f, 0.5f, 50.6f, 3.2f, 0.7f, 1.0f, teal)
  box(45f, 2.4f, 51.65f, 2.6f, 1.5f, 0.12f, wallAccent, collide = false)
  box(45f, 2.4f, 51.55f, 2.2f, 1.15f, 0.08f, floatArrayOf(0.95f, 0.72f, 0.25f), MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.35f)
  elevatorShaft(49.5f)
  interactPoints += InteractPoint(
    "elevador_chamar_3", "CHAMAR ELEVADOR", InteractKind.ELEVATOR_CALL, Vec3(47.0f, 0f, 43.8f), 2.6f,
  )

  // ================= PROPS DE MODELO EM REDLAND =================
  // Arvores, postes, bancos, ponto de onibus e carros estacionados
  val props = listOf(
    Triple("kc-ipe-amarelo.rgm", -22f, -22f), Triple("br-arvore-ipe.rgm", 22f, -22f),
    Triple("kc-buriti.rgm", -22f, 22f), Triple("sub-tree-large.rgm", 22f, 22f),
    Triple("kc-ipe-amarelo.rgm", -64f, -64f), Triple("br-arvore-ipe.rgm", 64f, -64f),
    Triple("sub-tree-large.rgm", -64f, 64f), Triple("kc-buriti.rgm", 64f, 64f),
  )
  for ((model, px, pz) in props) {
    addPlacement(ModelPlacement(model, px, pz, chunk = if (pz < 0f) "redland-norte" else "redland-sul"))
  }
  for (off in listOf(-48f, -24f, 24f, 48f)) {
    addPlacement(ModelPlacement("kay-streetlight.rgm", off, -61f, chunk = "redland-norte", collide = false))
    addPlacement(ModelPlacement("kay-streetlight.rgm", off, 61f, yawDeg = 180f, chunk = "redland-sul", collide = false))
    addPlacement(ModelPlacement("kay-bench.rgm", if (off < 0f) -18f else 18f, -23.5f, chunk = "redland-norte", collide = false))
    addPlacement(ModelPlacement("kc-banco-praca.rgm", if (off < 0f) -18f else 18f, 23.5f, yawDeg = 180f, chunk = "redland-sul", collide = false))
  }
  addPlacement(ModelPlacement("kc-ponto-onibus.rgm", -18f, -61f, chunk = "redland-norte"))
  addPlacement(ModelPlacement("kc-ponto-onibus.rgm", 18f, 61f, yawDeg = 180f, chunk = "redland-sul"))
  addPlacement(ModelPlacement("kc-orelhao.rgm", -23f, -18f, chunk = "redland-oeste", collide = false))
  addPlacement(ModelPlacement("kc-lixeira.rgm", 23f, 18f, chunk = "redland-leste", collide = false))
  addPlacement(ModelPlacement("kay-firehydrant.rgm", 23f, -23f, chunk = "redland-norte", collide = false))
  addPlacement(ModelPlacement("kay-car-sedan.rgm", -24f, -60.5f, yawDeg = 90f, chunk = "redland-norte"))
  addPlacement(ModelPlacement("kay-car-taxi.rgm", 24f, 60.5f, yawDeg = 270f, chunk = "redland-sul"))
  addPlacement(ModelPlacement("kc-carro.rgm", -60.5f, 24f, chunk = "redland-oeste"))
  addPlacement(ModelPlacement("kc-taxi.rgm", 60.5f, -24f, yawDeg = 180f, chunk = "redland-leste"))
  // Servicos publicos com modelo nos bairros
  // (2.6: bombeiros/policia/posto duplicados removidos dos lotes das torres)
  // (2.6: bombeiros/policia/posto duplicados removidos dos lotes das torres)
  // (2.6: bombeiros/policia/posto duplicados removidos dos lotes das torres)
}
