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
    val asphalt = floatArrayOf(0.18f, 0.20f, 0.23f)
    val sidewalk = floatArrayOf(0.56f, 0.58f, 0.62f)
    val whiteLine = floatArrayOf(0.90f, 0.91f, 0.93f)

    // Base city ground asphalt slab (-95..95)
    addBox(0f, -0.25f, 0f, 190f, 0.5f, 190f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)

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
    val grass = floatArrayOf(0.32f, 0.56f, 0.31f)
    val grassBorder = floatArrayOf(0.74f, 0.76f, 0.79f)
    val plazaCurb = floatArrayOf(0.68f, 0.70f, 0.73f)
    val walkwayTile = floatArrayOf(0.87f, 0.88f, 0.90f)
    val patioInlay = floatArrayOf(0.76f, 0.78f, 0.82f)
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
    // Soft glowing underwater rim accent
    addBox(0f, 0.32f, fz, 1.4f, 0.08f, 1.4f, floatArrayOf(0.32f, 0.86f, 1.0f), MaterialKind.EMISSIVE_NEON, emissive = 0.65f, hasCollider = false, blocksCamera = false)
    solidColliders.add(AABB(-2.95f, 0f, fz - 2.95f, 2.95f, 1.5f, fz + 2.95f))

    // --- HERO MONUMENT PEDESTAL & GIANT ILLUMINATED "GHOSTCITY" SIGN at (0, 0, -8.5) ---
    val mz = monumentCenter.z
    addBox(0f, 0.22f, mz, 10.2f, 0.28f, 6.0f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = true, blocksCamera = false)
    addBox(0f, 0.95f, mz, 8.2f, 1.24f, 3.8f, burgundy, MaterialKind.MATTE_PLASTER, hasCollider = true, blocksCamera = false)
    addBox(0f, 1.62f, mz, 8.5f, 0.12f, 4.1f, marbleTop, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)

    // Large Front Sign Board ("GHOSTCITY - A CIDADE DO AMOR - REDRP") facing South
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
    val terracotta = floatArrayOf(0.84f, 0.55f, 0.42f)
    val sandyYellow = floatArrayOf(0.86f, 0.75f, 0.52f)
    val skyBlueTower = floatArrayOf(0.56f, 0.68f, 0.79f)
    val warmCream = floatArrayOf(0.88f, 0.84f, 0.76f)
    val darkAwning = floatArrayOf(0.13f, 0.15f, 0.19f)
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
      name = "Café & Burger Ghost",
      subtitle = "Lanchonete 24h • Praça Norte",
      category = ShopCategory.RESTAURANT,
      clerkName = "Lucas (Atendente)",
      clerkGreeting = "Bem-vindo ao Café & Burger Ghost! Quer um lanche quentinho?",
      doorPosition = Vec3(-14f, 0f, -35f),
      clerkPosition = Vec3(-14f, 0f, -42.5f),
      interiorBounds = AABB(-19.2f, 0f, -44f, -8.8f, 4f, -35.2f),
      items = listOf(
        ShopItem("burger_ghost", "X-Ghost Burger", "Hambúrguer artesanal duplo com queijo cheddar.", 22, 42f, 10f),
        ShopItem("salgado_coxinha", "Coxinha Dourada", "Salgado crocante recheado com frango temperado.", 9, 20f, 3f),
        ShopItem("combo_cafe", "Café Expresso + Pão", "Energia rápida para explorar GhostCity.", 14, 26f, 5f),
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
        ShopItem("marmita_exec", "Marmita GhostCity", "Prato completo com arroz, feijão e bife acebolado.", 28, 58f, 14f),
        ShopItem("barra_cereal", "Barra Energética", "Lanche leve para guardar na mochila.", 7, 15f, 2f),
        ShopItem("refri_lata", "Refrigerante Cola", "Lata bem gelada 350ml.", 8, 18f, 0f, isDrink = true),
      ),
    )

    // --- FUNCTIONAL SHOP 3: AÇAÍ & DRINKS (West side at x = -40, z = 0, doorway at x = -35 facing East +X) ---
    buildAccessibleShopWestFacing(
      frontX = -35f,
      centerZ = 0f,
      towerColor = warmCream,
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
        ShopItem("energetico", "Ghost Energy 473ml", "Recarrega a energia para correr pela cidade.", 12, 24f, 2f, isDrink = true),
        ShopItem("agua_coco", "Água de Coco Gelada", "Refresco tropical natural.", 8, 18f, 4f, isDrink = true),
      ),
    )

    // --- ADDITIONAL SKYLINE BLOCKS AROUND THE PLAZA (East, South, Corners) ---
    // North-West & North-East corner towers
    addBox(-34f, 11f, -43f, 14f, 22f, 12f, skyBlueTower, MaterialKind.BUILDING_WINDOWS)
    addBox(34f, 12.5f, -43f, 14f, 25f, 12f, terracotta, MaterialKind.BUILDING_WINDOWS)

    // West side flanking buildings (around Açaí shop)
    addBox(-42f, 9f, -18f, 12f, 18f, 16f, terracotta, MaterialKind.BUILDING_WINDOWS)
    addBox(-42f, 10.5f, 18f, 12f, 21f, 16f, sandyYellow, MaterialKind.BUILDING_WINDOWS)
    addBox(-36f, 2.0f, 18f, 0.3f, 0.7f, 8f, darkAwning, MaterialKind.MATTE_PLASTER, hasCollider = false) // "GARAGEM" awning

    // East side skyline ("FARMÁCIA" & "CAFÉ" facades like in screenshot)
    addBox(42f, 9.5f, -15f, 12f, 19f, 18f, warmCream, MaterialKind.BUILDING_WINDOWS)
    addBox(42f, 11f, 12f, 12f, 22f, 20f, skyBlueTower, MaterialKind.BUILDING_WINDOWS)
    addBox(36f, 3.6f, -15f, 1.2f, 0.5f, 14f, darkAwning, MaterialKind.MATTE_PLASTER, hasCollider = false)
    addBox(36f, 3.6f, 12f, 1.2f, 0.5f, 16f, darkAwning, MaterialKind.MATTE_PLASTER, hasCollider = false)

    // South side skyline (behind player spawn)
    addBox(-22f, 10f, 44f, 18f, 20f, 12f, sandyYellow, MaterialKind.BUILDING_WINDOWS)
    addBox(0f, 12f, 46f, 16f, 24f, 12f, terracotta, MaterialKind.BUILDING_WINDOWS)
    addBox(22f, 9.5f, 44f, 18f, 19f, 12f, skyBlueTower, MaterialKind.BUILDING_WINDOWS)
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
        displayName = "Ghost Taxi Sedan",
        kind = VehicleKind.TAXI_SEDAN,
        colorRgb = floatArrayOf(0.95f, 0.78f, 0.18f),
        position = Vec3(-9.5f, 0f, 26.8f),
        yawDeg = 90f,
      ),
      // Parked Mint/Cyan Sedan on the North-East plaza curb (just like screenshot!)
      VehicleState(
        id = "car_mint",
        displayName = "GhostCity Compact",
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
      // Autonomous Traffic Cars cruising the GhostCity ring avenue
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
        displayName = "Taxi GhostCity",
        kind = VehicleKind.TAXI_SEDAN,
        colorRgb = floatArrayOf(0.94f, 0.76f, 0.20f),
        position = Vec3(31.5f, 0f, 10f),
        yawDeg = 180f,
        isTraffic = true,
        routeWaypoints = ringWaypointsCCW,
        currentWaypointIdx = 1,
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

    // 8 Walking Citizens strolling through GhostCity Plaza and sidewalks
    val walkRoutes = listOf(
      listOf(Vec3(-10f, 0f, 18f), Vec3(10f, 0f, 18f), Vec3(10f, 0f, -15f), Vec3(-10f, 0f, -15f)),
      listOf(Vec3(12f, 0f, -16f), Vec3(-12f, 0f, -16f), Vec3(-12f, 0f, 16f), Vec3(12f, 0f, 16f)),
      listOf(Vec3(-21f, 0f, -21f), Vec3(21f, 0f, -21f), Vec3(21f, 0f, 21f), Vec3(-21f, 0f, 21f)),
      listOf(Vec3(21f, 0f, 21f), Vec3(-21f, 0f, 21f), Vec3(-21f, 0f, -21f), Vec3(21f, 0f, -21f)),
      listOf(Vec3(-36f, 0f, -24f), Vec3(-36f, 0f, 24f)),
      listOf(Vec3(36f, 0f, 24f), Vec3(36f, 0f, -24f)),
      listOf(Vec3(-24f, 0f, -36f), Vec3(24f, 0f, -36f)),
      listOf(Vec3(24f, 0f, 36f), Vec3(-24f, 0f, 36f)),
    )
    val shirts = listOf(
      floatArrayOf(0.85f, 0.28f, 0.34f),
      floatArrayOf(0.24f, 0.56f, 0.86f),
      floatArrayOf(0.92f, 0.72f, 0.24f),
      floatArrayOf(0.32f, 0.74f, 0.52f),
      floatArrayOf(0.76f, 0.44f, 0.84f),
      floatArrayOf(0.92f, 0.92f, 0.94f),
      floatArrayOf(0.22f, 0.72f, 0.78f),
      floatArrayOf(0.90f, 0.48f, 0.26f),
    )

    for (i in walkRoutes.indices) {
      val route = walkRoutes[i]
      list += NpcState(
        id = "npc_ped_$i",
        name = "Cidadão ${i + 1}",
        role = NpcRole.PEDESTRIAN,
        position = route[0],
        yawDeg = 0f,
        shirtColor = shirts[i % shirts.size],
        pantsColor = floatArrayOf(0.18f, 0.22f, 0.30f),
        hairColor = if (i % 2 == 0) floatArrayOf(0.18f, 0.12f, 0.09f) else floatArrayOf(0.45f, 0.32f, 0.18f),
        patrolWaypoints = route,
        waypointIdx = 1 % route.size,
      )
    }

    return list
  }
}
