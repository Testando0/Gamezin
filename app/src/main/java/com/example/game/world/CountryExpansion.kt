package com.example.game.world

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.game.model.MaterialKind
import com.example.game.model.ShopCategory
import com.example.game.model.ShopDefinition
import com.example.game.model.ShopItem

/** Declarative placement of a converted .rgm model. Yaw is a multiple of 90. */
data class ModelPlacement(
  val model: String,
  val x: Float,
  val z: Float,
  val yawDeg: Float = 0f,
  val scale: Float = 1f,
  val chunk: String,
  val collide: Boolean = true,
  val y: Float = 0f,
)

/** Zona nadavel retangular (lago/rio): superficie em surfaceY. */
data class WaterZone(
  val name: String,
  val minX: Float,
  val maxX: Float,
  val minZ: Float,
  val maxZ: Float,
  val surfaceY: Float,
) {
  fun contains(x: Float, z: Float): Boolean = x in minX..maxX && z in minZ..maxZ
}

data class CityArea(
  val name: String,
  val minX: Float,
  val maxX: Float,
  val minZ: Float,
  val maxZ: Float,
)

/**
 * REDGOV 2.0 fase 1: pais expandido. Redland fica intacta na origem;
 * Vila Aurora (leste, modelos brasileiros) e Porto Alto (norte, torres
 * comerciais) ligadas por rodovias retas. Modelos CC0 convertidos offline
 * para .rgm (ver tools/convert_models.py e CREDITS.md).
 */
