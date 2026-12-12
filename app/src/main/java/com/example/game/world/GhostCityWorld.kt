package com.example.game.world

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.game.model.MaterialKind
import com.example.game.model.NpcRole
import com.example.game.model.NpcState
import com.example.game.model.PlazaBench
import com.example.game.model.ShopCategory
import com.example.game.model.ShopDefinition
import com.example.game.model.ShopItem
import com.example.game.model.VehicleKind
import com.example.game.model.VehicleState
import com.example.game.model.WeaponKind
import com.example.game.model.WorldBoxPrimitive

class GhostCityWorld {
  val staticBoxes = ArrayList<WorldBoxPrimitive>()
  val solidColliders = ArrayList<AABB>()
  val cameraColliders = ArrayList<AABB>()
  val shops = ArrayList<ShopDefinition>()
  val benches = ArrayList<PlazaBench>()
  val treePositions = ArrayList<Vec3>()
  val lampPositions = ArrayList<Vec3>()
  val flowerPlanterPositions = ArrayList<Vec3>()

  // Monument & Fountain transform centers
  val monumentCenter = Vec3(0f, 0f, -8.5f)
  val fountainCenter = Vec3(0f, 0f, 3.8f)

  init {
    buildGroundAndStreets()
    buildCentralPlazaAndMonument()
    buildPerimeterSkylineAndShops()
    buildPropsTreesAndLamps()
    buildRedlandExpansion()
    buildFavelaHouses()
    buildRioPalmsAndUmbrellas()
    buildGreaterRedland()
  }

  private fun addBox(
    x: Float,
    y: Float,
    z: Float,
    sx: Float,
    sy: Float,
    sz: Float,
    color: FloatArray,
    material: MaterialKind,
    yawDeg: Float = 0f,
    emissive: Float = 0f,
    hasCollider: Boolean = true,
    blocksCamera: Boolean = true,
  ) {
    staticBoxes.add(
      WorldBoxPrimitive(
        x = x,
        y = y,
        z = z,
        sx = sx,
        sy = sy,
        sz = sz,
        color = color,
        material = material,
        yawDeg = yawDeg,
        emissiveStrength = emissive,
        hasCollider = hasCollider,
        blocksCamera = blocksCamera,
      )
    )
    if (hasCollider && yawDeg == 0f) {
      val box = AABB(
        minX = x - sx * 0.5f,
        minY = y - sy * 0.5f,
        minZ = z - sz * 0.5f,
        maxX = x + sx * 0.5f,
        maxY = y + sy * 0.5f,
        maxZ = z + sz * 0.5f,
      )
      solidColliders.add(box)
      if (blocksCamera) cameraColliders.add(box)
    }
  }