fun GhostCityWorld.buildCountryExpansion() {
  val asphalt = floatArrayOf(0.18f, 0.20f, 0.23f)
  val sidewalk = floatArrayOf(0.56f, 0.58f, 0.62f)
  val grass = floatArrayOf(0.30f, 0.50f, 0.30f)
  val whiteLine = floatArrayOf(0.90f, 0.91f, 0.93f)
  val yellowLine = floatArrayOf(0.95f, 0.78f, 0.20f)
  val signGreen = floatArrayOf(0.08f, 0.42f, 0.28f)
  val signPost = floatArrayOf(0.35f, 0.37f, 0.40f)
  fun darkSign() = floatArrayOf(0.13f, 0.15f, 0.19f)

  // Chao do pais inteiro (abaixo do slab de Redland para nao brigar no z)
  addBox(0f, -0.38f, 0f, 1400f, 0.5f, 1400f, grass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)

  fun place(
    model: String, x: Float, z: Float, chunk: String,
    yawDeg: Float = 0f, scale: Float = 1f, collide: Boolean = true,
  ) {
    addPlacement(ModelPlacement(model, x, z, yawDeg, scale, chunk, collide))
  }

  fun roadH(cx: Float, cz: Float, length: Float, width: Float = 9f) {
    addBox(cx, 0.02f, cz, length, 0.04f, width, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
    addBox(cx, 0.035f, cz - width / 2f - 1.2f, length, 0.07f, 2.4f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(cx, 0.035f, cz + width / 2f + 1.2f, length, 0.07f, 2.4f, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    var x = cx - length / 2f + 4f
    while (x < cx + length / 2f - 2f) {
      addBox(x, 0.05f, cz, 3.2f, 0.02f, 0.28f, yellowLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      x += 9f
    }
  }

  fun roadV(cx: Float, cz: Float, length: Float, width: Float = 9f) {
    addBox(cx, 0.02f, cz, width, 0.04f, length, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
    addBox(cx - width / 2f - 1.2f, 0.035f, cz, 2.4f, 0.07f, length, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(cx + width / 2f + 1.2f, 0.035f, cz, 2.4f, 0.07f, length, sidewalk, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    var z = cz - length / 2f + 4f
    while (z < cz + length / 2f - 2f) {
      addBox(cx, 0.05f, z, 0.28f, 0.02f, 3.2f, yellowLine, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
      z += 9f
    }
  }

  fun highwaySign(x: Float, z: Float, yawDeg: Float) {
    addBox(x, 1.6f, z, 0.22f, 3.2f, 0.22f, signPost, MaterialKind.CAR_METALLIC, yawDeg = yawDeg, hasCollider = false, blocksCamera = false)
    addBox(x, 3.6f, z, 4.6f, 1.5f, 0.18f, signGreen, MaterialKind.MATTE_PLASTER, yawDeg = yawDeg, hasCollider = false, blocksCamera = false)
    addBox(x, 3.6f, z, 4.2f, 0.32f, 0.22f, whiteLine, MaterialKind.EMISSIVE_NEON, yawDeg = yawDeg, emissive = 0.35f, hasCollider = false, blocksCamera = false)
  }

  // ---------- RODOVIAS ----------
  // Leste: Redland (x=105) -> Vila Aurora (x=430), pelo eixo z=0
  roadH(267f, 0f, 330f, 12f)
  // Norte: Redland (z=-105) -> Porto Alto (z=-430), pelo eixo x=0
  roadV(0f, -267f, 330f, 12f)
  // Guard-rails esparsos + placas de distancia
  var gx = 130f
  while (gx <= 400f) {
    addBox(gx, 0.55f, -7.6f, 14f, 0.5f, 0.25f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
    addBox(gx, 0.55f, 7.6f, 14f, 0.5f, 0.25f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
    gx += 44f
  }
  var gz = -130f
  while (gz >= -400f) {
    addBox(-7.6f, 0.55f, gz, 0.25f, 0.5f, 14f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
    addBox(7.6f, 0.55f, gz, 0.25f, 0.5f, 14f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
    gz -= 44f
  }
  highwaySign(150f, -9.5f, 0f)
  highwaySign(300f, -9.5f, 0f)
  highwaySign(9.5f, -150f, 90f)
  highwaySign(9.5f, -300f, 90f)
  // Postes e cones ao longo das rodovias (Kenney Roads)
  var lx = 140f
  var side = 1f
  while (lx <= 360f) {
    place("road-light-curved.rgm", lx, side * 8.6f, "rodovia-leste", yawDeg = if (side > 0) 180f else 0f, collide = false)
    side = -side
    lx += 52f
  }
  var lz = -140f
  side = 1f
  while (lz >= -360f) {
    place("road-light-curved.rgm", side * 8.6f, lz, "rodovia-norte", yawDeg = if (side > 0) 270f else 90f, collide = false)
    side = -side
    lz -= 52f
  }
  place("road-construction-cone.rgm", 210f, 6.8f, "rodovia-leste", collide = false)
  place("road-construction-cone.rgm", 214f, 6.8f, "rodovia-leste", collide = false)
  place("road-construction-cone.rgm", -6.8f, -230f, "rodovia-norte", collide = false)
  place("road-electricity-pole.rgm", 240f, -14f, "rodovia-leste", collide = false)
  place("road-electricity-pole.rgm", 330f, -14f, "rodovia-leste", collide = false)
  place("road-electricity-pole.rgm", -14f, -260f, "rodovia-norte", collide = false)
  place("road-electricity-pole.rgm", -14f, -350f, "rodovia-norte", collide = false)


  // ---------- RIOS NADAVEIS (2.2) ----------
  // Rio Aurora cruza a BR-430 leste em x=255; Rio Porto Alto cruza a
  // BR-430 norte em z=-255. Ponte plana sobre a pista; a zona nadavel e
  // dividida em dois trechos para ninguem nadar embaixo da ponte.
  val waterColor = floatArrayOf(0.14f, 0.50f, 0.80f)
  val deepColor = floatArrayOf(0.08f, 0.32f, 0.58f)
  val sandColor = floatArrayOf(0.90f, 0.80f, 0.58f)
  val bankGrass = floatArrayOf(0.24f, 0.46f, 0.26f)
  val rockColor = floatArrayOf(0.48f, 0.50f, 0.54f)
  val reedColor = floatArrayOf(0.30f, 0.62f, 0.34f)
  val bridgeDeck = floatArrayOf(0.40f, 0.42f, 0.46f)

  fun riverEast(cx: Float) {
    // Leito, agua e margens (norte-sul)
    addBox(cx, -0.22f, 0f, 17f, 0.3f, 392f, deepColor, MaterialKind.GLASS_STOREFRONT, hasCollider = false, blocksCamera = false)
    addBox(cx, 0.05f, -99f, 15f, 0.12f, 182f, waterColor, MaterialKind.GLASS_STOREFRONT, emissive = 0.16f, hasCollider = false, blocksCamera = false)
    addBox(cx, 0.05f, 99f, 15f, 0.12f, 182f, waterColor, MaterialKind.GLASS_STOREFRONT, emissive = 0.16f, hasCollider = false, blocksCamera = false)
    addBox(cx, 0.05f, 0f, 15f, 0.12f, 16f, waterColor, MaterialKind.GLASS_STOREFRONT, emissive = 0.16f, hasCollider = false, blocksCamera = false)
    for (side in listOf(-1f, 1f)) {
      addBox(cx + side * 9.3f, 0.02f, 0f, 3.6f, 0.16f, 392f, sandColor, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
      addBox(cx + side * 13.5f, -0.02f, 0f, 5f, 0.14f, 392f, bankGrass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
    }
    // Ponte da BR-430 sobre o rio
    addBox(cx, 0.16f, 0f, 30f, 0.14f, 15f, bridgeDeck, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(cx, 0.24f, 0f, 30f, 0.03f, 12f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
    for (side in listOf(-1f, 1f)) {
      addBox(cx, 0.85f, side * 7.1f, 30f, 0.55f, 0.35f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
      addBox(cx, 0.45f, side * 7.1f, 30f, 0.5f, 0.3f, bridgeDeck, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    }
    for (px in listOf(cx - 5f, cx + 5f)) {
      addBox(px, 0.1f, -8.2f, 1.1f, 1.4f, 1.1f, rockColor, MaterialKind.PLAZA_TILE)
      addBox(px, 0.1f, 8.2f, 1.1f, 1.4f, 1.1f, rockColor, MaterialKind.PLAZA_TILE)
    }
    // Pedras, juncos e arvores nas margens + pier de madeira
    var rz = -170f
    var rSeed = 0
    while (rz <= 170f) {
      rSeed++
      if (kotlin.math.abs(rz) > 14f) {
        val side = if (rSeed % 2 == 0) -1f else 1f
        addBox(cx + side * 8.2f, 0.22f, rz, 1.3f, 0.7f, 1.1f, rockColor, MaterialKind.PLAZA_TILE, yawDeg = (rSeed * 37 % 60).toFloat(), hasCollider = false, blocksCamera = false)
        addBox(cx - side * 7.6f, 0.45f, rz + 3f, 0.5f, 1.1f, 0.5f, reedColor, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
        if (rSeed % 3 == 0) {
          place(if (rSeed % 2 == 0) "kc-buriti.rgm" else "kc-ipe-amarelo.rgm", cx + side * 14.5f, rz + 6f, "rio-aurora")
        }
      }
      rz += 17f
    }
    addBox(cx - 10.5f, 0.32f, 34f, 7f, 0.22f, 2.4f, floatArrayOf(0.48f, 0.32f, 0.20f), MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
    highwaySign(cx - 17f, -9.5f, 0f)
    waterZones += WaterZone("Rio Aurora", cx - 7.5f, cx + 7.5f, -190f, -8f, 0.12f)
    waterZones += WaterZone("Rio Aurora", cx - 7.5f, cx + 7.5f, 8f, 190f, 0.12f)
  }

  fun riverNorth(cz: Float) {
    addBox(0f, -0.22f, cz, 392f, 0.3f, 17f, deepColor, MaterialKind.GLASS_STOREFRONT, hasCollider = false, blocksCamera = false)
    addBox(-99f, 0.05f, cz, 182f, 0.12f, 15f, waterColor, MaterialKind.GLASS_STOREFRONT, emissive = 0.16f, hasCollider = false, blocksCamera = false)
    addBox(99f, 0.05f, cz, 182f, 0.12f, 15f, waterColor, MaterialKind.GLASS_STOREFRONT, emissive = 0.16f, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.05f, cz, 16f, 0.12f, 15f, waterColor, MaterialKind.GLASS_STOREFRONT, emissive = 0.16f, hasCollider = false, blocksCamera = false)
    for (side in listOf(-1f, 1f)) {
      addBox(0f, 0.02f, cz + side * 9.3f, 392f, 0.16f, 3.6f, sandColor, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
      addBox(0f, -0.02f, cz + side * 13.5f, 392f, 0.14f, 5f, bankGrass, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
    }
    addBox(0f, 0.16f, cz, 15f, 0.14f, 30f, bridgeDeck, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    addBox(0f, 0.24f, cz, 12f, 0.03f, 30f, asphalt, MaterialKind.ASPHALT_ROAD, hasCollider = false, blocksCamera = false)
    for (side in listOf(-1f, 1f)) {
      addBox(side * 7.1f, 0.85f, cz, 0.35f, 0.55f, 30f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
      addBox(side * 7.1f, 0.45f, cz, 0.3f, 0.5f, 30f, bridgeDeck, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
    }
    for (pz in listOf(cz - 5f, cz + 5f)) {
      addBox(-8.2f, 0.1f, pz, 1.1f, 1.4f, 1.1f, rockColor, MaterialKind.PLAZA_TILE)
      addBox(8.2f, 0.1f, pz, 1.1f, 1.4f, 1.1f, rockColor, MaterialKind.PLAZA_TILE)
    }
    var rx = -170f
    var rSeed = 0
    while (rx <= 170f) {
      rSeed++
      if (kotlin.math.abs(rx) > 14f) {
        val side = if (rSeed % 2 == 0) -1f else 1f
        addBox(rx, 0.22f, cz + side * 8.2f, 1.1f, 0.7f, 1.3f, rockColor, MaterialKind.PLAZA_TILE, yawDeg = (rSeed * 41 % 60).toFloat(), hasCollider = false, blocksCamera = false)
        addBox(rx + 3f, 0.45f, cz - side * 7.6f, 0.5f, 1.1f, 0.5f, reedColor, MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
        if (rSeed % 3 == 0) {
          place(if (rSeed % 2 == 0) "sub-tree-large.rgm" else "kc-ipe-amarelo.rgm", rx + 6f, cz + side * 14.5f, "rio-porto-alto")
        }
      }
      rx += 17f
    }
    addBox(34f, 0.32f, cz + 10.5f, 2.4f, 0.22f, 7f, floatArrayOf(0.48f, 0.32f, 0.20f), MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
    highwaySign(9.5f, cz + 17f, 90f)
    waterZones += WaterZone("Rio Porto Alto", -190f, -8f, cz - 7.5f, cz + 7.5f, 0.12f)
    waterZones += WaterZone("Rio Porto Alto", 8f, 190f, cz - 7.5f, cz + 7.5f, 0.12f)
  }

  riverEast(255f)
  riverNorth(-255f)

  // ---------- VILA AURORA (leste, cidade brasileira) ----------
  val vaX = 430f
  val vaZ = 0f
  addBox(vaX, -0.06f, vaZ, 150f, 0.12f, 150f, floatArrayOf(0.34f, 0.52f, 0.32f), MaterialKind.GRASS_FOLIAGE, hasCollider = false, blocksCamera = false)
  for (off in listOf(-52f, -26f, 0f, 26f, 52f)) {
    roadV(vaX + off, vaZ, 130f)
    if (off != 0f) roadH(vaX, vaZ + off, 130f)
  }
  val vaHouses = listOf(
    "kc-casa-simples.rgm", "br-casa-terrea.rgm", "kc-casa-media.rgm", "br-casa-alpendre.rgm",
    "kc-casa-sobrado.rgm", "br-casa-popular.rgm", "kc-casas-geminadas.rgm", "br-casa-laje.rgm",
    "kc-casa-simples-b.rgm", "br-casa-sobrado.rgm", "kc-casa-terraco.rgm", "br-casa-terrea.rgm",
    "kc-casa-economica.rgm", "br-sobrado-comercio.rgm", "kc-casa-simples.rgm", "br-casa-quintal.rgm",
  )
  val vaShops = listOf(
    "kc-mercado.rgm", "br-padaria-toldo.rgm", "kc-loja-esquina.rgm", "kc-restaurante.rgm",
    "kc-loja-simples.rgm", "kc-banco.rgm", "kc-feira-livre.rgm", "br-predio-apartamentos.rgm",
  )
  var vaSeed = 0
  for (bx in listOf(-39f, -13f, 13f, 39f)) {
    for (bz in listOf(-39f, -13f, 13f, 39f)) {
      vaSeed++
      val facing = if (bz < 0) 0f else 180f
      if (bz == -13f || bz == 13f) {
        // Fileira comercial de frente para a avenida central
        place(vaShops[vaSeed % vaShops.size], vaX + bx, vaZ + bz, "vila-aurora", yawDeg = facing)
      } else {
        place(vaHouses[vaSeed % vaHouses.size], vaX + bx, vaZ + bz, "vila-aurora", yawDeg = facing)
      }
      // Arvore brasileira na esquina do quarteirao
      val tree = if (vaSeed % 3 == 0) "kc-buriti.rgm" else if (vaSeed % 3 == 1) "kc-ipe-amarelo.rgm" else "br-arvore-ipe.rgm"
      place(tree, vaX + bx + (if (bx < 0f) -5.2f else 5.2f), vaZ + bz + (if (bz < 0f) -5.2f else 5.2f), "vila-aurora")
    }
  }
  // Predios publicos nos cantos da praca de entrada
  place("kc-igreja-matriz.rgm", vaX - 39f, vaZ - 66f, "vila-aurora")
  place("kc-prefeitura.rgm", vaX + 39f, vaZ - 66f, "vila-aurora")
  place("kc-escola.rgm", vaX - 39f, vaZ + 66f, "vila-aurora", yawDeg = 180f)
  place("kc-posto-saude.rgm", vaX + 39f, vaZ + 66f, "vila-aurora", yawDeg = 180f)
  place("br-delegacia.rgm", vaX - 70f, vaZ - 13f, "vila-aurora", yawDeg = 90f)
  place("br-escola-estadual.rgm", vaX + 70f, vaZ + 13f, "vila-aurora", yawDeg = 270f)
  // Mobiliario urbano
  for (off in listOf(-26f, 26f)) {
    place("kc-ponto-onibus.rgm", vaX + off + 6.2f, vaZ - 9.5f, "vila-aurora", yawDeg = 90f)
    place("kc-ponto-onibus.rgm", vaX + off - 6.2f, vaZ + 9.5f, "vila-aurora", yawDeg = 270f)
  }
  var lampSeed = 0
  for (lx2 in listOf(-52f, -26f, 0f, 26f, 52f)) {
    for (lz2 in listOf(-26f, 26f)) {
      lampSeed++
      place("kc-poste-luz.rgm", vaX + lx2 + 6.2f, vaZ + lz2 + 6.2f, "vila-aurora", collide = false)
      if (lampSeed % 2 == 0) {
        place("kc-banco-praca.rgm", vaX + lx2 - 6.2f, vaZ + lz2 - 6.2f, "vila-aurora", collide = false)
      }
    }
  }
  place("kc-orelhao.rgm", vaX - 8f, vaZ - 8f, "vila-aurora", collide = false)
  place("kc-lixeira.rgm", vaX + 8f, vaZ + 8f, "vila-aurora", collide = false)
  place("kc-semaforo.rgm", vaX + 6.5f, vaZ - 6.5f, "vila-aurora", collide = false)
  place("kc-semaforo.rgm", vaX - 6.5f, vaZ + 6.5f, "vila-aurora", yawDeg = 180f, collide = false)
  // Veiculos estacionados
  place("kc-carro.rgm", vaX - 18f, vaZ - 7.2f, "vila-aurora", yawDeg = 90f)
  place("kc-taxi.rgm", vaX + 18f, vaZ + 7.2f, "vila-aurora", yawDeg = 270f)
  place("kc-carro.rgm", vaX + 32f, vaZ - 18f, "vila-aurora")
  place("kc-onibus.rgm", vaX - 32f, vaZ + 16f, "vila-aurora", yawDeg = 180f)
  place("kc-ambulancia.rgm", vaX + 43f, vaZ + 62f, "vila-aurora", yawDeg = 90f)
  cityAreas += CityArea("Vila Aurora", vaX - 80f, vaX + 80f, vaZ - 80f, vaZ + 80f)
  cityCenters += Vec3(vaX, 0f, vaZ)

  // ---------- PORTO ALTO (norte, centro comercial) ----------
  val paX = 0f
  val paZ = -430f
  addBox(paX, -0.06f, paZ, 170f, 0.12f, 170f, floatArrayOf(0.42f, 0.46f, 0.42f), MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false)
  for (off in listOf(-52f, -26f, 0f, 26f, 52f)) {
    roadH(paX, paZ + off, 140f)
    if (off != 0f) roadV(paX + off, paZ, 140f)
  }
  val paTowers = listOf(
    "ken-building-a.rgm", "ken-building-c.rgm", "kay-building-a.rgm", "ken-building-e.rgm",
    "ken-skyscraper-a.rgm", "ken-building-g.rgm", "kay-building-c.rgm", "ken-building-b.rgm",
    "ken-building-b.rgm", "ken-skyscraper-c.rgm", "kay-building-e.rgm", "ken-building-h.rgm",
    "ken-building-c.rgm", "kay-building-g.rgm", "ken-building-a.rgm", "ken-skyscraper-a.rgm",
  )
  var paSeed = 0
  for (bx in listOf(-39f, -13f, 13f, 39f)) {
    for (bz in listOf(-39f, -13f, 13f, 39f)) {
      paSeed++
      if (bx == -13f && bz == -13f) {
        place("quat-building-small.rgm", paX + bx, paZ + bz, "porto-alto", scale = 0.82f)
      } else if (bx == 13f && bz == 13f) {
        place("quat-building-medium.rgm", paX + bx, paZ + bz, "porto-alto", yawDeg = 180f, scale = 0.82f)
      } else if (bx == 39f && bz == -39f) {
        place("quat-building-large.rgm", paX + bx, paZ + bz, "porto-alto", scale = 0.8f)
      } else {
        place(paTowers[paSeed % paTowers.size], paX + bx, paZ + bz, "porto-alto", yawDeg = if (bz < 0) 0f else 180f, scale = if (bx == -13f || bx == 13f) 0.82f else 0.92f)
      }
      if (paSeed % 2 == 0) {
        place("kay-bush.rgm", paX + bx + (if (bx < 0f) -5.2f else 5.2f), paZ + bz + (if (bz < 0f) -5.2f else 5.2f), "porto-alto", collide = false)
      } else {
        place("sub-tree-large.rgm", paX + bx + (if (bx < 0f) -5.2f else 5.2f), paZ + bz + (if (bz < 0f) -5.2f else 5.2f), "porto-alto")
      }
    }
  }
  // Bairro suburbano na borda sul de Porto Alto (Kenney Suburban)
  val paHouses = listOf(
    "sub-house-a.rgm", "sub-house-c.rgm", "sub-house-e.rgm", "sub-house-g.rgm",
    "sub-house-i.rgm", "sub-house-k.rgm", "sub-house-a.rgm", "sub-house-c.rgm",
  )
  var houseSeed = 0
  for (hx in listOf(-56f, -40f, -24f, 24f, 40f, 56f)) {
    houseSeed++
    place(paHouses[houseSeed % paHouses.size], paX + hx, paZ + 76f, "porto-alto", yawDeg = 180f)
    place("sub-tree-small.rgm", paX + hx + 7f, paZ + 72f, "porto-alto")
    place("sub-fence.rgm", paX + hx, paZ + 71f, "porto-alto", collide = false)
  }
  place("kay-watertower.rgm", paX - 66f, paZ - 66f, "porto-alto")
  place("ken-low-detail-a.rgm", paX + 66f, paZ - 66f, "porto-alto")
  place("ken-low-detail-c.rgm", paX - 66f, paZ + 40f, "porto-alto")
  // Props KayKit / Kenney Roads
  for (off in listOf(-26f, 26f)) {
    place("kay-streetlight.rgm", paX + off + 6.2f, paZ - 6.2f, "porto-alto", collide = false)
    place("kay-streetlight.rgm", paX + off - 6.2f, paZ + 6.2f, "porto-alto", yawDeg = 180f, collide = false)
    place("kay-bench.rgm", paX + off + 6.2f, paZ - 8.5f, "porto-alto", collide = false)
    place("kay-trash.rgm", paX + off + 6.2f, paZ + 8.5f, "porto-alto", collide = false)
  }
  place("kay-trafficlight.rgm", paX + 6.5f, paZ - 6.5f, "porto-alto", collide = false)
  place("kay-trafficlight.rgm", paX - 6.5f, paZ + 6.5f, "porto-alto", yawDeg = 180f, collide = false)
  place("kay-firehydrant.rgm", paX + 8f, paZ - 8f, "porto-alto", collide = false)
  place("kay-dumpster.rgm", paX - 18f, paZ - 20f, "porto-alto")
  place("road-dumpster.rgm", paX + 20f, paZ + 20f, "porto-alto")
  // Veiculos estacionados
  place("kay-car-sedan.rgm", paX - 7.2f, paZ - 16f, "porto-alto")
  place("kay-car-taxi.rgm", paX + 7.2f, paZ + 18f, "porto-alto", yawDeg = 180f)
  place("kay-car-police.rgm", paX + 32f, paZ - 14f, "porto-alto")
  place("kay-car-hatchback.rgm", paX - 32f, paZ + 18f, "porto-alto", yawDeg = 180f)
  cityAreas += CityArea("Porto Alto", paX - 85f, paX + 85f, paZ - 85f, paZ + 90f)
  cityCenters += Vec3(paX, 0f, paZ)


  // ---------- COMIDA FUNCIONAL NAS CIDADES NOVAS (2.1) ----------
  // Barraca da Vila Aurora na entrada da rodovia (sul da pista, x=408)
  addBox(500f, 0.55f, 20f, 5.5f, 1.1f, 1.1f, floatArrayOf(0.42f, 0.26f, 0.16f), MaterialKind.WOOD_BARK)
  addBox(500f, 2.7f, 20f, 6.5f, 0.22f, 3.2f, floatArrayOf(0.92f, 0.42f, 0.18f), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
  for (px in listOf(497.2f, 502.8f)) {
    addBox(px, 1.35f, 18.7f, 0.18f, 2.7f, 0.18f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
    addBox(px, 1.35f, 21.3f, 0.18f, 2.7f, 0.18f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
  }
  addBox(500f, 3.25f, 20f, 5f, 0.7f, 0.3f, darkSign(), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
  addBox(500f, 3.25f, 19.8f, 4.2f, 0.35f, 0.12f, floatArrayOf(1f, 0.62f, 0.2f), MaterialKind.EMISSIVE_NEON, emissive = 0.9f, hasCollider = false, blocksCamera = false)
  place("kc-banco-praca.rgm", 496f, 17f, "vila-aurora", collide = false)
  place("kc-lixeira.rgm", 504f, 17f, "vila-aurora", collide = false)
  shops += ShopDefinition(
    id = "shop_vila_aurora",
    name = "Barraca da Aurora",
    subtitle = "Comida caseira • Vila Aurora",
    category = ShopCategory.RESTAURANT,
    clerkName = "Seu Zé (Barraqueiro)",
    clerkGreeting = "Chega mais! Pastel frito na hora, caldo de cana e marmita da roça.",
    doorPosition = Vec3(500f, 0f, 18f),
    clerkPosition = Vec3(500f, 0f, 21.8f),
    interiorBounds = AABB(496f, 0f, 17.5f, 504f, 4f, 23.5f),
    items = listOf(
      ShopItem("pastel_aurora", "Pastel de Feira", "Queijo e carne, frito na hora.", 12, 34f, 6f),
      ShopItem("marmita_roca", "Marmita da Roça", "Arroz, feijão tropeiro, frango caipira e angu.", 22, 62f, 14f),
      ShopItem("caldo_cana", "Caldo de Cana", "Moído na hora, bem gelado.", 7, 20f, 4f, isDrink = true),
      ShopItem("pamonha", "Pamonha Doce", "Milho verde com queijo coalho.", 10, 26f, 5f),
    ),
  )
  // Cafe de Porto Alto na entrada da rodovia (leste da pista, z=-408)
  addBox(-38f, 0.55f, -320f, 1.1f, 1.1f, 5.5f, floatArrayOf(0.22f, 0.30f, 0.38f), MaterialKind.WOOD_BARK)
  addBox(-38f, 2.7f, -320f, 3.2f, 0.22f, 6.5f, floatArrayOf(0.12f, 0.55f, 0.58f), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
  for (pz in listOf(-322.8f, -317.2f)) {
    addBox(-39.3f, 1.35f, pz, 0.18f, 2.7f, 0.18f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
    addBox(-36.7f, 1.35f, pz, 0.18f, 2.7f, 0.18f, signPost, MaterialKind.CAR_METALLIC, hasCollider = false, blocksCamera = false)
  }
  addBox(-38f, 3.25f, -320f, 0.3f, 0.7f, 5f, darkSign(), MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
  addBox(-38.2f, 3.25f, -320f, 0.12f, 0.35f, 4.2f, floatArrayOf(0.3f, 0.9f, 0.9f), MaterialKind.EMISSIVE_NEON, emissive = 0.9f, hasCollider = false, blocksCamera = false)
  place("kay-bench.rgm", -34f, -316f, "porto-alto", yawDeg = 90f, collide = false)
  place("kay-trash.rgm", -34f, -324f, "porto-alto", collide = false)
  shops += ShopDefinition(
    id = "shop_porto_alto",
    name = "Café Porto Alto",
    subtitle = "Café & lanches • Porto Alto",
    category = ShopCategory.DRINKS,
    clerkName = "Lívia (Barista)",
    clerkGreeting = "Oi! Café especial, croissant e sanduíche natural para a viagem.",
    doorPosition = Vec3(-36f, 0f, -320f),
    clerkPosition = Vec3(-39.8f, 0f, -320f),
    interiorBounds = AABB(-41f, 0f, -324f, -35f, 4f, -316f),
    items = listOf(
      ShopItem("cafe_especial", "Café Especial", "Grãos selecionados, coado na hora.", 11, 24f, 6f, isDrink = true),
      ShopItem("croissant", "Croissant de Queijo", "Folhado dourado e crocante.", 14, 32f, 6f),
      ShopItem("sanduiche_porto", "Sanduíche Porto Alto", "Peito de peru, queijo branco e rúcula.", 17, 40f, 8f),
      ShopItem("suco_verde", "Suco Verde Detox", "Couve, maçã e gengibre.", 13, 26f, 10f, isDrink = true),
    ),
  )

  // Areas das rodovias (depois das cidades: cidade tem prioridade)
  cityAreas += CityArea("Rodovia Aurora • BR-430", 150f, 350f, -16f, 16f)
  cityAreas += CityArea("Rodovia Porto Alto • BR-430", -16f, 16f, -350f, -150f)
  cityAreas += CityArea("Rio Aurora", 240f, 270f, -195f, 195f)
  cityAreas += CityArea("Rio Porto Alto", -195f, 195f, -270f, -240f)
}