  private fun buildGroundAndStreets() {
    val asphalt = floatArrayOf(0.34f, 0.38f, 0.42f)
    val sidewalk = floatArrayOf(0.88f, 0.80f, 0.64f)
    val whiteLine = floatArrayOf(0.90f, 0.91f, 0.93f)

    // Base city ground slab: cidade grande (-180..180), grama ao redor do asfalto
    addBox(0f, -0.30f, 0f, 360f, 0.5f, 360f, floatArrayOf(0.22f, 0.72f, 0.34f), MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
    addBox(0f, -0.25f, 0f, 300f, 0.5f, 300f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)

    // Outer sidewalk ring around the plaza road (inner edge 34.5, outer 66)
    addBox(0f, 0.04f, -50.5f, 132f, 0.10f, 32f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.04f, 50.5f, 132f, 0.10f, 32f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(-50.5f, 0.04f, 0f, 32f, 0.10f, 69f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(50.5f, 0.04f, 0f, 32f, 0.10f, 69f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)

    // Dashed lane centerlines on the inner ring road (at radius 29.5)
    for (i in -6..6) {
      val p = i * 4.5f
      addBox(p, 0.015f, -29.5f, 2.2f, 0.02f, 0.22f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(p, 0.015f, 29.5f, 2.2f, 0.02f, 0.22f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(-29.5f, 0.015f, p, 0.22f, 0.02f, 2.2f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(29.5f, 0.015f, p, 0.22f, 0.02f, 2.2f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    }

    // Calcadao Rio: bordas teal/amarelas na calcada do anel interno (sem colisor,
    // faixa pintada no chao; passa rente as portas sem bloquear a passagem)
    val tealStrip = floatArrayOf(0.05f, 0.62f, 0.66f)
    val yellowStrip = floatArrayOf(0.97f, 0.80f, 0.28f)
    addBox(0f, 0.105f, -34.0f, 68.5f, 0.03f, 0.5f, tealStrip, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.105f, 34.0f, 68.5f, 0.03f, 0.5f, tealStrip, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(-34.0f, 0.105f, 0f, 0.5f, 0.03f, 68.5f, tealStrip, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(34.0f, 0.105f, 0f, 0.5f, 0.03f, 68.5f, tealStrip, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.105f, -34.8f, 69.5f, 0.03f, 0.4f, yellowStrip, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.105f, 34.8f, 69.5f, 0.03f, 0.4f, yellowStrip, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(-34.8f, 0.105f, 0f, 0.4f, 0.03f, 69.5f, yellowStrip, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(34.8f, 0.105f, 0f, 0.4f, 0.03f, 69.5f, yellowStrip, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)

    // Zebra crosswalks connecting Central Plaza to outer sidewalks
    for (s in -2..2) {
      val off = s * 1.1f
      // South crosswalk
      addBox(off, 0.018f, 29.5f, 0.55f, 0.02f, 4.6f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      // North crosswalk
      addBox(off, 0.018f, -29.5f, 0.55f, 0.02f, 4.6f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      // West crosswalk
      addBox(-29.5f, 0.018f, off, 4.6f, 0.02f, 0.55f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      // East crosswalk
      addBox(29.5f, 0.018f, off, 4.6f, 0.02f, 0.55f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    }
  }

  private fun buildCentralPlazaAndMonument() {
    val grass = floatArrayOf(0.24f, 0.74f, 0.36f)
    val grassBorder = floatArrayOf(0.92f, 0.84f, 0.66f)
    val plazaCurb = floatArrayOf(0.90f, 0.82f, 0.66f)
    val walkwayTile = floatArrayOf(0.96f, 0.92f, 0.82f)
    val patioInlay = floatArrayOf(0.62f, 0.86f, 0.84f)
    val burgundy = floatArrayOf(0.26f, 0.09f, 0.16f)
    val darkSign = floatArrayOf(0.10f, 0.04f, 0.07f)
    val pinkGlow = floatArrayOf(1.00f, 0.38f, 0.68f)
    val marbleTop = floatArrayOf(0.94f, 0.93f, 0.95f)
    val stonePool = floatArrayOf(0.45f, 0.49f, 0.54f)

    // Raised Plaza Island Base (-24.5..24.5)
    addBox(0f, 0.04f, 0f, 49.4f, 0.10f, 49.4f, plazaCurb, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    // Lush emerald park lawns
    addBox(0f, 0.08f, 0f, 46.8f, 0.08f, 46.8f, grass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)

    // Decorative stone curb framing the 4 green quadrants
    addBox(-14.2f, 0.10f, -13.5f, 18.2f, 0.09f, 19.6f, grassBorder, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(-14.2f, 0.11f, -13.5f, 17.5f, 0.09f, 18.9f, grass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
    addBox(14.2f, 0.10f, -13.5f, 18.2f, 0.09f, 19.6f, grassBorder, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(14.2f, 0.11f, -13.5f, 17.5f, 0.09f, 18.9f, grass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
    addBox(-14.2f, 0.10f, 16.0f, 18.2f, 0.09f, 14.6f, grassBorder, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(-14.2f, 0.11f, 16.0f, 17.5f, 0.09f, 13.9f, grass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
    addBox(14.2f, 0.10f, 16.0f, 18.2f, 0.09f, 14.6f, grassBorder, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(14.2f, 0.11f, 16.0f, 17.5f, 0.09f, 13.9f, grass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)

    // Central Marble Promenade & East-West Cross Avenue (meeting at Chafariz z = 3.8)
    addBox(0f, 0.115f, 0f, 7.6f, 0.08f, 49.0f, walkwayTile, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.115f, 3.8f, 49.0f, 0.08f, 6.4f, walkwayTile, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)

    // Faixas do calcadao nas bordas da promenade (teal / amarelo areia, sem colisor)
    addBox(-4.05f, 0.165f, 0f, 0.45f, 0.03f, 44f, floatArrayOf(0.05f, 0.62f, 0.66f), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(4.05f, 0.165f, 0f, 0.45f, 0.03f, 44f, floatArrayOf(0.05f, 0.62f, 0.66f), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.165f, 0.5f, 44f, 0.03f, 0.45f, floatArrayOf(0.97f, 0.80f, 0.28f), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.165f, 7.1f, 44f, 0.03f, 0.45f, floatArrayOf(0.97f, 0.80f, 0.28f), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)

    // Fountain Rotunda Court around (0, 3.8)
    addBox(0f, 0.12f, 3.8f, 14.2f, 0.08f, 14.2f, patioInlay, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.125f, 3.8f, 12.8f, 0.08f, 12.8f, walkwayTile, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)

    // Grand Monument Court around (0, -8.5)
    addBox(0f, 0.12f, -8.5f, 17.2f, 0.08f, 11.4f, patioInlay, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.125f, -8.5f, 15.8f, 0.08f, 10.2f, walkwayTile, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)

    // --- CENTRAL CHAFARIZ (FOUNTAIN) at (0, 0, 3.8) ---
    val fz = fountainCenter.z
    // Stepped octagonal-style marble base & basin walls
    addBox(0f, 0.22f, fz, 6.4f, 0.18f, 6.4f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.26f, fz, 5.4f, 0.16f, 5.4f, stonePool, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    // Raised basin rims (4 walls)
    addBox(0f, 0.42f, fz + 2.65f, 5.6f, 0.34f, 0.34f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.42f, fz - 2.65f, 5.6f, 0.34f, 0.34f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(-2.65f, 0.42f, fz, 0.34f, 0.34f, 5.6f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(2.65f, 0.42f, fz, 0.34f, 0.34f, 5.6f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    // Rotated inner corners for a sleek chamfered octagonal rim
    addBox(0f, 0.42f, fz, 5.15f, 0.30f, 5.15f, marbleTop, MaterialKind.PLAZA_TILE, yawDeg = 45f, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.44f, fz, 4.60f, 0.30f, 4.60f, stonePool, MaterialKind.MATTE_PLASTER, yawDeg = 45f, hasCollider = false, blocksCamera = false)
    // Center tiered column & upper splash bowl
    addBox(0f, 0.62f, fz, 0.95f, 0.68f, 0.95f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.92f, fz, 2.20f, 0.16f, 2.20f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 1.15f, fz, 0.48f, 0.45f, 0.48f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    // Agua turquesa viva da bacia (disco em losango sobre a pedra) + tigela superior
    addBox(0f, 0.57f, fz, 4.35f, 0.06f, 4.35f, floatArrayOf(0.10f, 0.75f, 0.82f), MaterialKind.GLASS_STOREFRONT, yawDeg = 45f, emissive = 0.35f, hasCollider = false, blocksCamera = false)
    addBox(0f, 1.02f, fz, 1.80f, 0.05f, 1.80f, floatArrayOf(0.10f, 0.75f, 0.82f), MaterialKind.GLASS_STOREFRONT, emissive = 0.35f, hasCollider = false, blocksCamera = false)
    // Soft glowing underwater rim accent
    addBox(0f, 0.32f, fz, 1.4f, 0.08f, 1.4f, floatArrayOf(0.32f, 0.86f, 1.0f), MaterialKind.EMISSIVE_NEON, emissive = 0.65f, hasCollider = false, blocksCamera = false)
    solidColliders.add(AABB(-2.95f, 0f, fz - 2.95f, 2.95f, 1.5f, fz + 2.95f))

    // --- HERO MONUMENT PEDESTAL & GIANT ILLUMINATED "REDLAND" SIGN at (0, 0, -8.5) ---
    val mz = monumentCenter.z
    addBox(0f, 0.22f, mz, 10.2f, 0.28f, 6.0f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = true, blocksCamera = false)
    addBox(0f, 0.95f, mz, 8.2f, 1.24f, 3.8f, burgundy, MaterialKind.MATTE_PLASTER, hasCollider = true, blocksCamera = false)
    addBox(0f, 1.62f, mz, 8.5f, 0.12f, 4.1f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)

    // Large Front Sign Board ("REDLAND - A CIDADE DO AMOR - REDGOV") facing South
    addBox(0f, 1.02f, mz + 1.96f, 7.45f, 1.08f, 0.18f, darkSign, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(0f, 1.58f, mz + 1.99f, 7.55f, 0.07f, 0.20f, pinkGlow, MaterialKind.EMISSIVE_NEON, emissive = 0.90f, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.46f, mz + 1.99f, 7.55f, 0.07f, 0.20f, pinkGlow, MaterialKind.EMISSIVE_NEON, emissive = 0.90f, hasCollider = false, blocksCamera = false)
    addBox(-3.75f, 1.02f, mz + 1.99f, 0.08f, 1.12f, 0.20f, pinkGlow, MaterialKind.EMISSIVE_NEON, emissive = 0.90f, hasCollider = false, blocksCamera = false)
    addBox(3.75f, 1.02f, mz + 1.99f, 0.08f, 1.12f, 0.20f, pinkGlow, MaterialKind.EMISSIVE_NEON, emissive = 0.90f, hasCollider = false, blocksCamera = false)

    // Back Sign Board facing North
    addBox(0f, 1.02f, mz - 1.96f, 7.45f, 1.08f, 0.18f, darkSign, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(0f, 1.58f, mz - 1.99f, 7.55f, 0.07f, 0.20f, pinkGlow, MaterialKind.EMISSIVE_NEON, emissive = 0.90f, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.46f, mz - 1.99f, 7.55f, 0.07f, 0.20f, pinkGlow, MaterialKind.EMISSIVE_NEON, emissive = 0.90f, hasCollider = false, blocksCamera = false)

    // Four sleek illuminated corner bollards flanking the monument dais
    val bollardCoords = listOf(
      -4.7f to (mz + 2.6f), 4.7f to (mz + 2.6f),
      -4.7f to (mz - 2.6f), 4.7f to (mz - 2.6f),
    )
    for ((bx, bz) in bollardCoords) {
      addBox(bx, 0.56f, bz, 0.36f, 0.72f, 0.36f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
      addBox(bx, 0.98f, bz, 0.32f, 0.16f, 0.32f, pinkGlow, MaterialKind.EMISSIVE_NEON, emissive = 0.85f, hasCollider = false, blocksCamera = false)
    }
  }

  private fun buildPerimeterSkylineAndShops() {
    val terracotta = floatArrayOf(0.98f, 0.62f, 0.52f)
    val sandyYellow = floatArrayOf(0.98f, 0.85f, 0.55f)
    val skyBlueTower = floatArrayOf(0.55f, 0.80f, 0.95f)
    val warmCream = floatArrayOf(0.98f, 0.94f, 0.84f)
    val pinkPastel = floatArrayOf(0.98f, 0.72f, 0.80f)
    val mintPastel = floatArrayOf(0.62f, 0.90f, 0.74f)
    val lilacPastel = floatArrayOf(0.82f, 0.74f, 0.96f)
    val darkAwning = floatArrayOf(0.05f, 0.42f, 0.45f) // toldos verde-petroleo
    val interiorFloor = floatArrayOf(0.76f, 0.74f, 0.70f)
    val interiorWall = floatArrayOf(0.91f, 0.88f, 0.83f)
    val woodCounter = floatArrayOf(0.42f, 0.26f, 0.16f)
    val glassTint = floatArrayOf(0.58f, 0.78f, 0.90f)

    // --- NORTH SKYLINE TOWERS (Iconic background behind the Heart Monument!) ---
    // Center Tall Tower (behind monument at z = -44)
    addBox(0f, 15f, -46f, 11f, 30f, 10f, sandyYellow, MaterialKind.BUILDING_WINDOWS)
    addBox(0f, 30.4f, -46f, 11.4f, 0.8f, 10.4f, darkAwning, MaterialKind.MATTE_PLASTER, hasCollider = false)

    // --- FUNCTIONAL SHOP 1: CAFÉ & BURGER GHOST (North-West at x = -14, z = -40, doorway at z = -35) ---
    buildAccessibleShopNorthFacing(
      centerX = -14f,
      frontZ = -35f,
      towerColor = terracotta,
      towerHeight = 23f,
      accentColor = floatArrayOf(1.0f, 0.68f, 0.25f),
      floorColor = interiorFloor,
      wallColor = interiorWall,
      counterColor = woodCounter,
      glassColor = glassTint,
      awningColor = darkAwning,
    )
    shops += ShopDefinition(
      id = "shop_cafe",
      name = "Café & Burger Red",
      subtitle = "Lanchonete 24h • Praça Norte",
      category = ShopCategory.RESTAURANT,
      clerkName = "Lucas (Atendente)",
      clerkGreeting = "Bem-vindo ao Café & Burger Red! Quer um lanche quentinho?",
      doorPosition = Vec3(-14f, 0f, -35f),
      clerkPosition = Vec3(-14f, 0f, -42.5f),
      interiorBounds = AABB(-19.2f, 0f, -44f, -8.8f, 4f, -35.2f),
      items = listOf(
        ShopItem("burger_ghost", "X-Red Burger", "Hambúrguer artesanal duplo com queijo cheddar.", 22, 42f, 10f),
        ShopItem("salgado_coxinha", "Coxinha Dourada", "Salgado crocante recheado com frango temperado.", 9, 20f, 3f),
        ShopItem("combo_cafe", "Café Expresso + Pão", "Energia rápida para explorar Redland.", 14, 26f, 5f),
        ShopItem("agua_cafe", "Água Mineral 500ml", "Hidratação pura e refrescante.", 5, 14f, 2f, isDrink = true),
      ),
    )

    // --- FUNCTIONAL SHOP 2: MERCADO CENTRAL (North-East at x = +14, z = -40, doorway at z = -35) ---
    buildAccessibleShopNorthFacing(
      centerX = 14f,
      frontZ = -35f,
      towerColor = skyBlueTower,
      towerHeight = 27f,
      accentColor = floatArrayOf(0.25f, 0.85f, 0.55f),
      floorColor = interiorFloor,
      wallColor = interiorWall,
      counterColor = floatArrayOf(0.22f, 0.36f, 0.45f),
      glassColor = glassTint,
      awningColor = darkAwning,
    )
    shops += ShopDefinition(
      id = "shop_mercado",
      name = "Mercado Central",
      subtitle = "Conveniência & Mercearia",
      category = ShopCategory.MARKET,
      clerkName = "Mariana (Caixa)",
      clerkGreeting = "Olá! Temos lanches rápidos, salgados e suprimentos no Mercado Central.",
      doorPosition = Vec3(14f, 0f, -35f),
      clerkPosition = Vec3(14f, 0f, -42.5f),
      interiorBounds = AABB(8.8f, 0f, -44f, 19.2f, 4f, -35.2f),
      items = listOf(
        ShopItem("sanduiche_nat", "Sanduíche Natural", "Pão integral, peito de peru e salada fresca.", 15, 30f, 6f),
        ShopItem("marmita_exec", "Marmita Redland", "Prato completo com arroz, feijão e bife acebolado.", 28, 58f, 14f),
        ShopItem("barra_cereal", "Barra Energética", "Lanche leve para guardar na mochila.", 7, 15f, 2f),
        ShopItem("refri_lata", "Refrigerante Cola", "Lata bem gelada 350ml.", 8, 18f, 0f, isDrink = true),
      ),
    )

    // --- FUNCTIONAL SHOP 3: AÇAÍ & DRINKS (West side at x = -40, z = 0, doorway at x = -35 facing East +X) ---
    buildAccessibleShopWestFacing(
      frontX = -35f,
      centerZ = 0f,
      towerColor = pinkPastel,
      towerHeight = 19f,
      accentColor = floatArrayOf(0.88f, 0.32f, 0.82f),
      floorColor = interiorFloor,
      wallColor = interiorWall,
      counterColor = floatArrayOf(0.38f, 0.16f, 0.42f),
      glassColor = glassTint,
      awningColor = darkAwning,
    )
    shops += ShopDefinition(
      id = "shop_acai",
      name = "Açaí & Drinks",
      subtitle = "Bebidas Geladas & Açaí",
      category = ShopCategory.DRINKS,
      clerkName = "Rafael (Barista)",
      clerkGreeting = "Fala aí! Açaí turbinado e bebidas trincando na hora!",
      doorPosition = Vec3(-35f, 0f, 0f),
      clerkPosition = Vec3(-42.5f, 0f, 0f),
      interiorBounds = AABB(-44f, 0f, -5.2f, -35.2f, 4f, 5.2f),
      items = listOf(
        ShopItem("acai_500", "Açaí Turbinado 500ml", "Com granola, banana e leite condensado.", 20, 45f, 8f),
        ShopItem("suco_laranja", "Suco Natural 400ml", "Laranja fresca espremida na hora.", 10, 22f, 5f, isDrink = true),
        ShopItem("energetico", "Red Energy 473ml", "Recarrega a energia para correr pela cidade.", 12, 24f, 2f, isDrink = true),
        ShopItem("agua_coco", "Água de Coco Gelada", "Refresco tropical natural.", 8, 18f, 4f, isDrink = true),
      ),
    )

    // --- ADDITIONAL SKYLINE BLOCKS AROUND THE PLAZA (East, South, Corners) ---
    // North-West & North-East corner towers
    addBox(-34f, 11f, -43f, 14f, 22f, 12f, warmCream, MaterialKind.BUILDING_WINDOWS)
    addBox(34f, 12.5f, -43f, 14f, 25f, 12f, pinkPastel, MaterialKind.BUILDING_WINDOWS)

    // West side flanking buildings (around Açaí shop)
    addBox(-42f, 9f, -18f, 12f, 18f, 16f, mintPastel, MaterialKind.BUILDING_WINDOWS)
    addBox(-42f, 10.5f, 18f, 12f, 21f, 16f, sandyYellow, MaterialKind.BUILDING_WINDOWS)
    addBox(-36f, 2.0f, 18f, 0.3f, 0.7f, 8f, darkAwning, MaterialKind.MATTE_PLASTER, hasCollider = false) // "GARAGEM" awning

    // East side skyline ("FARMÁCIA" & "CAFÉ" facades like in screenshot)
    addBox(42f, 9.5f, -15f, 12f, 19f, 18f, lilacPastel, MaterialKind.BUILDING_WINDOWS)
    addBox(42f, 11f, 12f, 12f, 22f, 20f, skyBlueTower, MaterialKind.BUILDING_WINDOWS)
    addBox(36f, 3.6f, -15f, 1.2f, 0.5f, 14f, darkAwning, MaterialKind.MATTE_PLASTER, hasCollider = false)
    addBox(36f, 3.6f, 12f, 1.2f, 0.5f, 16f, darkAwning, MaterialKind.MATTE_PLASTER, hasCollider = false)

    // South side skyline (behind player spawn)
    addBox(-22f, 10f, 44f, 18f, 20f, 12f, mintPastel, MaterialKind.BUILDING_WINDOWS)
    addBox(0f, 12f, 46f, 16f, 24f, 12f, terracotta, MaterialKind.BUILDING_WINDOWS)
    addBox(22f, 9.5f, 44f, 18f, 19f, 12f, pinkPastel, MaterialKind.BUILDING_WINDOWS)
  }

  private fun buildAccessibleShopNorthFacing(
    centerX: Float,
    frontZ: Float,
    towerColor: FloatArray,
    towerHeight: Float,
    accentColor: FloatArray,
    floorColor: FloatArray,
    wallColor: FloatArray,
    counterColor: FloatArray,
    glassColor: FloatArray,
    awningColor: FloatArray,
  ) {
    val width = 12f
    val depth = 9.5f
    val backZ = frontZ - depth
    val midZ = (frontZ + backZ) * 0.5f

    // Upper tower resting cleanly above the 4.2m ground floor
    addBox(centerX, 4.2f + towerHeight * 0.5f, midZ, width, towerHeight, depth, towerColor, MaterialKind.BUILDING_WINDOWS)
    // Interior floor & ceiling
    addBox(centerX, 0.06f, midZ, width - 0.4f, 0.08f, depth, floorColor, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(centerX, 4.1f, midZ, width, 0.3f, depth, wallColor, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    // Back & Side walls
    addBox(centerX, 2.0f, backZ, width, 4.0f, 0.45f, wallColor, MaterialKind.MATTE_PLASTER)
    addBox(centerX - width * 0.5f + 0.22f, 2.0f, midZ, 0.45f, 4.0f, depth, wallColor, MaterialKind.MATTE_PLASTER)
    addBox(centerX + width * 0.5f - 0.22f, 2.0f, midZ, 0.45f, 4.0f, depth, wallColor, MaterialKind.MATTE_PLASTER)

    // Front glass walls leaving a 3.4m wide open doorway in the center!
    addBox(centerX - 3.8f, 2.0f, frontZ, 4.0f, 4.0f, 0.35f, glassColor, MaterialKind.GLASS_STOREFRONT)
    addBox(centerX + 3.8f, 2.0f, frontZ, 4.0f, 4.0f, 0.35f, glassColor, MaterialKind.GLASS_STOREFRONT)
    // Door header & glowing sign awning
    addBox(centerX, 3.65f, frontZ, 3.6f, 0.7f, 0.4f, awningColor, MaterialKind.MATTE_PLASTER, hasCollider = false)
    addBox(centerX, 4.05f, frontZ + 0.55f, width + 0.4f, 0.65f, 1.4f, awningColor, MaterialKind.MATTE_PLASTER, hasCollider = false)
    addBox(centerX, 4.10f, frontZ + 1.28f, width * 0.75f, 0.22f, 0.08f, accentColor, MaterialKind.EMISSIVE_NEON, emissive = 0.9f, hasCollider = false)

    // Interior service counter & display shelves
    addBox(centerX, 0.55f, backZ + 2.4f, 6.4f, 1.1f, 0.9f, counterColor, MaterialKind.WOOD_BARK)
    addBox(centerX - 3.6f, 1.2f, backZ + 0.7f, 2.2f, 2.2f, 0.6f, counterColor, MaterialKind.WOOD_BARK)
    addBox(centerX + 3.6f, 1.2f, backZ + 0.7f, 2.2f, 2.2f, 0.6f, accentColor, MaterialKind.MATTE_PLASTER)
  }

  private fun buildAccessibleShopWestFacing(
    frontX: Float,
    centerZ: Float,
    towerColor: FloatArray,
    towerHeight: Float,
    accentColor: FloatArray,
    floorColor: FloatArray,
    wallColor: FloatArray,
    counterColor: FloatArray,
    glassColor: FloatArray,
    awningColor: FloatArray,
  ) {
    val depth = 9.5f
    val width = 12f
    val backX = frontX - depth
    val midX = (frontX + backX) * 0.5f

    addBox(midX, 4.2f + towerHeight * 0.5f, centerZ, depth, towerHeight, width, towerColor, MaterialKind.BUILDING_WINDOWS)
    addBox(midX, 0.06f, centerZ, depth, 0.08f, width - 0.4f, floorColor, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(midX, 4.1f, centerZ, depth, 0.3f, width, wallColor, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)

    // Back & Side walls
    addBox(backX, 2.0f, centerZ, 0.45f, 4.0f, width, wallColor, MaterialKind.MATTE_PLASTER)
    addBox(midX, 2.0f, centerZ - width * 0.5f + 0.22f, depth, 4.0f, 0.45f, wallColor, MaterialKind.MATTE_PLASTER)
    addBox(midX, 2.0f, centerZ + width * 0.5f - 0.22f, depth, 4.0f, 0.45f, wallColor, MaterialKind.MATTE_PLASTER)

    // Front glass walls with 3.4m center doorway
    addBox(frontX, 2.0f, centerZ - 3.8f, 0.35f, 4.0f, 4.0f, glassColor, MaterialKind.GLASS_STOREFRONT)
    addBox(frontX, 2.0f, centerZ + 3.8f, 0.35f, 4.0f, 4.0f, glassColor, MaterialKind.GLASS_STOREFRONT)
    addBox(frontX, 3.65f, centerZ, 0.4f, 0.7f, 3.6f, awningColor, MaterialKind.MATTE_PLASTER, hasCollider = false)
    addBox(frontX + 0.55f, 4.05f, centerZ, 1.4f, 0.65f, width + 0.4f, awningColor, MaterialKind.MATTE_PLASTER, hasCollider = false)
    addBox(frontX + 1.28f, 4.10f, centerZ, 0.08f, 0.22f, width * 0.75f, accentColor, MaterialKind.EMISSIVE_NEON, emissive = 0.9f, hasCollider = false)

    // Counter inside
    addBox(backX + 2.4f, 0.55f, centerZ, 0.9f, 1.1f, 6.4f, counterColor, MaterialKind.WOOD_BARK)
    addBox(backX + 0.7f, 1.2f, centerZ - 3.4f, 0.6f, 2.2f, 2.2f, accentColor, MaterialKind.MATTE_PLASTER)
  }

  private fun addDetailedBench(cx: Float, cz: Float, yawDeg: Float) {
    val woodWarm = floatArrayOf(0.56f, 0.34f, 0.19f)
    val ironDark = floatArrayOf(0.16f, 0.18f, 0.22f)
    val rad = yawDeg * (kotlin.math.PI.toFloat() / 180f)
    val c = kotlin.math.cos(rad)
    val s = kotlin.math.sin(rad)

    fun addLocalPart(lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, sz: Float, col: FloatArray) {
      val wx = cx + lx * c + lz * s
      val wz = cz - lx * s + lz * c
      addBox(wx, ly, wz, sx, sy, sz, col, MaterialKind.WOOD_BARK, yawDeg = yawDeg, hasCollider = false, blocksCamera = false)
    }

    // Iron side legs + armrests (bench faces local +Z)
    addLocalPart(-0.92f, 0.34f, 0.0f, 0.10f, 0.40f, 0.64f, ironDark)
    addLocalPart( 0.92f, 0.34f, 0.0f, 0.10f, 0.40f, 0.64f, ironDark)
    addLocalPart(-0.92f, 0.66f, -0.04f, 0.10f, 0.08f, 0.58f, ironDark)
    addLocalPart( 0.92f, 0.66f, -0.04f, 0.10f, 0.08f, 0.58f, ironDark)
    // Wooden seat planks
    addLocalPart(0f, 0.48f,  0.14f, 2.04f, 0.08f, 0.24f, woodWarm)
    addLocalPart(0f, 0.48f, -0.14f, 2.04f, 0.08f, 0.24f, woodWarm)
    // Wooden backrest planks
    addLocalPart(0f, 0.78f, -0.28f, 2.04f, 0.16f, 0.08f, woodWarm)
    addLocalPart(0f, 0.98f, -0.30f, 2.04f, 0.16f, 0.08f, woodWarm)

    // Unified physics collider for the bench regardless of angle
    solidColliders.add(AABB(cx - 0.95f, 0f, cz - 0.95f, cx + 0.95f, 1.1f, cz + 0.95f))
    benches += PlazaBench(
      id = "bench_${benches.size + 1}",
      center = Vec3(cx, 0f, cz),
      yawDeg = yawDeg,
    )
  }

  private fun buildPropsTreesAndLamps() {
    val stonePlanter = floatArrayOf(0.72f, 0.70f, 0.68f)

    // Neat ornamental flower planters framing the Monument, Fountain, and South Promenade
    val planters = listOf(
      Vec3(-5.5f, 0f, 18.0f),
      Vec3( 5.5f, 0f, 18.0f),
      Vec3(-9.2f, 0f,  0.0f),
      Vec3( 9.2f, 0f,  0.0f),
      Vec3(-9.2f, 0f,  7.6f),
      Vec3( 9.2f, 0f,  7.6f),
      Vec3(-6.4f, 0f, -4.4f),
      Vec3( 6.4f, 0f, -4.4f),
    )
    for (p in planters) {
      flowerPlanterPositions += p
      addBox(p.x, 0.42f, p.z, 3.4f, 0.62f, 1.35f, stonePlanter, MaterialKind.PLAZA_TILE, blocksCamera = false)
    }

    // 8 Detailed Park Benches facing the Fountain Rotunda and Monument Promenade
    addDetailedBench(-5.5f, -1.7f,  45f)
    addDetailedBench( 5.5f, -1.7f, -45f)
    addDetailedBench(-5.5f,  9.3f, 135f)
    addDetailedBench( 5.5f,  9.3f, -135f)
    addDetailedBench(-4.8f, 14.2f,  90f)
    addDetailedBench( 4.8f, 14.2f, -90f)
    addDetailedBench(-7.2f, -8.5f,  90f)
    addDetailedBench( 7.2f, -8.5f, -90f)

    // Symmetrical Lush Stylized Trees across all 4 quadrants
    treePositions += listOf(
      Vec3(-14.5f, 0f,  14.5f),
      Vec3( 14.5f, 0f,  14.5f),
      Vec3(-14.5f, 0f, -14.5f),
      Vec3( 14.5f, 0f, -14.5f),
      Vec3(-19.5f, 0f,   9.8f),
      Vec3( 19.5f, 0f,   9.8f),
      Vec3(-19.5f, 0f,  -3.5f),
      Vec3( 19.5f, 0f,  -3.5f),
      Vec3(-11.5f, 0f, -19.5f),
      Vec3( 11.5f, 0f, -19.5f),
    )
    for (t in treePositions) {
      solidColliders.add(AABB(t.x - 0.60f, 0f, t.z - 0.60f, t.x + 0.60f, 4f, t.z + 0.60f))
    }

    // Symmetrical Streetlamps along walkways and plaza corners
    lampPositions += listOf(
      Vec3(-4.8f, 0f,  20.5f),
      Vec3( 4.8f, 0f,  20.5f),
      Vec3(-4.8f, 0f,  11.0f),
      Vec3( 4.8f, 0f,  11.0f),
      Vec3(-6.2f, 0f,  -3.2f),
      Vec3( 6.2f, 0f,  -3.2f),
      Vec3(-6.2f, 0f, -13.4f),
      Vec3( 6.2f, 0f, -13.4f),
      Vec3(-16.0f, 0f,  0.1f),
      Vec3( 16.0f, 0f,  7.5f),
      Vec3(-22.5f, 0f, -22.5f),
      Vec3( 22.5f, 0f, -22.5f),
      Vec3(-22.5f, 0f,  22.5f),
      Vec3( 22.5f, 0f,  22.5f),
    )
  }

  /**
   * Expansão de Redland: novos bairros ao redor da praça central, inspirados na
   * capa do jogo — Morro Redland (nordeste, com letreiro iluminado), Ponte
   * Vermelha (sul), Parque Redland (sudeste) e Posto Redland (sudoeste), ligados
   * pela Avenida Redland, um segundo anel viário em volta da cidade.
   */
  private fun buildRedlandExpansion() {
    val asphalt = floatArrayOf(0.34f, 0.38f, 0.42f)
    val whiteLine = floatArrayOf(0.90f, 0.91f, 0.93f)
    val redDeck = floatArrayOf(0.55f, 0.12f, 0.18f)
    val redNeon = floatArrayOf(1.00f, 0.15f, 0.25f)
    val rockDark = floatArrayOf(0.62f, 0.52f, 0.44f)
    val rockTop = floatArrayOf(0.26f, 0.72f, 0.36f)
    val terracotta = floatArrayOf(0.98f, 0.62f, 0.52f)
    val sandyYellow = floatArrayOf(0.98f, 0.85f, 0.55f)
    val skyBlueTower = floatArrayOf(0.55f, 0.80f, 0.95f)
    val warmCream = floatArrayOf(0.98f, 0.94f, 0.84f)
    val pinkPastel = floatArrayOf(0.98f, 0.72f, 0.80f)
    val mintPastel = floatArrayOf(0.62f, 0.90f, 0.74f)
    val lilacPastel = floatArrayOf(0.82f, 0.74f, 0.96f)
    val darkAwning = floatArrayOf(0.05f, 0.42f, 0.45f) // toldos verde-petroleo

    // --- AVENIDA REDLAND: segundo anel viário (raio ~55) ---
    addBox(0f, 0.012f, -55f, 124f, 0.02f, 6f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.012f, 55f, 124f, 0.02f, 6f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
    addBox(-55f, 0.012f, 0f, 6f, 0.02f, 124f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
    addBox(55f, 0.012f, 0f, 6f, 0.02f, 124f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
    for (i in -8..8) {
      val p = i * 6.5f
      addBox(p, 0.018f, -55f, 3.0f, 0.02f, 0.25f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(p, 0.018f, 55f, 3.0f, 0.02f, 0.25f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(-55f, 0.018f, p, 0.25f, 0.02f, 3.0f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(55f, 0.018f, p, 0.25f, 0.02f, 3.0f, whiteLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    }

    // --- MORRO REDLAND (nordeste): morro em terraços + letreiro iluminado ---
    addBox(66f, 1.0f, -66f, 30f, 2f, 30f, rockDark, MaterialKind.MATTE_PLASTER)
    addBox(66f, 2.6f, -66f, 22f, 1.6f, 22f, rockDark, MaterialKind.MATTE_PLASTER)
    addBox(66f, 4.0f, -66f, 14f, 1.4f, 14f, rockTop, MaterialKind.GRASS_FOLIAGE)
    // Pilares e barra neon do letreiro REDLAND no topo do morro
    addBox(58f, 7.5f, -79f, 1.2f, 6f, 1.2f, darkAwning, MaterialKind.MATTE_PLASTER)
    addBox(74f, 7.5f, -79f, 1.2f, 6f, 1.2f, darkAwning, MaterialKind.MATTE_PLASTER)
    addBox(66f, 10.8f, -79f, 18f, 1.4f, 1f, redNeon, MaterialKind.EMISSIVE_NEON, emissive = 0.95f, hasCollider = false, blocksCamera = false)

    // --- PONTE VERMELHA (sul): tabuleiro sobre a avenida sul ---
    addBox(0f, 2.4f, 58f, 60f, 0.6f, 8f, redDeck, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(0f, 3.3f, 54.1f, 60f, 0.6f, 0.4f, redNeon, MaterialKind.EMISSIVE_NEON, emissive = 0.85f, hasCollider = false, blocksCamera = false)
    addBox(0f, 3.3f, 61.9f, 60f, 0.6f, 0.4f, redNeon, MaterialKind.EMISSIVE_NEON, emissive = 0.85f, hasCollider = false, blocksCamera = false)
    for (px in listOf(-20f, -7f, 7f, 20f)) {
      addBox(px, 1.0f, 58f, 1.6f, 2f, 1.6f, rockDark, MaterialKind.MATTE_PLASTER)
    }

    // --- NOVOS BAIRROS: torres no anel externo ---
    addBox(-70f, 14f, -70f, 16f, 28f, 14f, terracotta, MaterialKind.BUILDING_WINDOWS) // Bairro Alto NW
    addBox(72f, 12f, -38f, 14f, 24f, 16f, skyBlueTower, MaterialKind.BUILDING_WINDOWS) // Bairro Alto NE
    addBox(72f, 13f, 10f, 12f, 26f, 14f, pinkPastel, MaterialKind.BUILDING_WINDOWS) // Leste
    addBox(-72f, 12f, -10f, 12f, 24f, 14f, mintPastel, MaterialKind.BUILDING_WINDOWS) // Oeste
    addBox(70f, 11f, 40f, 18f, 22f, 14f, warmCream, MaterialKind.BUILDING_WINDOWS) // Vila Sul SE
    addBox(-70f, 10f, 40f, 16f, 20f, 16f, sandyYellow, MaterialKind.BUILDING_WINDOWS) // Vila Sul SW
    addBox(-70f, 7f, 70f, 14f, 14f, 12f, lilacPastel, MaterialKind.BUILDING_WINDOWS) // Sul-Oeste
    addBox(70f, 8f, 72f, 14f, 16f, 12f, skyBlueTower, MaterialKind.BUILDING_WINDOWS) // Sul-Leste

    // --- PARQUE REDLAND (sudeste): gramado, árvores e bancos ---
    val parkGrass = floatArrayOf(0.24f, 0.74f, 0.36f)
    addBox(48f, 0.08f, 48f, 20f, 0.08f, 20f, parkGrass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
    addDetailedBench(44f, 42f, 180f)
    addDetailedBench(52f, 54f, 0f)
    val parkTrees = listOf(
      Vec3(40f, 0f, 42f), Vec3(56f, 0f, 42f),
      Vec3(40f, 0f, 54f), Vec3(56f, 0f, 54f),
    )
    treePositions += parkTrees
    for (t in parkTrees) {
      solidColliders.add(AABB(t.x - 0.60f, 0f, t.z - 0.60f, t.x + 0.60f, 4f, t.z + 0.60f))
    }

    // --- POSTO REDLAND (sudoeste): cobertura, pilares e bombas ---
    addBox(-58f, 4.2f, 28f, 14f, 0.6f, 10f, redDeck, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    addBox(-58f, 4.6f, 28f, 14.4f, 0.25f, 10.4f, redNeon, MaterialKind.EMISSIVE_NEON, emissive = 0.8f, hasCollider = false, blocksCamera = false)
    for ((px, pz) in listOf(-64f to 24f, -52f to 24f, -64f to 32f, -52f to 32f)) {
      addBox(px, 2.0f, pz, 0.5f, 4f, 0.5f, darkAwning, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    }
    for (px in listOf(-62f, -58f, -54f)) {
      addBox(px, 0.7f, 28f, 1f, 1.4f, 0.6f, floatArrayOf(0.92f, 0.92f, 0.94f), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    }

    // --- Mais árvores e postes ao longo da Avenida Redland ---
    val avenueTrees = listOf(
      Vec3(-55f, 0f, -20f), Vec3(55f, 0f, -20f),
      Vec3(-55f, 0f, 20f), Vec3(55f, 0f, 20f),
      Vec3(-20f, 0f, -55f), Vec3(20f, 0f, 55f),
    )
    treePositions += avenueTrees
    for (t in avenueTrees) {
      solidColliders.add(AABB(t.x - 0.60f, 0f, t.z - 0.60f, t.x + 0.60f, 4f, t.z + 0.60f))
    }
    lampPositions += listOf(
      Vec3(-55f, 0f, -55f), Vec3(55f, 0f, -55f),
      Vec3(-55f, 0f, 55f), Vec3(55f, 0f, 55f),
      Vec3(-48f, 0f, 48f), Vec3(48f, 0f, -48f),
    )
  }


  /**
   * Casinhas coloridas empilhadas nos terraços do Morro Redland (1.6.0),
   * criação original estilo favela carioca: faces sul e oeste (visíveis da
   * cidade) cheias, algumas a leste/norte. Só decoração, sem colisor e sem
   * bloquear a câmera, para nunca prender o jogador. Não cobre o letreiro
   * (z = -79) nem os pilares (x = 58/74, z = -79): a fileira norte fica no
   * segundo terraço (z = -75). Tamanhos determinísticos por índice.
   * Terraços: topo y=2.0 (30x30), y=3.4 (22x22) e y=4.7 (14x14), centro 66,-66.
   */
  private fun buildFavelaHouses() {
    val houseColors = listOf(
      floatArrayOf(0.96f, 0.45f, 0.68f), // rosa
      floatArrayOf(0.98f, 0.82f, 0.25f), // amarelo
      floatArrayOf(0.15f, 0.78f, 0.78f), // turquesa
      floatArrayOf(0.98f, 0.55f, 0.25f), // laranja
      floatArrayOf(0.72f, 0.55f, 0.95f), // lilas
      floatArrayOf(0.45f, 0.88f, 0.62f), // menta
      floatArrayOf(0.98f, 0.50f, 0.42f), // coral
      floatArrayOf(0.35f, 0.62f, 0.96f), // azul
    )
    val roofColors = listOf(
      floatArrayOf(0.96f, 0.93f, 0.86f),
      floatArrayOf(0.92f, 0.84f, 0.70f),
      floatArrayOf(0.88f, 0.88f, 0.90f),
    )
    val warmWindow = floatArrayOf(1.00f, 0.78f, 0.45f)
    val glassWindow = floatArrayOf(0.62f, 0.86f, 0.96f)

    // face: 0 = sul (+Z), 1 = oeste (-X), 2 = leste (+X), 3 = norte (-Z)
    fun house(cx: Float, baseY: Float, cz: Float, face: Int, seed: Int) {
      val w = 2.7f + (seed % 3) * 0.35f
      val d = 2.5f + (seed % 2) * 0.3f
      val h = 1.9f + ((seed * 7) % 4) * 0.28f
      val sx = if (face == 0 || face == 3) w else d
      val sz = if (face == 0 || face == 3) d else w
      val color = houseColors[(seed * 3 + face) % houseColors.size]
      addBox(cx, baseY + h * 0.5f, cz, sx, h, sz, color, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      // Telhado plano claro com leve beiral
      addBox(cx, baseY + h + 0.08f, cz, sx + 0.24f, 0.16f, sz + 0.24f, roofColors[seed % roofColors.size], MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      // Janelinha frontal: vidro azul de dia, algumas quentes acesas
      val warm = seed % 3 == 0
      val winColor = if (warm) warmWindow else glassWindow
      val winMaterial = if (warm) MaterialKind.EMISSIVE_NEON else MaterialKind.GLASS_STOREFRONT
      val winEmissive = if (warm) 0.5f else 0.08f
      val winY = baseY + h * 0.58f
      when (face) {
        0 -> addBox(cx, winY, cz + sz * 0.5f + 0.04f, 0.85f, 0.75f, 0.08f, winColor, winMaterial, emissive = winEmissive, hasCollider = false, blocksCamera = false)
        3 -> addBox(cx, winY, cz - sz * 0.5f - 0.04f, 0.85f, 0.75f, 0.08f, winColor, winMaterial, emissive = winEmissive, hasCollider = false, blocksCamera = false)
        1 -> addBox(cx - sx * 0.5f - 0.04f, winY, cz, 0.08f, 0.75f, 0.85f, winColor, winMaterial, emissive = winEmissive, hasCollider = false, blocksCamera = false)
        else -> addBox(cx + sx * 0.5f + 0.04f, winY, cz, 0.08f, 0.75f, 0.85f, winColor, winMaterial, emissive = winEmissive, hasCollider = false, blocksCamera = false)
      }
    }

    var seed = 0
    // Primeiro terraço (topo y=2.0): sul e oeste cheios, leste esparso
    for (x in listOf(53.5f, 57f, 60.5f, 64f, 67.5f, 71f, 74.5f, 78f)) { seed++; house(x, 2.0f, -53f, 0, seed) }
    for (z in listOf(-57.5f, -61f, -64.5f, -68f, -71.5f, -75f)) { seed++; house(53f, 2.0f, z, 1, seed) }
    for (z in listOf(-57.5f, -64.5f, -71.5f)) { seed++; house(79f, 2.0f, z, 2, seed) }
    // Segundo terraço (topo y=3.4): sul, oeste, leste e norte (longe do letreiro)
    for (x in listOf(57.5f, 61f, 64.5f, 68f, 71.5f, 75f)) { seed++; house(x, 3.4f, -57f, 0, seed) }
    for (z in listOf(-60.5f, -64f, -67.5f, -71f, -74.5f)) { seed++; house(57f, 3.4f, z, 1, seed) }
    for (z in listOf(-60.5f, -67.5f, -74.5f)) { seed++; house(75f, 3.4f, z, 2, seed) }
    for (x in listOf(61f, 66f, 71f)) { seed++; house(x, 3.4f, -75f, 3, seed) }
    // Topo do morro (y=4.7): fileira sul/oeste e duas avulsas, centro livre
    for (x in listOf(61.2f, 64.6f, 68f, 71.3f)) { seed++; house(x, 4.7f, -61.1f, 0, seed) }
    for (z in listOf(-64f, -67.5f, -71f)) { seed++; house(61.1f, 4.7f, z, 1, seed) }
    seed++; house(71.2f, 4.7f, -66f, 2, seed)
    seed++; house(66f, 4.7f, -71.2f, 3, seed)
  }

  /**
   * Visual Rio: palmeiras ao redor da praca e guarda-sois coloridos.
   * So decoracao (colisor apenas no tronco), tudo entra no mesh estatico
   * em lote, entao nao custa draw calls extras nem no perfil LEVE.
   */
  private fun buildRioPalmsAndUmbrellas() {
    val trunk = floatArrayOf(0.48f, 0.36f, 0.24f)
    val frondA = floatArrayOf(0.14f, 0.68f, 0.30f)
    val frondB = floatArrayOf(0.30f, 0.82f, 0.34f)
    val coconut = floatArrayOf(0.36f, 0.26f, 0.14f)

    val palmPositions = listOf(
      Vec3(-23f, 0f, -18f), Vec3(-23f, 0f, -6f), Vec3(-23f, 0f, 6f), Vec3(-23f, 0f, 18f),
      Vec3(23f, 0f, -18f), Vec3(23f, 0f, -6f), Vec3(23f, 0f, 6f), Vec3(23f, 0f, 18f),
      Vec3(-18f, 0f, -23f), Vec3(-6f, 0f, -23f), Vec3(6f, 0f, -23f), Vec3(18f, 0f, -23f),
      Vec3(-18f, 0f, 23f), Vec3(-6f, 0f, 23f), Vec3(6f, 0f, 23f), Vec3(18f, 0f, 23f),
      Vec3(-48f, 0f, -48f), Vec3(48f, 0f, -48f), Vec3(-48f, 0f, 62f), Vec3(62f, 0f, 48f),
      // 1.6.0: avenidas, lago, base do morro, parque e calcada sul (+13)
      Vec3(-62f, 0f, 0f), Vec3(62f, 0f, 0f), Vec3(0f, 0f, -62f), Vec3(0f, 0f, 68f),
      Vec3(120f, 0f, 18f), Vec3(136f, 0f, 34f), Vec3(120f, 0f, 50f),
      Vec3(48f, 0f, -66f), Vec3(62f, 0f, -48f),
      Vec3(48f, 0f, 40f), Vec3(48f, 0f, 56f),
      Vec3(-12f, 0f, 36f), Vec3(12f, 0f, 36f),
    )
    // Direcoes das folhas: yaw + deslocamento do centro de cada folha
    val fronds = listOf(
      Triple(0f, 1.45f, 0f), Triple(45f, 1.02f, -1.02f),
      Triple(90f, 0f, -1.45f), Triple(135f, -1.02f, -1.02f),
      Triple(180f, -1.45f, 0f), Triple(225f, -1.02f, 1.02f),
      Triple(270f, 0f, 1.45f), Triple(315f, 1.02f, 1.02f),
    )
    for ((index, pos) in palmPositions.withIndex()) {
      val lean = if (index % 2 == 0) 0.14f else -0.14f
      for (seg in 0 until 5) {
        addBox(
          pos.x + lean * seg, 0.55f + seg * 1.05f, pos.z,
          0.34f, 1.15f, 0.34f, trunk, MaterialKind.WOOD_BARK,
          hasCollider = false, blocksCamera = false,
        )
      }
      val topX = pos.x + lean * 5
      val topY = 5.85f
      for ((fi, frond) in fronds.withIndex()) {
        addBox(
          topX + frond.second, topY - (fi % 2) * 0.22f, pos.z + frond.third,
          3.1f, 0.12f, 0.58f, if (fi % 2 == 0) frondA else frondB,
          MaterialKind.GRASS_FOLIAGE, yawDeg = frond.first,
          hasCollider = false, blocksCamera = false,
        )
      }
      addBox(topX + 0.28f, topY - 0.42f, pos.z, 0.34f, 0.34f, 0.34f, coconut, MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
      addBox(topX - 0.28f, topY - 0.42f, pos.z + 0.2f, 0.34f, 0.34f, 0.34f, coconut, MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
      solidColliders.add(AABB(pos.x - 0.35f, 0f, pos.z - 0.35f, pos.x + 0.35f, 5f, pos.z + 0.35f))
    }

    // Guarda-sois coloridos estilo praia (praca sul + Parque Redland)
    val umbrellaColors = listOf(
      floatArrayOf(0.92f, 0.26f, 0.30f),
      floatArrayOf(0.16f, 0.62f, 0.78f),
      floatArrayOf(0.96f, 0.72f, 0.20f),
      floatArrayOf(0.30f, 0.74f, 0.46f),
      floatArrayOf(0.96f, 0.45f, 0.68f),
      floatArrayOf(0.10f, 0.78f, 0.80f),
    )
    val umbrellaPositions = listOf(
      Vec3(-16f, 0f, 20f), Vec3(16f, 0f, 20f),
      Vec3(44f, 0f, 44f), Vec3(52f, 0f, 50f),
      // 1.6.0: praca, parque e areia do lago (+6)
      Vec3(-10f, 0f, 20f), Vec3(10f, 0f, 20f), Vec3(-16f, 0f, -20f),
      Vec3(48f, 0f, 48f), Vec3(112f, 0f, 22.2f), Vec3(130f, 0f, 45.8f),
    )
    for ((index, pos) in umbrellaPositions.withIndex()) {
      val color = umbrellaColors[index % umbrellaColors.size]
      addBox(pos.x, 1.15f, pos.z, 0.12f, 2.3f, 0.12f, trunk, MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
      addBox(pos.x, 2.42f, pos.z, 3.2f, 0.16f, 3.2f, color, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(pos.x, 2.56f, pos.z, 2.25f, 0.16f, 2.25f, floatArrayOf(0.96f, 0.95f, 0.92f), MaterialKind.MATTE_PLASTER, yawDeg = 45f, hasCollider = false, blocksCamera = false)
      addBox(pos.x, 2.72f, pos.z, 1.15f, 0.16f, 1.15f, color, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    }
  }


  /**
   * Grande Redland (1.4.0): cidade ~3x maior. Terceiro anel (Rodovia do
   * Contorno, raio 105), avenidas cruzadas, bairros novos nos 4 cantos com
   * predios e casas detalhados (telhado, caixa d'agua, ar-condicionado),
   * lago com praia a leste e a Loja de Armas Redland no sudeste.
   */
  private fun buildGreaterRedland() {
    val asphalt = floatArrayOf(0.34f, 0.38f, 0.42f)
    val sidewalk = floatArrayOf(0.88f, 0.80f, 0.64f)
    val whiteLine = floatArrayOf(0.90f, 0.91f, 0.93f)
    val yellowLine = floatArrayOf(0.95f, 0.78f, 0.20f)
    val darkRoof = floatArrayOf(0.28f, 0.32f, 0.38f)
    val tealAwning = floatArrayOf(0.05f, 0.42f, 0.45f)
    // Paleta pastel tropical: coral, amarelo areia, azul ceu, creme, rosa, menta, lilas
    val palette = listOf(
      floatArrayOf(0.98f, 0.62f, 0.52f), floatArrayOf(0.98f, 0.85f, 0.55f),
      floatArrayOf(0.55f, 0.80f, 0.95f), floatArrayOf(0.98f, 0.94f, 0.84f),
      floatArrayOf(0.98f, 0.72f, 0.80f), floatArrayOf(0.62f, 0.90f, 0.74f),
      floatArrayOf(0.82f, 0.74f, 0.96f),
    )

    fun roadH(z: Float, width: Float = 8f) {
      addBox(0f, 0.02f, z, 296f, 0.03f, width, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
      addBox(0f, 0.045f, z - width / 2f - 1.1f, 296f, 0.06f, 2.2f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
      addBox(0f, 0.045f, z + width / 2f + 1.1f, 296f, 0.06f, 2.2f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
      var x = -140f
      while (x <= 140f) {
        addBox(x, 0.045f, z, 3.2f, 0.02f, 0.28f, yellowLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
        x += 9f
      }
    }
    fun roadV(x: Float, width: Float = 8f) {
      addBox(x, 0.02f, 0f, width, 0.03f, 296f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
      addBox(x - width / 2f - 1.1f, 0.045f, 0f, 2.2f, 0.06f, 296f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
      addBox(x + width / 2f + 1.1f, 0.045f, 0f, 2.2f, 0.06f, 296f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
      var z = -140f
      while (z <= 140f) {
        addBox(x, 0.045f, z, 0.28f, 0.02f, 3.2f, yellowLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
        z += 9f
      }
    }

    // Rodovia do Contorno (anel externo) + avenidas dos bairros novos
    roadH(-105f, 10f); roadH(105f, 10f); roadV(-105f, 10f); roadV(105f, 10f)
    roadH(-80f); roadH(80f); roadV(-80f); roadV(80f)

    fun tower(cx: Float, cz: Float, w: Float, d: Float, h: Float, color: FloatArray, seed: Int) {
      addBox(cx, h / 2f, cz, w, h, d, color, MaterialKind.BUILDING_WINDOWS)
      // Platibanda + telhado + caixa d'agua + ar-condicionado + antena
      addBox(cx, h + 0.35f, cz, w + 0.5f, 0.7f, d + 0.5f, darkRoof, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(cx - w * 0.28f, h + 1.15f, cz - d * 0.25f, 1.8f, 1.1f, 1.8f, floatArrayOf(0.25f, 0.45f, 0.70f), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(cx + w * 0.30f, h + 0.95f, cz + d * 0.22f, 1.3f, 0.55f, 0.9f, floatArrayOf(0.78f, 0.80f, 0.84f), MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
      if (seed % 3 == 0) {
        addBox(cx + w * 0.1f, h + 2.6f, cz, 0.14f, 3.6f, 0.14f, darkRoof, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
        addBox(cx + w * 0.1f, h + 4.5f, cz, 0.32f, 0.32f, 0.32f, floatArrayOf(1f, 0.2f, 0.25f), MaterialKind.EMISSIVE_NEON, emissive = 0.9f, hasCollider = false, blocksCamera = false)
      }
      // Marquee / toldo comercial no terreo
      addBox(cx, 3.1f, cz + d / 2f + 0.8f, w * 0.8f, 0.28f, 1.7f, tealAwning, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      addBox(cx, 3.35f, cz + d / 2f + 1.62f, w * 0.55f, 0.18f, 0.08f, palette[(seed + 2) % palette.size], MaterialKind.EMISSIVE_NEON, emissive = 0.75f, hasCollider = false, blocksCamera = false)
    }

    fun house(cx: Float, cz: Float, color: FloatArray, seed: Int) {
      addBox(cx, 1.9f, cz, 8f, 3.8f, 7f, color, MaterialKind.MATTE_PLASTER)
      // Telhado em duas aguas (caixas inclinadas via yaw nao; usa degraus)
      addBox(cx, 4.15f, cz, 8.8f, 0.5f, 7.8f, floatArrayOf(0.62f, 0.28f, 0.20f), MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
      addBox(cx, 4.65f, cz, 7.2f, 0.5f, 6.2f, floatArrayOf(0.68f, 0.32f, 0.23f), MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
      addBox(cx, 5.1f, cz, 5.2f, 0.45f, 4.2f, floatArrayOf(0.62f, 0.28f, 0.20f), MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
      // Porta e janelas acesas
      addBox(cx - 1.8f, 1.1f, cz + 3.55f, 1.1f, 2.2f, 0.14f, floatArrayOf(0.30f, 0.18f, 0.12f), MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
      addBox(cx + 1.7f, 1.9f, cz + 3.55f, 1.6f, 1.2f, 0.14f, floatArrayOf(1.0f, 0.78f, 0.45f), MaterialKind.EMISSIVE_NEON, emissive = 0.55f, hasCollider = false, blocksCamera = false)
      addBox(cx + 0.2f, 1.9f, cz + 3.55f, 1.1f, 1.2f, 0.14f, floatArrayOf(0.55f, 0.75f, 0.90f), MaterialKind.GLASS_STOREFRONT, hasCollider = false, blocksCamera = false)
      if (seed % 2 == 0) {
        addBox(cx + 4.6f, 0.5f, cz + 2f, 0.9f, 1.0f, 3.6f, floatArrayOf(0.72f, 0.70f, 0.68f), MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
      }
    }

    // Bairros novos: grade de quarteiroes fora das avenidas (80/105) e do centro
    var seed = 0
    val blockCenters = listOf(-128f, -92f, 92f, 128f)
    for (bx in blockCenters) {
      for (bz in blockCenters) {
        seed++
        if (seed % 3 == 0) {
          house(bx - 5f, bz - 4f, palette[seed % palette.size], seed)
          house(bx + 6f, bz + 5f, palette[(seed + 3) % palette.size], seed + 1)
        } else {
          tower(bx, bz, 15f + (seed % 3) * 2f, 14f, 18f + (seed * 7 % 22), palette[seed % palette.size], seed)
        }
      }
    }
    // Fileiras ao longo das avenidas de 80 (norte/sul/leste/oeste)
    for (p in listOf(-64f, -40f, 40f, 64f)) {
      seed++; tower(p, -92f, 14f, 13f, 16f + (seed * 5 % 18), palette[seed % palette.size], seed)
      if (p != 64f) { // sul: espaco da Loja de Armas
        seed++; tower(p, 92f, 14f, 13f, 16f + (seed * 5 % 18), palette[seed % palette.size], seed)
      }
      seed++; tower(-92f, p, 13f, 14f, 16f + (seed * 5 % 18), palette[seed % palette.size], seed)
      if (p != 40f) { // leste: espaco do lago
        seed++; tower(92f, p, 13f, 14f, 16f + (seed * 5 % 18), palette[seed % palette.size], seed)
      }
    }
    for (p in listOf(-52f, 52f)) {
      seed++; house(p, -128f, palette[seed % palette.size], seed)
      seed++; house(-128f, p, palette[seed % palette.size], seed)
      seed++; house(p, 128f, palette[seed % palette.size], seed)
    }

    // --- LAGO REDLAND (leste): agua, areia e deck ---
    addBox(122f, 0.06f, 34f, 34f, 0.10f, 26f, floatArrayOf(0.97f, 0.89f, 0.70f), MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(122f, 0.12f, 34f, 29f, 0.10f, 21f, floatArrayOf(0.10f, 0.75f, 0.82f), MaterialKind.GLASS_STOREFRONT, emissive = 0.32f, hasCollider = false, blocksCamera = false)
    // Faixa de espuma branca nas bordas da agua
    val foam = floatArrayOf(0.98f, 0.99f, 1.00f)
    addBox(122f, 0.185f, 24.0f, 29f, 0.03f, 0.7f, foam, MaterialKind.MATTE_PLASTER, emissive = 0.15f, hasCollider = false, blocksCamera = false)
    addBox(122f, 0.185f, 44.0f, 29f, 0.03f, 0.7f, foam, MaterialKind.MATTE_PLASTER, emissive = 0.15f, hasCollider = false, blocksCamera = false)
    addBox(108.0f, 0.185f, 34f, 0.7f, 0.03f, 21f, foam, MaterialKind.MATTE_PLASTER, emissive = 0.15f, hasCollider = false, blocksCamera = false)
    addBox(136.0f, 0.185f, 34f, 0.7f, 0.03f, 21f, foam, MaterialKind.MATTE_PLASTER, emissive = 0.15f, hasCollider = false, blocksCamera = false)
    addBox(108f, 0.35f, 34f, 7f, 0.25f, 2.2f, floatArrayOf(0.48f, 0.32f, 0.20f), MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)

    // Arvores e postes dos bairros novos
    val newTrees = ArrayList<Vec3>()
    for (p in listOf(-92f, -64f, 64f, 92f)) {
      newTrees += Vec3(p, 0f, -74f); newTrees += Vec3(p, 0f, 74f)
      newTrees += Vec3(-74f, 0f, p); newTrees += Vec3(74f, 0f, p)
    }
    newTrees += listOf(Vec3(112f, 0f, 18f), Vec3(132f, 0f, 50f), Vec3(-122f, 0f, -122f), Vec3(122f, 0f, -122f))
    treePositions += newTrees
    for (t in newTrees) {
      solidColliders.add(AABB(t.x - 0.60f, 0f, t.z - 0.60f, t.x + 0.60f, 4f, t.z + 0.60f))
    }
    lampPositions += listOf(
      Vec3(-80f, 0f, -80f), Vec3(80f, 0f, -80f), Vec3(-80f, 0f, 80f), Vec3(80f, 0f, 80f),
      Vec3(-105f, 0f, 0f), Vec3(105f, 0f, 0f), Vec3(0f, 0f, -105f), Vec3(0f, 0f, 105f),
      Vec3(-92f, 0f, -92f), Vec3(92f, 0f, 92f),
    )

    // --- LOJA DE ARMAS REDLAND (sudeste, porta para o sul em z=98) ---
    buildAccessibleShopNorthFacing(
      centerX = 64f,
      frontZ = 98f,
      towerColor = floatArrayOf(0.72f, 0.66f, 0.84f),
      towerHeight = 12f,
      accentColor = floatArrayOf(1.0f, 0.25f, 0.30f),
      floorColor = floatArrayOf(0.42f, 0.42f, 0.46f),
      wallColor = floatArrayOf(0.62f, 0.60f, 0.58f),
      counterColor = floatArrayOf(0.20f, 0.20f, 0.24f),
      glassColor = floatArrayOf(0.45f, 0.62f, 0.78f),
      awningColor = floatArrayOf(0.05f, 0.42f, 0.45f),
    )
    shops += ShopDefinition(
      id = "shop_armas",
      name = "Loja de Armas Redland",
      subtitle = "Armas & Munição • Zona Sul",
      category = ShopCategory.WEAPONS,
      clerkName = "Sargento Braga (Vendedor)",
      clerkGreeting = "Fala, parceiro. Pistola, submetralhadora, escopeta ou fuzil? Munição também tem.",
      doorPosition = Vec3(64f, 0f, 98f),
      clerkPosition = Vec3(64f, 0f, 90.5f),
      interiorBounds = AABB(58.8f, 0f, 89f, 69.2f, 4f, 97.8f),
      items = listOf(
        ShopItem("arma_pistola", "Pistola Red9", "Pistola 9mm confiável. Vem com 60 balas.", 250, 0f, weapon = WeaponKind.PISTOL, ammoPack = 60),
        ShopItem("arma_smg", "Submetralhadora Raptor", "Rajada rápida, perfeita de perto. Vem com 120 balas.", 600, 0f, weapon = WeaponKind.SMG, ammoPack = 120),
        ShopItem("arma_escopeta", "Escopeta Brejo-12", "6 projéteis por tiro, dano brutal de perto. Vem com 36 cartuchos.", 750, 0f, weapon = WeaponKind.SHOTGUN, ammoPack = 36),
        ShopItem("arma_fuzil", "Fuzil Redland AR", "Alcance e dano altos. Vem com 90 balas.", 950, 0f, weapon = WeaponKind.RIFLE, ammoPack = 90),
        ShopItem("municao_caixa", "Caixa de Munição", "+60 balas para a arma equipada.", 60, 0f, ammoPack = 60),
      ),
    )
  }

  fun createInitialVehicles(): List<VehicleState> {
    val ringWaypointsCW = listOf(
      Vec3(-27.5f, 0f, -27.5f),
      Vec3(27.5f, 0f, -27.5f),
      Vec3(27.5f, 0f, 27.5f),
      Vec3(-27.5f, 0f, 27.5f),
    )
    val ringWaypointsCCW = listOf(
      Vec3(31.5f, 0f, 31.5f),
      Vec3(31.5f, 0f, -31.5f),
      Vec3(-31.5f, 0f, -31.5f),
      Vec3(-31.5f, 0f, 31.5f),
    )

    return listOf(
      // Parked Player-ready Yellow Sedan on the South plaza curb (just like screenshot!)
      VehicleState(
        id = "car_taxi",
        displayName = "Red Taxi Sedan",
        kind = VehicleKind.TAXI_SEDAN,
        colorRgb = floatArrayOf(0.95f, 0.78f, 0.18f),
        position = Vec3(-9.5f, 0f, 26.8f),
        yawDeg = 90f,
      ),
      // Parked Mint/Cyan Sedan on the North-East plaza curb (just like screenshot!)
      VehicleState(
        id = "car_mint",
        displayName = "Redland Compact",
        kind = VehicleKind.CITY_SEDAN,
        colorRgb = floatArrayOf(0.32f, 0.80f, 0.74f),
        position = Vec3(10.5f, 0f, 26.8f),
        yawDeg = -90f,
      ),
      // Parked Crimson Sport Coupe near West Açaí shop
      VehicleState(
        id = "car_crimson",
        displayName = "REDGOV Sport GT",
        kind = VehicleKind.SPORT_COUPE,
        colorRgb = floatArrayOf(0.86f, 0.18f, 0.28f),
        position = Vec3(-26.8f, 0f, 8.5f),
        yawDeg = 0f,
      ),
      // Autonomous Traffic Cars cruising the Redland ring avenue
      VehicleState(
        id = "traffic_1",
        displayName = "Sedan Urbano",
        kind = VehicleKind.CITY_SEDAN,
        colorRgb = floatArrayOf(0.24f, 0.48f, 0.88f),
        position = Vec3(-12f, 0f, -27.5f),
        yawDeg = 90f,
        isTraffic = true,
        routeWaypoints = ringWaypointsCW,
        currentWaypointIdx = 1,
      ),
      VehicleState(
        id = "traffic_2",
        displayName = "Taxi Redland",
        kind = VehicleKind.TAXI_SEDAN,
        colorRgb = floatArrayOf(0.94f, 0.76f, 0.20f),
        position = Vec3(31.5f, 0f, 10f),
        yawDeg = 180f,
        isTraffic = true,
        routeWaypoints = ringWaypointsCCW,
        currentWaypointIdx = 1,
      ),
      // Parked pickup no Posto Redland (sudoeste)
      VehicleState(
        id = "car_posto",
        displayName = "Redland Pickup",
        kind = VehicleKind.CITY_SEDAN,
        colorRgb = floatArrayOf(0.86f, 0.18f, 0.28f),
        position = Vec3(-52f, 0f, 36f),
        yawDeg = 180f,
      ),
      // Trânsito na Avenida Redland (anel externo, raio ~55)
      VehicleState(
        id = "traffic_3",
        displayName = "Sedan Avenida Redland",
        kind = VehicleKind.CITY_SEDAN,
        colorRgb = floatArrayOf(0.32f, 0.80f, 0.74f),
        position = Vec3(55f, 0f, 0f),
        yawDeg = 0f,
        isTraffic = true,
        routeWaypoints = listOf(
          Vec3(55f, 0f, 55f),
          Vec3(-55f, 0f, 55f),
          Vec3(-55f, 0f, -55f),
          Vec3(55f, 0f, -55f),
        ),
        currentWaypointIdx = 1,
      ),
      // Trafego na Rodovia do Contorno (anel externo, raio 105)
      VehicleState(
        id = "traffic_4",
        displayName = "Sedan do Contorno",
        kind = VehicleKind.CITY_SEDAN,
        colorRgb = floatArrayOf(0.86f, 0.55f, 0.42f),
        position = Vec3(-105f, 0f, -40f),
        yawDeg = 0f,
        isTraffic = true,
        routeWaypoints = listOf(
          Vec3(-105f, 0f, -105f), Vec3(105f, 0f, -105f),
          Vec3(105f, 0f, 105f), Vec3(-105f, 0f, 105f),
        ),
        currentWaypointIdx = 1,
      ),
      VehicleState(
        id = "traffic_5",
        displayName = "Taxi do Contorno",
        kind = VehicleKind.TAXI_SEDAN,
        colorRgb = floatArrayOf(0.94f, 0.76f, 0.20f),
        position = Vec3(80f, 0f, 40f),
        yawDeg = 180f,
        isTraffic = true,
        routeWaypoints = listOf(
          Vec3(80f, 0f, -80f), Vec3(-80f, 0f, -80f),
          Vec3(-80f, 0f, 80f), Vec3(80f, 0f, 80f),
        ),
        currentWaypointIdx = 1,
      ),
      // Estacionados nos bairros novos
      VehicleState(
        id = "car_lago",
        displayName = "Redland Sport Lago",
        kind = VehicleKind.SPORT_COUPE,
        colorRgb = floatArrayOf(0.16f, 0.38f, 0.86f),
        position = Vec3(104f, 0f, 24f),
        yawDeg = 90f,
      ),
      VehicleState(
        id = "car_norte",
        displayName = "Sedan Zona Norte",
        kind = VehicleKind.CITY_SEDAN,
        colorRgb = floatArrayOf(0.55f, 0.72f, 0.62f),
        position = Vec3(-40f, 0f, -76f),
        yawDeg = 90f,
      ),
    )
  }

  fun createInitialNpcs(): List<NpcState> {
    val list = ArrayList<NpcState>()

    // 3 Shop Attendant NPCs behind their counters
    for (shop in shops) {
      val faceYaw = when (shop.id) {
        "shop_acai" -> 90f
        else -> 0f
      }
      val shirt = when (shop.category) {
        ShopCategory.RESTAURANT -> floatArrayOf(0.88f, 0.42f, 0.22f)
        ShopCategory.MARKET -> floatArrayOf(0.18f, 0.62f, 0.46f)
        ShopCategory.DRINKS -> floatArrayOf(0.68f, 0.24f, 0.72f)
        ShopCategory.WEAPONS -> floatArrayOf(0.16f, 0.20f, 0.16f)
      }
      list += NpcState(
        id = "clerk_${shop.id}",
        name = shop.clerkName,
        role = NpcRole.CLERK,
        shopId = shop.id,
        position = shop.clerkPosition,
        yawDeg = faceYaw,
        shirtColor = shirt,
        pantsColor = floatArrayOf(0.15f, 0.16f, 0.20f),
        hairColor = floatArrayOf(0.16f, 0.11f, 0.08f),
      )
    }

    // Apenas 6 NPCs nomeados passeando por Redland (pedidos pelo Redzin).
    // A Sexta Feira e HOSTILE: revoltada, armada, ataca todos menos o Redzin.
    data class NamedNpc(
      val id: String,
      val name: String,
      val role: NpcRole,
      val shirt: FloatArray,
      val pants: FloatArray,
      val hair: FloatArray,
      val route: List<Vec3>,
    )
    val namedNpcs = listOf(
      NamedNpc(
        "npc_crisalida_max", "Crisálida Max", NpcRole.PEDESTRIAN,
        floatArrayOf(0.92f, 0.72f, 0.20f), floatArrayOf(0.16f, 0.16f, 0.22f), floatArrayOf(0.18f, 0.12f, 0.09f),
        listOf(Vec3(-10f, 0f, 18f), Vec3(10f, 0f, 18f), Vec3(10f, 0f, -15f), Vec3(-10f, 0f, -15f)),
      ),
      NamedNpc(
        "npc_crisalida_onix", "Crisálida Ônix", NpcRole.PEDESTRIAN,
        floatArrayOf(0.14f, 0.12f, 0.20f), floatArrayOf(0.10f, 0.10f, 0.14f), floatArrayOf(0.08f, 0.07f, 0.10f),
        listOf(Vec3(12f, 0f, -16f), Vec3(-12f, 0f, -16f), Vec3(-12f, 0f, 16f), Vec3(12f, 0f, 16f)),
      ),
      NamedNpc(
        "npc_crisalida_safira", "Crisálida Safira", NpcRole.PEDESTRIAN,
        floatArrayOf(0.16f, 0.38f, 0.86f), floatArrayOf(0.14f, 0.20f, 0.34f), floatArrayOf(0.10f, 0.10f, 0.16f),
        listOf(Vec3(-21f, 0f, -21f), Vec3(21f, 0f, -21f), Vec3(21f, 0f, 21f), Vec3(-21f, 0f, 21f)),
      ),
      NamedNpc(
        "npc_crisalida_rubi", "Crisálida Rubi", NpcRole.PEDESTRIAN,
        floatArrayOf(0.82f, 0.14f, 0.26f), floatArrayOf(0.22f, 0.10f, 0.16f), floatArrayOf(0.30f, 0.10f, 0.12f),
        listOf(Vec3(21f, 0f, 21f), Vec3(-21f, 0f, 21f), Vec3(-21f, 0f, -21f), Vec3(21f, 0f, -21f)),
      ),
      NamedNpc(
        "npc_sexta_feira", "Sexta Feira", NpcRole.HOSTILE,
        floatArrayOf(0.10f, 0.10f, 0.12f), floatArrayOf(0.12f, 0.10f, 0.14f), floatArrayOf(0.55f, 0.10f, 0.16f),
        listOf(Vec3(0f, 0f, 12f), Vec3(8f, 0f, 0f), Vec3(0f, 0f, -12f), Vec3(-8f, 0f, 0f)),
      ),
      NamedNpc(
        "npc_crisalida_coral", "Crisálida Coral", NpcRole.PEDESTRIAN,
        floatArrayOf(0.98f, 0.48f, 0.38f), floatArrayOf(0.92f, 0.88f, 0.84f), floatArrayOf(0.42f, 0.26f, 0.16f),
        listOf(Vec3(-36f, 0f, -24f), Vec3(-36f, 0f, 24f), Vec3(36f, 0f, 24f), Vec3(36f, 0f, -24f)),
      ),
    )
    for (named in namedNpcs) {
      list += NpcState(
        id = named.id,
        name = named.name,
        role = named.role,
        position = named.route[0],
        yawDeg = 0f,
        shirtColor = named.shirt,
        pantsColor = named.pants,
        hairColor = named.hair,
        patrolWaypoints = named.route,
        waypointIdx = 1 % named.route.size,
      )
    }

    return list
  }
}
