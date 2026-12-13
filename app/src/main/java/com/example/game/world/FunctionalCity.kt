package com.example.game.world

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.game.model.CarCatalog
import com.example.game.model.HouseDef
import com.example.game.model.InteractKind
import com.example.game.model.InteractPoint
import com.example.game.model.MaterialKind
import com.example.game.model.OutfitCatalog
import com.example.game.model.PlazaBench
import com.example.game.model.ShopAction
import com.example.game.model.ShopCategory
import com.example.game.model.ShopDefinition
import com.example.game.model.ShopItem
import com.example.game.model.WeaponSkinCatalog

/**
 * REDGOV 2.4 (parte B): mundo funcional.
 *
 * Lojas/servicos entraveis nas tres cidades (roupas, banco, farmacia,
 * hotel, posto/oficina, delegacia, universidade, mercados, padaria e a
 * concessionaria RedMotors Luxo) + 6 casas a venda mobiliadas.
 *
 * Convencao local de cada predio: a porta fica em lz = -localD/2
 * (frente), o fundo em lz = +localD/2 e lx corre ao longo da fachada.
 * Isso permite reusar o mesmo interior mobiliado virado para qualquer
 * rua (norte/sul/leste/oeste) sem duplicar geometria.
 *
 * Plots escolhidos em vao livres do mapa 2.3 (ver relatorio da tarefa):
 * Redland usa os quarteiroes livres fora do anel da praca e as faixas
 * entre as avenidas de 80/105; Vila Aurora e Porto Alto usam o perimetro
 * fora da grade de quarteiroes ja ocupada por modelos.
 */
fun GhostCityWorld.buildFunctionalCity() {
  val builder = FunctionalCityBuilder(this)
  builder.buildRedland()
  builder.buildVilaAurora()
  builder.buildPortoAlto()
}

private class FunctionalCityBuilder(private val w: GhostCityWorld) {

  // ---- paleta ----
  private val white = floatArrayOf(0.95f, 0.95f, 0.96f)
  private val cream = floatArrayOf(0.93f, 0.86f, 0.72f)
  private val wallWarm = floatArrayOf(0.92f, 0.89f, 0.84f)
  private val wallCool = floatArrayOf(0.87f, 0.90f, 0.94f)
  private val floorWood = floatArrayOf(0.62f, 0.44f, 0.28f)
  private val floorTile = floatArrayOf(0.80f, 0.81f, 0.83f)
  private val floorDark = floatArrayOf(0.42f, 0.43f, 0.47f)
  private val ceiling = floatArrayOf(0.94f, 0.93f, 0.90f)
  private val glass = floatArrayOf(0.55f, 0.76f, 0.90f)
  private val dark = floatArrayOf(0.14f, 0.15f, 0.19f)
  private val metal = floatArrayOf(0.55f, 0.58f, 0.63f)
  private val woodDark = floatArrayOf(0.40f, 0.25f, 0.15f)
  private val woodLight = floatArrayOf(0.74f, 0.55f, 0.34f)
  private val red = floatArrayOf(0.82f, 0.16f, 0.24f)
  private val teal = floatArrayOf(0.12f, 0.55f, 0.58f)
  private val green = floatArrayOf(0.20f, 0.62f, 0.34f)
  private val blue = floatArrayOf(0.18f, 0.38f, 0.78f)
  private val gold = floatArrayOf(0.95f, 0.72f, 0.20f)
  private val pink = floatArrayOf(0.92f, 0.36f, 0.62f)
  private val orange = floatArrayOf(0.94f, 0.52f, 0.18f)
  private val purple = floatArrayOf(0.48f, 0.30f, 0.72f)
  private val leaf = floatArrayOf(0.24f, 0.55f, 0.30f)
  private val goodsColors = listOf(red, gold, teal, green, orange, purple, pink, blue)

  // ---- contexto do predio atual ----
  private var cx = 0f
  private var cz = 0f
  private var side = "south"
  private var localW = 12f
  private var localD = 12f
  private var height = 4.6f
  private var chunk = "redland-sul"
  private var accent = red
  private var clerkLx = 0f
  private var clerkLz = 0f

  // ================= primitivas =================

  private fun box(
    x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
    color: FloatArray, mat: MaterialKind = MaterialKind.MATTE_PLASTER,
    collide: Boolean = true, emissive: Float = 0f,
  ) {
    w.addBox(x, y, z, sx, sy, sz, color, mat, emissive = emissive, hasCollider = collide, blocksCamera = collide)
  }

  /** Local (lx ao longo da fachada, lz frente->fundo) para mundo. */
  private fun lw(lx: Float, lz: Float): Pair<Float, Float> = when (side) {
    "north" -> (cx - lx) to (cz + lz)
    "west" -> (cx + lz) to (cz + lx)
    "east" -> (cx - lz) to (cz - lx)
    else -> (cx + lx) to (cz - lz) // south
  }

  private fun doorYaw(): Float = when (side) {
    "north" -> 180f
    "west" -> 270f
    "east" -> 90f
    else -> 0f
  }

  /** Caixa em coordenadas locais do predio (tamanhos tambem locais). */
  private fun lbox(
    lx: Float, y: Float, lz: Float, slx: Float, sy: Float, slz: Float,
    color: FloatArray, mat: MaterialKind = MaterialKind.MATTE_PLASTER,
    collide: Boolean = true, emissive: Float = 0f,
  ) {
    val (x, z) = lw(lx, lz)
    if (side == "east" || side == "west") {
      box(x, y, z, slz, sy, slx, color, mat, collide, emissive)
    } else {
      box(x, y, z, slx, sy, slz, color, mat, collide, emissive)
    }
  }

  private fun begin(
    centerX: Float, centerZ: Float, worldW: Float, worldD: Float,
    doorSide: String, h: Float, chunkName: String, accentColor: FloatArray,
  ) {
    cx = centerX
    cz = centerZ
    side = doorSide
    height = h
    chunk = chunkName
    accent = accentColor
    if (doorSide == "east" || doorSide == "west") {
      localW = worldD
      localD = worldW
    } else {
      localW = worldW
      localD = worldD
    }
    clerkLx = 0f
    clerkLz = localD / 2f - 1.35f
  }

  /** Sala com piso, teto, paredes com colisor e vao de porta na frente. */
  private fun room(floorColor: FloatArray, wallColor: FloatArray, doorWidth: Float) {
    val hw = localW / 2f
    val hd = localD / 2f
    lbox(0f, 0.07f, 0f, localW, 0.1f, localD, floorColor, MaterialKind.PLAZA_TILE, collide = false)
    lbox(0f, height + 0.15f, 0f, localW + 0.4f, 0.3f, localD + 0.4f, ceiling, collide = false)
    // parede do fundo e laterais inteiras
    lbox(0f, height / 2f, hd, localW, height, 0.45f, wallColor)
    lbox(-hw, height / 2f, 0f, 0.45f, height, localD, wallColor)
    lbox(hw, height / 2f, 0f, 0.45f, height, localD, wallColor)
    // parede da frente com vao da porta
    val seg = (localW - doorWidth) / 2f
    if (seg > 0.2f) {
      lbox(-(doorWidth / 2f + seg / 2f), height / 2f, -hd, seg, height, 0.45f, wallColor)
      lbox(doorWidth / 2f + seg / 2f, height / 2f, -hd, seg, height, 0.45f, wallColor)
    }
    lbox(0f, height - 0.45f, -hd, doorWidth, 0.9f, 0.45f, wallColor, collide = false)
    // luminarias de teto
    val lights = if (localW > 18f) listOf(-localW / 3f, 0f, localW / 3f) else listOf(-localW / 4f, localW / 4f)
    for (lx in lights) {
      lbox(lx, height - 0.12f, 0f, 1.7f, 0.12f, 0.55f, white, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.85f)
    }
  }

  /** Fachada: vidro, toldo, letreiro neon, janelas, platibanda e modelo no topo. */
  private fun facade(doorWidth: Float, topModel: String?, glassFront: Boolean) {
    val hw = localW / 2f
    val hd = localD / 2f
    if (glassFront) {
      val seg = (localW - doorWidth) / 2f - 0.5f
      if (seg > 0.6f) {
        for (sgn in listOf(-1f, 1f)) {
          val gx = sgn * (doorWidth / 2f + 0.25f + seg / 2f)
          lbox(gx, 1.65f, -hd - 0.30f, seg, 3.1f, 0.18f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
          // montantes do vidro
          var mx = gx - seg / 2f + 0.9f
          while (mx < gx + seg / 2f - 0.4f) {
            lbox(mx, 1.65f, -hd - 0.38f, 0.14f, 3.2f, 0.14f, dark, collide = false)
            mx += 1.8f
          }
          lbox(gx, 3.28f, -hd - 0.38f, seg, 0.16f, 0.16f, dark, collide = false)
        }
      }
    } else {
      // janelas da fachada com moldura e floreira
      for (sgn in listOf(-1f, 1f)) {
        val wx = sgn * (localW / 4f + 0.8f)
        lbox(wx, 2.1f, -hd - 0.30f, 2.6f, 1.7f, 0.18f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
        lbox(wx, 2.1f, -hd - 0.42f, 0.12f, 1.7f, 0.10f, white, collide = false)
        lbox(wx, 1.12f, -hd - 0.45f, 2.8f, 0.18f, 0.35f, woodDark, MaterialKind.WOOD_BARK, collide = false)
        lbox(wx, 1.32f, -hd - 0.45f, 2.6f, 0.28f, 0.30f, pink, collide = false)
      }
    }
    // batentes + verga da porta
    lbox(-doorWidth / 2f - 0.12f, 1.7f, -hd - 0.18f, 0.24f, 3.4f, 0.30f, accent, collide = false)
    lbox(doorWidth / 2f + 0.12f, 1.7f, -hd - 0.18f, 0.24f, 3.4f, 0.30f, accent, collide = false)
    lbox(0f, 3.48f, -hd - 0.18f, doorWidth + 0.5f, 0.42f, 0.30f, accent, collide = false)
    // toldo com listras
    val awningW = minOf(localW - 1f, 11f)
    lbox(0f, 3.72f, -hd - 0.95f, awningW, 0.20f, 2.0f, accent, collide = false)
    var stripe = -awningW / 2f + 0.55f
    while (stripe < awningW / 2f - 0.3f) {
      lbox(stripe, 3.84f, -hd - 0.95f, 0.55f, 0.06f, 2.0f, white, collide = false)
      stripe += 1.1f
    }
    // letreiro: placa escura + faixa neon + "letras" abstratas emissivas
    val signW = minOf(localW * 0.78f, 16f)
    lbox(0f, height + 0.62f, -hd - 0.30f, signW, 1.05f, 0.38f, dark, collide = false)
    lbox(0f, height + 0.62f, -hd - 0.55f, signW * 0.92f, 0.16f, 0.10f, accent, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.95f)
    var letter = -signW / 2f + 1.0f
    var li = 0
    while (letter < signW / 2f - 0.7f) {
      val lh = if (li % 3 == 0) 0.55f else 0.38f
      lbox(letter, height + 0.95f, -hd - 0.55f, 0.42f, lh, 0.10f, white, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.75f)
      letter += 0.95f
      li++
    }
    // janelas laterais e do fundo
    for (sgn in listOf(-1f, 1f)) {
      for (wz in listOf(-localD / 4f, localD / 4f)) {
        lbox(sgn * (hw + 0.28f), 2.4f, wz, 0.18f, 1.6f, 2.4f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
      }
    }
    for (wx in listOf(-localW / 4f, localW / 4f)) {
      lbox(wx, 2.5f, hd + 0.28f, 2.4f, 1.5f, 0.18f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
    }
    // platibanda, caixa d'agua e ar-condicionado no telhado
    lbox(0f, height + 0.38f, -hd, localW + 0.3f, 0.45f, 0.35f, accent, collide = false)
    lbox(0f, height + 0.38f, hd, localW + 0.3f, 0.45f, 0.35f, accent, collide = false)
    lbox(-hw, height + 0.38f, 0f, 0.35f, 0.45f, localD + 0.3f, accent, collide = false)
    lbox(hw, height + 0.38f, 0f, 0.35f, 0.45f, localD + 0.3f, accent, collide = false)
    if (topModel == null) {
      lbox(-hw + 1.6f, height + 0.95f, hd - 1.6f, 1.5f, 1.3f, 1.5f, blue, collide = false)
      lbox(hw - 1.8f, height + 0.75f, hd - 1.4f, 1.8f, 0.9f, 1.0f, metal, MaterialKind.CAR_METALLIC, collide = false)
      lbox(hw - 1.8f, height + 0.75f, -hd + 1.6f, 1.4f, 0.9f, 0.9f, metal, MaterialKind.CAR_METALLIC, collide = false)
    } else {
      val scale = (minOf(localW, localD) / 12.5f).coerceIn(0.65f, 1.15f)
      w.addPlacement(
        ModelPlacement(topModel, cx, cz, yawDeg = doorYaw(), scale = scale, chunk = chunk, collide = false, y = height + 0.30f),
      )
    }
  }

  private fun planter(lx: Float, lz: Float) {
    lbox(lx, 0.32f, lz, 1.7f, 0.55f, 0.8f, cream, MaterialKind.PLAZA_TILE)
    lbox(lx, 0.72f, lz, 1.55f, 0.35f, 0.65f, leaf, MaterialKind.GRASS_FOLIAGE, collide = false)
    for (i in -1..1) {
      lbox(lx + i * 0.5f, 0.95f, lz, 0.26f, 0.20f, 0.26f, goodsColors[(i + 4) % goodsColors.size], collide = false)
    }
  }

  private fun lampPost(lx: Float, lz: Float) {
    lbox(lx, 2.1f, lz, 0.20f, 4.2f, 0.20f, dark, MaterialKind.CAR_METALLIC)
    lbox(lx, 4.25f, lz - 0.55f, 0.16f, 0.16f, 1.3f, dark, collide = false)
    lbox(lx, 4.12f, lz - 1.15f, 0.42f, 0.20f, 0.62f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.9f)
  }

  private fun benchOutdoor(lx: Float, lz: Float) {
    lbox(lx, 0.48f, lz, 2.1f, 0.12f, 0.58f, woodLight, MaterialKind.WOOD_BARK)
    lbox(lx, 0.88f, lz + 0.30f, 2.1f, 0.72f, 0.12f, woodLight, MaterialKind.WOOD_BARK, collide = false)
    lbox(lx - 0.9f, 0.24f, lz, 0.14f, 0.48f, 0.55f, dark, collide = false)
    lbox(lx + 0.9f, 0.24f, lz, 0.14f, 0.48f, 0.55f, dark, collide = false)
    val (x, z) = lw(lx, lz)
    val hx = if (side == "east" || side == "west") 0.5f else 1.05f
    val hz = if (side == "east" || side == "west") 1.05f else 0.5f
    w.solidColliders.add(AABB(x - hx, 0f, z - hz, x + hx, 1.1f, z + hz))
    w.benches += PlazaBench("bench_func_${w.benches.size + 1}", Vec3(x, 0f, z), doorYaw())
  }

  private fun totem(lx: Float, lz: Float) {
    lbox(lx, 1.5f, lz, 0.28f, 3.0f, 0.28f, dark, MaterialKind.CAR_METALLIC)
    lbox(lx, 3.35f, lz, 1.5f, 1.15f, 0.30f, dark, collide = false)
    lbox(lx, 3.35f, lz - 0.20f, 1.25f, 0.85f, 0.10f, accent, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.9f)
    lbox(lx, 3.35f, lz + 0.20f, 1.25f, 0.85f, 0.10f, accent, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.9f)
  }

  /** Calcada, floreiras, banco, poste, totem e faixa de pedestres na frente. */
  private fun outdoor(crosswalk: Boolean = true, bench: Boolean = true, signTotem: Boolean = true) {
    val hd = localD / 2f
    lbox(0f, 0.05f, -hd - 1.5f, localW + 2f, 0.08f, 3.0f, floorTile, MaterialKind.PLAZA_TILE, collide = false)
    lbox(0f, 0.09f, -hd - 2.95f, localW + 2f, 0.10f, 0.35f, accent, collide = false)
    planter(-2.9f, -hd - 1.15f)
    planter(2.9f, -hd - 1.15f)
    if (bench) benchOutdoor(-localW * 0.33f, -hd - 1.45f)
    if (signTotem) totem(localW * 0.34f, -hd - 1.7f)
    lampPost(localW * 0.47f, -hd - 1.6f)
    lampPost(-localW * 0.47f, -hd - 1.6f)
    if (crosswalk) {
      for (i in -2..2) {
        lbox(i * 1.05f, 0.06f, -hd - 7.6f, 0.58f, 0.03f, 4.8f, white, collide = false)
      }
    }
  }

  private fun parkingLines(lx: Float, lz: Float) {
    // vaga pintada 3.0 x 5.6 (comprimento no eixo frente-fundo)
    lbox(lx - 1.5f, 0.06f, lz, 0.16f, 0.03f, 5.6f, white, collide = false)
    lbox(lx + 1.5f, 0.06f, lz, 0.16f, 0.03f, 5.6f, white, collide = false)
    lbox(lx, 0.06f, lz + 2.8f, 3.1f, 0.03f, 0.16f, white, collide = false)
    lbox(lx, 0.06f, lz - 2.8f, 3.1f, 0.03f, 0.16f, white, collide = false)
  }

  // ================= mobiliario (coordenadas locais) =================

  private fun counter(lx: Float, lz: Float, len: Float, color: FloatArray) {
    lbox(lx, 0.58f, lz, len, 1.16f, 1.0f, color, MaterialKind.WOOD_BARK)
    lbox(lx, 1.22f, lz, len + 0.25f, 0.13f, 1.25f, cream, collide = false)
    lbox(lx, 0.85f, lz - 0.53f, len * 0.92f, 0.22f, 0.06f, accent, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.55f)
    // caixa registradora / monitor
    lbox(lx + len / 2f - 0.8f, 1.55f, lz + 0.15f, 0.62f, 0.52f, 0.10f, dark, collide = false)
    lbox(lx + len / 2f - 0.8f, 1.55f, lz + 0.08f, 0.52f, 0.42f, 0.05f, teal, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.7f)
    lbox(lx - len / 2f + 0.7f, 1.38f, lz, 0.55f, 0.20f, 0.45f, white, collide = false)
  }

  /** Balcao de atendimento padrao no fundo; atendente atras dele. */
  private fun serviceCounter(lx: Float = 0f, len: Float = minOf(7f, localW - 4f), color: FloatArray = woodDark) {
    counter(lx, localD / 2f - 2.5f, len, color)
    clerkLx = lx
    clerkLz = localD / 2f - 1.35f
    // painel de precos / cardapio atras do atendente
    lbox(lx, 2.95f, localD / 2f - 0.32f, len * 0.9f, 1.15f, 0.14f, dark, collide = false)
    lbox(lx, 2.95f, localD / 2f - 0.42f, len * 0.8f, 0.80f, 0.06f, accent, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.5f)
  }

  private fun shelf(lx: Float, lz: Float, alongLocalX: Boolean, len: Float, color: FloatArray, seed: Int) {
    val slx = if (alongLocalX) len else 0.75f
    val slz = if (alongLocalX) 0.75f else len
    lbox(lx, 1.15f, lz, slx, 2.3f, slz, color, MaterialKind.WOOD_BARK)
    // prateleiras com produtos coloridos
    val steps = (len / 0.85f).toInt().coerceIn(2, 9)
    for (level in 0..2) {
      val y = 0.55f + level * 0.72f
      for (i in 0 until steps) {
        val off = -len / 2f + 0.5f + i * 0.85f
        val gx = if (alongLocalX) lx + off else lx
        val gz = if (alongLocalX) lz else lz + off
        val c = goodsColors[(seed + i + level * 3) % goodsColors.size]
        if (alongLocalX) {
          lbox(gx, y, gz - 0.42f, 0.52f, 0.58f, 0.30f, c, collide = false)
        } else {
          val inward = if (lx < 0f) 0.42f else -0.42f
          lbox(gx + inward, y, gz, 0.30f, 0.58f, 0.52f, c, collide = false)
        }
      }
    }
  }

  private fun clothesRack(lx: Float, lz: Float, alongLocalX: Boolean, len: Float, seed: Int) {
    val slx = if (alongLocalX) len else 0.55f
    val slz = if (alongLocalX) 0.55f else len
    lbox(lx, 0.08f, lz, slx, 0.14f, slz, metal, MaterialKind.CAR_METALLIC, collide = false)
    if (alongLocalX) {
      lbox(lx - len / 2f, 0.95f, lz, 0.10f, 1.9f, 0.10f, metal, collide = false)
      lbox(lx + len / 2f, 0.95f, lz, 0.10f, 1.9f, 0.10f, metal, collide = false)
      lbox(lx, 1.88f, lz, len, 0.09f, 0.09f, metal, collide = false)
    } else {
      lbox(lx, 0.95f, lz - len / 2f, 0.10f, 1.9f, 0.10f, metal, collide = false)
      lbox(lx, 0.95f, lz + len / 2f, 0.10f, 1.9f, 0.10f, metal, collide = false)
      lbox(lx, 1.88f, lz, 0.09f, 0.09f, len, metal, collide = false)
    }
    val steps = (len / 0.62f).toInt().coerceIn(2, 10)
    for (i in 0 until steps) {
      val off = -len / 2f + 0.4f + i * 0.62f
      val c = goodsColors[(seed + i) % goodsColors.size]
      if (alongLocalX) {
        lbox(lx + off, 1.22f, lz, 0.46f, 1.15f, 0.16f, c, collide = false)
      } else {
        lbox(lx, 1.22f, lz + off, 0.16f, 1.15f, 0.46f, c, collide = false)
      }
    }
    // colisor unico da arara
    val (x, z) = lw(lx, lz)
    val hx = if (side == "east" || side == "west") slz / 2f else slx / 2f
    val hz = if (side == "east" || side == "west") slx / 2f else slz / 2f
    w.solidColliders.add(AABB(x - hx, 0f, z - hz, x + hx, 1.9f, z + hz))
  }

  private fun mannequin(lx: Float, lz: Float, color: FloatArray) {
    lbox(lx, 0.35f, lz, 0.55f, 0.10f, 0.55f, dark, collide = false)
    lbox(lx, 0.75f, lz, 0.12f, 0.8f, 0.12f, metal, collide = false)
    lbox(lx, 1.45f, lz, 0.62f, 0.85f, 0.36f, color, collide = false)
    lbox(lx, 2.02f, lz, 0.30f, 0.30f, 0.30f, cream, collide = false)
  }

  private fun chair(lx: Float, lz: Float, backSign: Float, color: FloatArray = red) {
    lbox(lx, 0.48f, lz, 0.55f, 0.10f, 0.55f, color, collide = false)
    lbox(lx, 0.24f, lz, 0.12f, 0.48f, 0.12f, dark, collide = false)
    lbox(lx, 0.88f, lz + backSign * 0.28f, 0.55f, 0.75f, 0.10f, color, collide = false)
  }

  private fun tableSet(lx: Float, lz: Float) {
    lbox(lx, 0.78f, lz, 1.7f, 0.10f, 1.1f, woodLight, MaterialKind.WOOD_BARK)
    lbox(lx, 0.38f, lz, 0.18f, 0.76f, 0.18f, woodDark, collide = false)
    lbox(lx - 0.4f, 0.88f, lz, 0.42f, 0.08f, 0.42f, white, collide = false)
    lbox(lx + 0.45f, 0.88f, lz + 0.2f, 0.42f, 0.08f, 0.42f, white, collide = false)
    chair(lx - 1.25f, lz, 0f)
    chair(lx + 1.25f, lz, 0f)
    chair(lx, lz - 0.95f, -1f)
    chair(lx, lz + 0.95f, 1f)
  }

  private fun desk(lx: Float, lz: Float, screenBack: Boolean = true) {
    lbox(lx, 0.76f, lz, 1.9f, 0.10f, 0.95f, woodLight, MaterialKind.WOOD_BARK)
    lbox(lx - 0.85f, 0.38f, lz, 0.12f, 0.76f, 0.85f, metal, collide = false)
    lbox(lx + 0.85f, 0.38f, lz, 0.12f, 0.76f, 0.85f, metal, collide = false)
    val screenZ = if (screenBack) lz + 0.28f else lz - 0.28f
    val screenFace = if (screenBack) -0.07f else 0.07f
    lbox(lx, 1.20f, screenZ, 0.95f, 0.62f, 0.08f, dark, collide = false)
    lbox(lx, 1.20f, screenZ + screenFace, 0.85f, 0.52f, 0.04f, teal, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.7f)
    lbox(lx, 0.84f, lz, 0.75f, 0.05f, 0.45f, dark, collide = false)
    chair(lx, if (screenBack) lz - 0.95f else lz + 0.95f, if (screenBack) -1f else 1f, dark)
  }

  private fun waitingRow(lx: Float, lz: Float, count: Int, color: FloatArray = teal) {
    lbox(lx, 0.48f, lz, count * 0.85f, 0.12f, 0.60f, color)
    lbox(lx, 0.92f, lz + 0.30f, count * 0.85f, 0.80f, 0.12f, color, collide = false)
    for (i in 0 until count) {
      val off = -((count - 1) * 0.85f) / 2f + i * 0.85f
      lbox(lx + off, 0.24f, lz, 0.12f, 0.48f, 0.45f, dark, collide = false)
    }
  }

  private fun plantIndoor(lx: Float, lz: Float) {
    lbox(lx, 0.42f, lz, 0.85f, 0.85f, 0.85f, floatArrayOf(0.55f, 0.32f, 0.20f))
    lbox(lx, 1.35f, lz, 1.25f, 1.05f, 1.25f, leaf, MaterialKind.GRASS_FOLIAGE, collide = false)
  }

  private fun bed(lx: Float, lz: Float, blanket: FloatArray) {
    // cabeca no fundo (+lz), pe para a frente
    lbox(lx, 0.42f, lz, 2.2f, 0.55f, 3.4f, white)
    lbox(lx, 0.76f, lz - 0.35f, 2.3f, 0.20f, 2.5f, blanket, collide = false)
    lbox(lx, 0.82f, lz + 1.25f, 1.7f, 0.26f, 0.75f, white, collide = false)
    lbox(lx, 0.85f, lz + 1.72f, 2.3f, 1.7f, 0.24f, woodDark, MaterialKind.WOOD_BARK, collide = false)
    lbox(lx + 1.55f, 0.40f, lz + 1.35f, 0.7f, 0.8f, 0.7f, woodDark, MaterialKind.WOOD_BARK)
    lbox(lx + 1.55f, 1.05f, lz + 1.35f, 0.34f, 0.42f, 0.34f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.65f)
  }

  private fun sofa(lx: Float, lz: Float, alongLocalX: Boolean, backSign: Float, color: FloatArray) {
    if (alongLocalX) {
      lbox(lx, 0.52f, lz, 3.8f, 0.75f, 1.2f, color)
      lbox(lx, 1.08f, lz + backSign * 0.48f, 3.8f, 0.95f, 0.35f, color, collide = false)
      lbox(lx - 1.95f, 0.72f, lz, 0.35f, 0.85f, 1.2f, color, collide = false)
      lbox(lx + 1.95f, 0.72f, lz, 0.35f, 0.85f, 1.2f, color, collide = false)
      lbox(lx - 0.9f, 0.95f, lz + backSign * 0.25f, 0.65f, 0.55f, 0.22f, gold, collide = false)
      lbox(lx + 0.9f, 0.95f, lz + backSign * 0.25f, 0.65f, 0.55f, 0.22f, pink, collide = false)
    } else {
      lbox(lx, 0.52f, lz, 1.2f, 0.75f, 3.8f, color)
      lbox(lx + backSign * 0.48f, 1.08f, lz, 0.35f, 0.95f, 3.8f, color, collide = false)
      lbox(lx, 0.72f, lz - 1.95f, 1.2f, 0.85f, 0.35f, color, collide = false)
      lbox(lx, 0.72f, lz + 1.95f, 1.2f, 0.85f, 0.35f, color, collide = false)
    }
  }

  private fun tvUnit(lx: Float, lz: Float, alongLocalX: Boolean, screenSign: Float) {
    if (alongLocalX) {
      lbox(lx, 0.62f, lz, 3.4f, 0.95f, 0.62f, woodDark, MaterialKind.WOOD_BARK)
      lbox(lx, 1.95f, lz + screenSign * 0.18f, 3.1f, 1.75f, 0.14f, dark, collide = false)
      lbox(lx, 1.95f, lz + screenSign * 0.28f, 2.9f, 1.55f, 0.06f, blue, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.8f)
    } else {
      lbox(lx, 0.62f, lz, 0.62f, 0.95f, 3.4f, woodDark, MaterialKind.WOOD_BARK)
      lbox(lx + screenSign * 0.18f, 1.95f, lz, 0.14f, 1.75f, 3.1f, dark, collide = false)
      lbox(lx + screenSign * 0.28f, 1.95f, lz, 0.06f, 1.55f, 2.9f, blue, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.8f)
    }
  }

  private fun kitchen(lx: Float, lz: Float, alongLocalX: Boolean) {
    if (alongLocalX) {
      lbox(lx, 0.55f, lz, 4.2f, 1.1f, 1.15f, cream)
      lbox(lx, 1.16f, lz, 4.4f, 0.12f, 1.3f, dark, collide = false)
      lbox(lx - 1.4f, 1.26f, lz, 1.0f, 0.08f, 0.9f, metal, MaterialKind.CAR_METALLIC, collide = false)
      lbox(lx + 0.6f, 1.26f, lz, 1.1f, 0.08f, 0.95f, dark, collide = false)
      lbox(lx + 2.7f, 1.05f, lz, 1.15f, 2.1f, 1.15f, white)
      lbox(lx, 2.55f, lz + 0.25f, 4.2f, 0.95f, 0.55f, woodLight, MaterialKind.WOOD_BARK, collide = false)
    } else {
      lbox(lx, 0.55f, lz, 1.15f, 1.1f, 4.2f, cream)
      lbox(lx, 1.16f, lz, 1.3f, 0.12f, 4.4f, dark, collide = false)
      lbox(lx, 1.26f, lz - 1.4f, 0.9f, 0.08f, 1.0f, metal, MaterialKind.CAR_METALLIC, collide = false)
      lbox(lx, 1.26f, lz + 0.6f, 0.95f, 0.08f, 1.1f, dark, collide = false)
      lbox(lx, 1.05f, lz + 2.7f, 1.15f, 2.1f, 1.15f, white)
      lbox(lx + 0.25f, 2.55f, lz, 0.55f, 0.95f, 4.2f, woodLight, MaterialKind.WOOD_BARK, collide = false)
    }
  }

  private fun bathroom(lx: Float, lz: Float) {
    // box de banho, vaso, pia com espelho (canto do fundo)
    lbox(lx, 0.55f, lz + 0.7f, 2.3f, 1.1f, 1.5f, white)
    lbox(lx, 1.85f, lz + 1.35f, 2.3f, 1.6f, 0.16f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
    lbox(lx - 1.9f, 0.45f, lz + 0.8f, 0.78f, 0.9f, 0.95f, white)
    lbox(lx - 1.9f, 0.95f, lz + 1.25f, 0.82f, 0.55f, 0.28f, white, collide = false)
    lbox(lx + 1.9f, 0.58f, lz + 0.8f, 1.25f, 1.15f, 0.85f, white)
    lbox(lx + 1.9f, 1.85f, lz + 1.30f, 1.05f, 1.15f, 0.10f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
    lbox(lx, 0.06f, lz - 0.9f, 3.6f, 0.05f, 1.4f, teal, collide = false)
  }

  private fun atm(lx: Float, lz: Float) {
    lbox(lx, 0.95f, lz, 0.95f, 1.9f, 0.65f, metal, MaterialKind.CAR_METALLIC)
    lbox(lx, 1.42f, lz - 0.36f, 0.68f, 0.62f, 0.07f, teal, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.8f)
    lbox(lx, 0.82f, lz - 0.36f, 0.55f, 0.16f, 0.07f, dark, collide = false)
    lbox(lx + 0.34f, 1.05f, lz - 0.36f, 0.10f, 0.30f, 0.07f, green, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.8f)
  }

  private fun fridge(lx: Float, lz: Float, alongLocalX: Boolean) {
    val slx = if (alongLocalX) 3.2f else 0.85f
    val slz = if (alongLocalX) 0.85f else 3.2f
    lbox(lx, 1.15f, lz, slx, 2.3f, slz, white, MaterialKind.CAR_METALLIC)
    if (alongLocalX) {
      lbox(lx, 1.25f, lz - 0.46f, 2.9f, 1.9f, 0.08f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
      for (i in -2..2) {
        lbox(lx + i * 0.55f, 1.05f, lz - 0.52f, 0.34f, 1.15f, 0.08f, goodsColors[(i + 5) % goodsColors.size], collide = false)
      }
    } else {
      val inward = if (lx < 0f) 0.46f else -0.46f
      lbox(lx + inward, 1.25f, lz, 0.08f, 1.9f, 2.9f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
      for (i in -2..2) {
        lbox(lx + inward * 1.12f, 1.05f, lz + i * 0.55f, 0.08f, 1.15f, 0.34f, goodsColors[(i + 5) % goodsColors.size], collide = false)
      }
    }
  }

  private fun displayCase(lx: Float, lz: Float, len: Float, goods: FloatArray) {
    lbox(lx, 0.55f, lz, len, 1.1f, 1.05f, cream)
    lbox(lx, 1.28f, lz, len, 0.55f, 1.0f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
    var gx = lx - len / 2f + 0.55f
    while (gx < lx + len / 2f - 0.3f) {
      lbox(gx, 1.18f, lz, 0.62f, 0.34f, 0.62f, goods, collide = false)
      gx += 0.95f
    }
  }

  private fun fuelPump(lx: Float, lz: Float) {
    lbox(lx, 0.75f, lz, 0.85f, 1.5f, 0.60f, white)
    lbox(lx, 1.18f, lz - 0.34f, 0.58f, 0.48f, 0.07f, dark, collide = false)
    lbox(lx, 1.18f, lz - 0.39f, 0.46f, 0.34f, 0.04f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.75f)
    lbox(lx, 1.68f, lz, 0.95f, 0.32f, 0.68f, accent, collide = false)
    lbox(lx + 0.52f, 0.85f, lz, 0.16f, 0.95f, 0.16f, dark, collide = false)
  }

  private fun tireStack(lx: Float, lz: Float) {
    for (i in 0..2) {
      lbox(lx, 0.28f + i * 0.52f, lz, 0.95f, 0.48f, 0.95f, dark, collide = i == 0)
      lbox(lx, 0.28f + i * 0.52f, lz, 0.45f, 0.50f, 0.45f, metal, MaterialKind.CAR_METALLIC, collide = false)
    }
  }

  /** Carro de vitrine (modelo .rgm + rodas) sobre plataforma, frente para a porta. */
  private fun displayCar(lx: Float, lz: Float, specKey: String, platformY: Float = 0.22f) {
    val spec = CarModelCatalog.specs[specKey] ?: return
    lbox(lx, platformY / 2f, lz, 3.1f, platformY, 5.6f, floorDark, MaterialKind.PLAZA_TILE, collide = false)
    lbox(lx, platformY + 0.04f, lz, 3.3f, 0.08f, 5.8f, accent, collide = false)
    val (x, z) = lw(lx, lz)
    w.addPlacement(
      ModelPlacement(spec.bodyModel, x, z, yawDeg = doorYaw(), chunk = chunk, collide = true, y = platformY + spec.groundClearance),
    )
    for (sx in listOf(1f, -1f)) {
      for (front in listOf(true, false)) {
        val wheelLx = lx + sx * spec.wheelX
        val wheelLz = lz - (if (front) spec.wheelFrontZ else spec.wheelBackZ)
        val (wx, wz) = lw(wheelLx, wheelLz)
        val wheelModel = if (sx > 0f) spec.wheelLeftModel else spec.wheelRightModel
        w.addPlacement(
          ModelPlacement(wheelModel, wx, wz, yawDeg = doorYaw(), chunk = chunk, collide = false, y = platformY + spec.wheelY),
        )
      }
    }
    // plaquinha de preco ao lado
    lbox(lx + 1.85f, 0.55f, lz - 1.6f, 0.14f, 1.1f, 0.14f, dark, collide = false)
    lbox(lx + 1.85f, 1.25f, lz - 1.6f, 0.85f, 0.55f, 0.10f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.6f)
  }

  // ================= interiores por tipo =================

  private fun furnish(kind: String) {
    val hw = localW / 2f
    val hd = localD / 2f
    // tapete central (sem colisor) em todos os interiores
    lbox(0f, 0.13f, -0.6f, minOf(localW - 3f, 8f), 0.05f, minOf(localD - 4f, 6f), accent, collide = false)
    when (kind) {
      "clothes" -> {
        serviceCounter()
        clothesRack(-hw + 1.0f, -0.6f, false, 6.5f, 1)
        clothesRack(hw - 1.0f, -0.6f, false, 6.5f, 4)
        clothesRack(-localW / 4f, -hd + 2.6f, true, 4.6f, 2)
        mannequin(localW / 4f - 1.2f, -hd + 2.4f, pink)
        mannequin(localW / 4f + 1.2f, -hd + 2.4f, gold)
        // provador com espelho no canto
        lbox(hw - 2.1f, 1.35f, hd - 3.6f, 0.18f, 2.7f, 2.6f, cream)
        lbox(hw - 1.05f, 1.55f, hd - 2.35f, 1.9f, 2.5f, 0.14f, glass, MaterialKind.GLASS_STOREFRONT, collide = false)
        lbox(hw - 1.05f, 2.95f, hd - 2.35f, 1.9f, 0.35f, 0.16f, pink, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.7f)
        waitingRow(-localW / 4f, hd - 3.4f, 3, pink)
        plantIndoor(-hw + 1.1f, -hd + 1.1f)
      }
      "bank" -> {
        serviceCounter(len = minOf(8f, localW - 5f), color = floatArrayOf(0.20f, 0.30f, 0.42f))
        // cofre na parede do fundo
        lbox(-hw + 2.2f, 1.55f, hd - 0.55f, 2.6f, 3.1f, 0.55f, metal, MaterialKind.CAR_METALLIC)
        lbox(-hw + 2.2f, 1.55f, hd - 0.90f, 1.7f, 2.2f, 0.18f, dark, collide = false)
        lbox(-hw + 2.2f, 1.55f, hd - 1.02f, 0.55f, 0.55f, 0.12f, gold, MaterialKind.CAR_METALLIC, collide = false)
        atm(hw - 1.1f, hd - 1.2f)
        atm(hw - 2.6f, hd - 1.2f)
        desk(-localW / 4f, -0.8f)
        desk(localW / 4f, -0.8f)
        waitingRow(-localW / 4f, -hd + 2.2f, 4, blue)
        waitingRow(localW / 4f, -hd + 2.2f, 4, blue)
        // postes da fila
        for (qx in listOf(-2.2f, 0f, 2.2f)) {
          lbox(qx, 0.5f, hd - 4.3f, 0.14f, 1.0f, 0.14f, metal, collide = false)
          lbox(qx, 0.95f, hd - 4.3f, 0.30f, 0.16f, 0.16f, gold, collide = false)
        }
        plantIndoor(-hw + 1.1f, -hd + 1.1f)
        plantIndoor(hw - 1.1f, -hd + 1.1f)
      }
      "pharmacy" -> {
        serviceCounter(color = white)
        // cruz verde emissiva atras do balcao
        lbox(0f, 3.15f, hd - 0.30f, 0.42f, 1.35f, 0.14f, green, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.95f)
        lbox(0f, 3.15f, hd - 0.30f, 1.35f, 0.42f, 0.14f, green, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.95f)
        shelf(-hw + 0.85f, -0.6f, false, 6.5f, white, 2)
        shelf(hw - 0.85f, -0.6f, false, 6.5f, white, 5)
        shelf(-localW / 4f, 0.1f, true, 4.4f, white, 0)
        fridge(localW / 4f, hd - 3.9f, true)
        waitingRow(0f, -hd + 2.0f, 4, green)
        // maca de atendimento
        lbox(-localW / 4f, 0.72f, hd - 3.9f, 2.6f, 0.35f, 1.05f, teal)
        lbox(-localW / 4f - 0.9f, 0.98f, hd - 3.9f, 0.65f, 0.22f, 0.85f, white, collide = false)
        plantIndoor(hw - 1.1f, -hd + 1.1f)
      }
      "hotel" -> {
        serviceCounter(len = minOf(8f, localW - 5f), color = floatArrayOf(0.32f, 0.20f, 0.34f))
        // quadro de chaves + relogio atras da recepcao
        lbox(-localW / 4f, 2.7f, hd - 0.30f, 3.2f, 1.5f, 0.14f, woodDark, collide = false)
        for (i in 0..3) {
          lbox(-localW / 4f - 1.2f + i * 0.8f, 2.7f, hd - 0.42f, 0.34f, 0.55f, 0.08f, gold, collide = false)
        }
        lbox(localW / 4f, 3.1f, hd - 0.30f, 0.95f, 0.95f, 0.14f, white, collide = false)
        sofa(-localW / 4f, -1.2f, true, 1f, purple)
        tvUnit(-localW / 4f, -hd + 0.85f, true, 1f)
        tableSet(localW / 4f, -1.2f)
        // portas dos quartos nas laterais + elevador visual
        for (sgn in listOf(-1f, 1f)) {
          lbox(sgn * (hw - 0.30f), 1.45f, 1.8f, 0.16f, 2.9f, 1.7f, woodDark, MaterialKind.WOOD_BARK, collide = false)
          lbox(sgn * (hw - 0.42f), 1.35f, 1.8f, 0.10f, 2.6f, 1.35f, woodLight, MaterialKind.WOOD_BARK, collide = false)
        }
        lbox(hw - 0.55f, 1.7f, -hd + 2.2f, 0.55f, 3.4f, 2.4f, metal, MaterialKind.CAR_METALLIC)
        lbox(hw - 0.90f, 1.45f, -hd + 1.65f, 0.10f, 2.7f, 1.0f, floatArrayOf(0.72f, 0.75f, 0.80f), MaterialKind.CAR_METALLIC, collide = false)
        lbox(hw - 0.90f, 1.45f, -hd + 2.75f, 0.10f, 2.7f, 1.0f, floatArrayOf(0.66f, 0.69f, 0.75f), MaterialKind.CAR_METALLIC, collide = false)
        // carrinho de malas
        lbox(-hw + 1.4f, 0.55f, -hd + 2.0f, 1.15f, 0.14f, 0.75f, gold, MaterialKind.CAR_METALLIC, collide = false)
        lbox(-hw + 1.4f, 1.05f, -hd + 2.0f, 0.95f, 0.85f, 0.60f, red, collide = false)
        plantIndoor(-hw + 1.1f, hd - 3.6f)
        plantIndoor(hw - 1.1f, hd - 3.6f)
      }
      "market" -> {
        serviceCounter(len = minOf(8f, localW - 5f), color = floatArrayOf(0.22f, 0.36f, 0.45f))
        shelf(-hw + 0.85f, -0.4f, false, 7f, woodLight, 1)
        shelf(hw - 0.85f, -0.4f, false, 7f, woodLight, 3)
        shelf(-localW / 4f, 0.6f, true, 4.6f, woodLight, 6)
        shelf(localW / 4f, 0.6f, true, 4.6f, woodLight, 4)
        fridge(0f, hd - 3.9f, true)
        // caixas de feira na entrada
        for (i in -1..1) {
          lbox(i * 2.4f, 0.42f, -hd + 2.1f, 1.7f, 0.75f, 1.15f, woodDark, MaterialKind.WOOD_BARK)
          lbox(i * 2.4f, 0.92f, -hd + 2.1f, 1.5f, 0.30f, 0.95f, goodsColors[(i + 4) % goodsColors.size], collide = false)
        }
      }
      "bakery" -> {
        serviceCounter(color = floatArrayOf(0.52f, 0.34f, 0.20f))
        displayCase(-localW / 4f, hd - 4.1f, 4.6f, floatArrayOf(0.92f, 0.72f, 0.42f))
        shelf(hw - 0.85f, -0.4f, false, 6.5f, woodLight, 7)
        shelf(-hw + 0.85f, 1.2f, false, 4.5f, woodLight, 2)
        // forno ao fundo
        lbox(localW / 4f, 1.05f, hd - 1.0f, 2.6f, 2.1f, 1.1f, metal, MaterialKind.CAR_METALLIC)
        lbox(localW / 4f, 1.15f, hd - 1.60f, 2.0f, 1.15f, 0.10f, orange, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.75f)
        tableSet(-localW / 4f, -hd + 3.2f)
        tableSet(localW / 4f, -hd + 3.2f)
        fridge(-hw + 1.6f, -hd + 1.2f, true)
      }
      "police" -> {
        serviceCounter(len = minOf(8f, localW - 5f), color = floatArrayOf(0.18f, 0.24f, 0.44f))
        // brasao / painel atras
        lbox(0f, 3.2f, hd - 0.30f, 1.5f, 1.1f, 0.14f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.55f)
        desk(-localW / 4f, -0.6f)
        desk(localW / 4f, -0.6f)
        waitingRow(0f, -hd + 2.1f, 5, blue)
        // cela com grades no canto
        val cellX = -hw + 2.3f
        val cellZ = hd - 4.6f
        lbox(cellX, 0.45f, cellZ + 1.2f, 3.4f, 0.55f, 1.0f, metal, MaterialKind.CAR_METALLIC)
        for (i in 0..6) {
          lbox(cellX - 1.8f + i * 0.6f, 1.55f, cellZ - 1.3f, 0.10f, 3.1f, 0.10f, dark, collide = false)
        }
        lbox(cellX, 3.05f, cellZ - 1.3f, 3.9f, 0.18f, 0.16f, dark, collide = false)
        lbox(cellX + 1.95f, 1.55f, cellZ, 0.14f, 3.1f, 2.7f, dark, collide = false)
        // quadro de procurados
        lbox(hw - 0.32f, 2.5f, 0.8f, 0.14f, 1.7f, 3.4f, cream, collide = false)
        for (i in 0..2) {
          lbox(hw - 0.44f, 2.5f, -0.1f + i * 0.95f, 0.07f, 1.15f, 0.72f, white, collide = false)
        }
        plantIndoor(hw - 1.1f, -hd + 1.1f)
      }
      "university" -> {
        serviceCounter(lx = -localW / 3f, len = 6f, color = floatArrayOf(0.24f, 0.34f, 0.30f))
        // lousa grande no fundo
        lbox(localW / 6f, 2.6f, hd - 0.32f, 11f, 2.2f, 0.16f, floatArrayOf(0.14f, 0.30f, 0.24f), collide = false)
        lbox(localW / 6f, 2.6f, hd - 0.44f, 10.2f, 1.7f, 0.06f, floatArrayOf(0.20f, 0.42f, 0.34f), MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.35f)
        // fileiras de carteiras
        for (row in 0..1) {
          for (col in -2..2) {
            if (col == 0 && row == 0) continue
            desk(col * 4.4f + 1.5f, -2.0f + row * 2.8f)
          }
        }
        shelf(-hw + 0.85f, -1.0f, false, 5.5f, woodDark, 3)
        shelf(hw - 0.85f, -1.0f, false, 5.5f, woodDark, 6)
        waitingRow(-localW / 3f, -hd + 2.0f, 4, green)
        plantIndoor(hw - 1.1f, -hd + 1.1f)
        plantIndoor(-hw + 1.1f, hd - 3.4f)
      }
      "fuel" -> {
        serviceCounter(len = minOf(7f, localW - 5f), color = floatArrayOf(0.55f, 0.20f, 0.16f))
        shelf(-hw + 0.85f, -0.4f, false, 6.5f, woodLight, 0)
        fridge(hw - 1.7f, 0.8f, false)
        displayCase(localW / 4f, hd - 4.1f, 4.2f, orange)
        waitingRow(-localW / 4f, -hd + 2.0f, 3, orange)
        // pilha de pneus e galoes no canto
        tireStack(-hw + 1.5f, hd - 3.8f)
        lbox(hw - 1.3f, 0.45f, -hd + 1.4f, 0.75f, 0.9f, 0.55f, red)
        lbox(hw - 2.3f, 0.45f, -hd + 1.4f, 0.75f, 0.9f, 0.55f, gold)
      }
      "repair" -> {
        serviceCounter(lx = localW / 4f, len = 5.5f, color = floatArrayOf(0.30f, 0.32f, 0.38f))
        // elevador automotivo com carro suspenso
        val liftX = -localW / 4f
        for (sgn in listOf(-1f, 1f)) {
          lbox(liftX + sgn * 1.55f, 1.9f, 0.4f, 0.38f, 3.8f, 0.38f, blue, MaterialKind.CAR_METALLIC)
          lbox(liftX + sgn * 0.8f, 0.95f, 0.4f, 1.6f, 0.16f, 0.35f, metal, collide = false)
        }
        displayCar(liftX, 0.4f, "sedan", platformY = 1.05f)
        // bancada de ferramentas e armarios
        lbox(hw - 0.95f, 0.95f, -1.2f, 0.85f, 1.9f, 5.2f, red, MaterialKind.CAR_METALLIC)
        for (i in 0..3) {
          lbox(hw - 1.42f, 0.55f + i * 0.45f, -1.2f, 0.08f, 0.30f, 4.6f, dark, collide = false)
        }
        shelf(-hw + 0.85f, -hd + 3.4f, false, 4.2f, metal, 4)
        tireStack(hw - 1.6f, hd - 3.8f)
        tireStack(-hw + 1.5f, hd - 3.8f)
        waitingRow(localW / 4f, -hd + 2.0f, 3, metal)
      }
      "fuel_repair" -> {
        // posto + oficina combinados (Redland): balcao deslocado, lift ao lado
        serviceCounter(lx = 3.1f, len = 5f, color = floatArrayOf(0.55f, 0.20f, 0.16f))
        val liftX = -3.4f
        for (sgn in listOf(-1f, 1f)) {
          lbox(liftX + sgn * 1.55f, 1.9f, -0.6f, 0.38f, 3.8f, 0.38f, blue, MaterialKind.CAR_METALLIC)
          lbox(liftX + sgn * 0.8f, 0.95f, -0.6f, 1.6f, 0.16f, 0.35f, metal, collide = false)
        }
        displayCar(liftX, -0.6f, "hatchback-sports", platformY = 1.05f)
        fridge(hw - 1.0f, -3.1f, false)
        shelf(hw - 0.85f, 0.2f, false, 3.4f, woodLight, 5)
        tireStack(-hw + 1.4f, hd - 3.6f)
        waitingRow(2.2f, -hd + 1.9f, 3, orange)
      }
      "dealership" -> {
        // showroom: plataformas com carros, mesa do vendedor, lounge
        displayCar(-10.5f, 1.8f, "hatchback-sports")
        displayCar(-3.6f, 1.8f, "sedan-sports")
        displayCar(3.6f, 1.8f, "suv-luxury")
        displayCar(10.5f, 1.8f, "race-future")
        counter(0f, hd - 2.6f, 7f, dark)
        clerkLx = 0f
        clerkLz = hd - 1.45f
        lbox(0f, 3.6f, hd - 0.32f, 12f, 1.5f, 0.16f, dark, collide = false)
        lbox(0f, 3.6f, hd - 0.46f, 10.5f, 0.55f, 0.08f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.9f)
        sofa(-10.5f, -hd + 2.6f, true, 1f, dark)
        sofa(10.5f, -hd + 2.6f, true, 1f, dark)
        desk(-5.5f, hd - 2.8f)
        desk(5.5f, hd - 2.8f)
        plantIndoor(-hw + 1.2f, -hd + 1.2f)
        plantIndoor(hw - 1.2f, -hd + 1.2f)
        // floreira central do corredor (tambem evita entrega de carro
        // comprado nascer no meio do showroom)
        planter(0f, -1.0f)
        // faixa luminosa no piso do showroom
        lbox(0f, 0.14f, -1.8f, localW - 3f, 0.05f, 0.35f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.8f)
      }
      else -> {
        serviceCounter()
        shelf(-hw + 0.85f, -0.4f, false, 6f, woodLight, 1)
        shelf(hw - 0.85f, -0.4f, false, 6f, woodLight, 4)
        waitingRow(0f, -hd + 2.0f, 4, teal)
      }
    }
  }

  // ================= registro de lojas e casas =================

  private fun registerShop(
    id: String, name: String, subtitle: String, category: ShopCategory,
    clerkName: String, greeting: String,
    centerX: Float, centerZ: Float, worldW: Float, worldD: Float,
    doorSide: String, kind: String, accentColor: FloatArray,
    chunkName: String, topModel: String? = null, h: Float = 4.6f,
    wallColor: FloatArray = wallWarm, floorColor: FloatArray = floorTile,
    glassFront: Boolean = true, crosswalk: Boolean = true,
    bench: Boolean = true, signTotem: Boolean = true,
    items: List<ShopItem>,
  ) {
    begin(centerX, centerZ, worldW, worldD, doorSide, h, chunkName, accentColor)
    val doorWidth = if (kind == "dealership") 5.2f else 3.4f
    room(floorColor, wallColor, doorWidth)
    facade(doorWidth, topModel, glassFront)
    furnish(kind)
    outdoor(crosswalk, bench, signTotem)
    val (doorX, doorZ) = lw(0f, -localD / 2f)
    val (clerkX, clerkZ) = lw(clerkLx, clerkLz)
    w.shops += ShopDefinition(
      id = id,
      name = name,
      subtitle = subtitle,
      category = category,
      clerkName = clerkName,
      clerkGreeting = greeting,
      doorPosition = Vec3(doorX, 0f, doorZ),
      clerkPosition = Vec3(clerkX, 0f, clerkZ),
      interiorBounds = AABB(
        centerX - worldW / 2f, 0f, centerZ - worldD / 2f,
        centerX + worldW / 2f, h + 1f, centerZ + worldD / 2f,
      ),
      items = items,
    )
  }

  private fun registerHouse(
    id: String, name: String, city: String, price: Int,
    centerX: Float, centerZ: Float, worldW: Float, worldD: Float,
    doorSide: String, accentColor: FloatArray, chunkName: String,
    topModel: String, garageTangentSign: Float, h: Float = 4.4f,
    garageFrontLx: Float? = null,
  ) {
    begin(centerX, centerZ, worldW, worldD, doorSide, h, chunkName, accentColor)
    val hw = localW / 2f
    val hd = localD / 2f
    room(floorWood, wallWarm, 2.6f)
    facade(2.6f, topModel, glassFront = false)
    // varanda
    lbox(0f, 0.10f, -hd - 1.1f, 5.6f, 0.16f, 2.4f, floorTile, MaterialKind.PLAZA_TILE, collide = false)
    lbox(-2.6f, 1.55f, -hd - 2.1f, 0.22f, 3.1f, 0.22f, woodDark, MaterialKind.WOOD_BARK)
    lbox(2.6f, 1.55f, -hd - 2.1f, 0.22f, 3.1f, 0.22f, woodDark, MaterialKind.WOOD_BARK)
    lbox(0f, 3.18f, -hd - 1.15f, 6.0f, 0.20f, 2.7f, accent, collide = false)
    // porta aberta encostada por dentro
    lbox(1.75f, 1.35f, -hd + 0.55f, 1.25f, 2.7f, 0.14f, woodDark, MaterialKind.WOOD_BARK, collide = false)
    lbox(1.25f, 1.35f, -hd + 0.68f, 0.14f, 0.14f, 0.14f, gold, collide = false)

    // ---- interior mobiliado (visita liberada; dormir e da simulacao) ----
    val bedLx = -hw + 2.5f
    val bedLz = hd - 2.3f
    bed(bedLx, bedLz, accent)
    // guarda-roupa ao lado da cama
    lbox(bedLx + 2.6f, 1.2f, hd - 0.75f, 2.4f, 2.4f, 0.95f, woodLight, MaterialKind.WOOD_BARK)
    lbox(bedLx + 2.6f, 1.2f, hd - 1.28f, 0.08f, 2.1f, 0.08f, woodDark, collide = false)
    // divisoria do quarto com passagem
    lbox(-hw + 5.6f, 1.35f, hd - 2.6f, 0.22f, 2.7f, 4.4f, cream)
    // banheiro no canto oposto do fundo
    bathroom(hw - 2.6f, hd - 2.3f)
    lbox(hw - 5.6f, 1.35f, hd - 2.6f, 0.22f, 2.7f, 4.4f, cream)
    // cozinha na lateral
    kitchen(hw - 1.15f, -0.9f, false)
    // sala: sofa, TV, tapete, mesa de centro
    lbox(-localW / 4f, 0.13f, -hd + 3.4f, 5.6f, 0.05f, 4.2f, accent, collide = false)
    sofa(-localW / 4f, -hd + 4.6f, true, 1f, floatArrayOf(0.30f, 0.34f, 0.48f))
    tvUnit(-localW / 4f, -hd + 0.85f, true, 1f)
    lbox(-localW / 4f, 0.42f, -hd + 2.9f, 1.9f, 0.12f, 0.95f, woodDark, MaterialKind.WOOD_BARK)
    // mesa de jantar
    tableSet(localW / 4f, -hd + 3.6f)
    plantIndoor(-hw + 1.1f, -hd + 1.1f)
    plantIndoor(hw - 1.1f, -hd + 1.1f)

    // ---- quintal da frente: gramado, caminho, cerca viva, placa, caixa de correio ----
    lbox(0f, 0.04f, -hd - 1.3f, localW + 5f, 0.07f, 2.7f, floatArrayOf(0.34f, 0.54f, 0.32f), MaterialKind.GRASS_FOLIAGE, collide = false)
    lbox(0f, 0.08f, -hd - 1.4f, 2.4f, 0.08f, 2.9f, floorTile, MaterialKind.PLAZA_TILE, collide = false)
    for (sgn in listOf(-1f, 1f)) {
      val hedgeLen = localW / 2f - 2.6f
      val garageSide = garageFrontLx != null && ((garageFrontLx > 0f) == (sgn > 0f))
      if (hedgeLen > 1f && !garageSide) {
        lbox(sgn * (1.9f + hedgeLen / 2f), 0.45f, -hd - 2.55f, hedgeLen, 0.9f, 0.55f, leaf, MaterialKind.GRASS_FOLIAGE)
      }
    }
    if (garageFrontLx == null || garageFrontLx > 0f) planter(-2.9f, -hd - 1.0f)
    if (garageFrontLx == null || garageFrontLx < 0f) planter(2.9f, -hd - 1.0f)
    if (garageFrontLx == null) benchOutdoor(-localW * 0.33f, -hd - 1.7f)
    lampPost(if (garageFrontLx != null && garageFrontLx > 0f) -localW * 0.47f else localW * 0.47f, -hd - 1.8f)
    // caixa de correio
    lbox(2.1f, 0.55f, -hd - 2.3f, 0.16f, 1.1f, 0.16f, woodDark, collide = false)
    lbox(2.1f, 1.28f, -hd - 2.3f, 0.62f, 0.42f, 0.85f, accent, collide = false)
    // placa de venda
    val signLx = 4.1f
    val signLz = -hd - 1.9f
    lbox(signLx, 0.85f, signLz, 0.18f, 1.7f, 0.18f, woodDark, MaterialKind.WOOD_BARK)
    lbox(signLx, 1.95f, signLz, 2.1f, 1.05f, 0.16f, white, collide = false)
    lbox(signLx, 2.22f, signLz - 0.12f, 1.8f, 0.38f, 0.08f, red, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.65f)
    lbox(signLx, 1.72f, signLz - 0.12f, 1.45f, 0.30f, 0.08f, dark, collide = false)
    // garagem: coberta ao lado da casa, ou vaga frontal marcada nas
    // casas perimetrais (sem quintal lateral entre as ruas do quarteirao)
    val garageLx: Float
    val garageLz: Float
    if (garageFrontLx != null) {
      garageLx = garageFrontLx
      garageLz = -hd - 1.55f
      lbox(garageLx, 0.06f, garageLz - 1.5f, 5.6f, 0.03f, 0.16f, white, collide = false)
      lbox(garageLx, 0.06f, garageLz + 1.5f, 5.6f, 0.03f, 0.16f, white, collide = false)
      lbox(garageLx - 2.8f, 0.06f, garageLz, 0.16f, 0.03f, 3.1f, white, collide = false)
      lbox(garageLx + 2.8f, 0.06f, garageLz, 0.16f, 0.03f, 3.1f, white, collide = false)
      lbox(garageLx, 0.06f, garageLz, 1.4f, 0.03f, 0.5f, accent, collide = false)
    } else {
      garageLx = garageTangentSign * (hw + 2.55f)
      garageLz = -hd + 2.9f
      parkingLines(garageLx, garageLz)
      for (px in listOf(-1.55f, 1.55f)) {
        for (pz in listOf(-2.7f, 2.7f)) {
          lbox(garageLx + px, 1.3f, garageLz + pz, 0.22f, 2.6f, 0.22f, woodDark, MaterialKind.WOOD_BARK)
        }
      }
      lbox(garageLx, 2.72f, garageLz, 3.7f, 0.20f, 6.2f, accent, collide = false)
      lbox(garageLx, 2.45f, garageLz - 3.05f, 3.7f, 0.42f, 0.16f, dark, collide = false)
    }

    // ---- registro + pontos de interacao ----
    val (doorX, doorZ) = lw(0f, -hd)
    val (bedX, bedZ) = lw(bedLx, bedLz)
    val (garageX, garageZ) = lw(garageLx, garageLz)
    val (signX, signZ) = lw(signLx, signLz)
    val (bedSideX, bedSideZ) = lw(bedLx + 2.1f, bedLz - 0.6f)
    w.houses += HouseDef(id, name, city, price, Vec3(doorX, 0f, doorZ), Vec3(bedX, 0f, bedZ), Vec3(garageX, 0f, garageZ))
    w.interactPoints += InteractPoint(
      "placa_$id", "CASA A VENDA • R$ $price", InteractKind.HOUSE_SIGN, Vec3(signX, 0f, signZ), 2.7f, id,
    )
    w.interactPoints += InteractPoint(
      "porta_$id", "ENTRAR / VISITAR", InteractKind.DOOR, Vec3(doorX, 0f, doorZ), 2.3f, id,
    )
    w.interactPoints += InteractPoint(
      "cama_$id", "DORMIR / SALVAR", InteractKind.SLEEP_BED, Vec3(bedSideX, 0f, bedSideZ), 2.8f, id,
    )
    w.interactPoints += InteractPoint(
      "garagem_$id", "GARAGEM", InteractKind.GARAGE, Vec3(garageX, 0f, garageZ), 3.4f, id,
    )
  }

  // ================= itens de loja =================

  private fun outfitItems(prefix: String, ids: List<String>): List<ShopItem> =
    OutfitCatalog.all.filter { it.id in ids }.map { outfit ->
      ShopItem(
        id = "${prefix}_roupa_${outfit.id}",
        name = outfit.name,
        description = "Troca seu visual na hora. Prove no espelho do provador!",
        price = outfit.price,
        hungerRestore = 0f,
        action = ShopAction.CLOTHES,
        targetId = outfit.id,
      )
    }

  private fun weaponSkinItems(prefix: String): List<ShopItem> =
    WeaponSkinCatalog.all.filter { it.price > 0 }.map { skin ->
      ShopItem(
        id = "${prefix}_skin_${skin.id}",
        name = "Skin de Arma: ${skin.name}",
        description = "Pintura especial para sua arma equipada.",
        price = skin.price,
        hungerRestore = 0f,
        action = ShopAction.WEAPON_SKIN,
        targetId = skin.id,
      )
    }

  private fun carItems(): List<ShopItem> =
    CarCatalog.all.map { car ->
      ShopItem(
        id = "redmotors_carro_${car.id}",
        name = car.name,
        description = "Top speed ${car.topSpeedKmh} km/h" + (if (car.luxury) " • linha luxo, nitro de fabrica." else " • esportivo de entrada."),
        price = car.price,
        hungerRestore = 0f,
        action = ShopAction.CAR,
        targetId = car.id,
      )
    }

  private fun bankItems(prefix: String): List<ShopItem> = listOf(
    ShopItem("${prefix}_dep_500", "Depositar R$ 500", "Guarda seu dinheiro no banco. Saldo guardado rende juros ao dormir.", 0, 0f, action = ShopAction.BANK_DEPOSIT, amount = 500),
    ShopItem("${prefix}_dep_2000", "Depositar R$ 2.000", "Deposito maior, mesmo rendimento ao dormir.", 0, 0f, action = ShopAction.BANK_DEPOSIT, amount = 2000),
    ShopItem("${prefix}_dep_10000", "Depositar R$ 10.000", "Para quem esta juntando para casa ou carro de luxo.", 0, 0f, action = ShopAction.BANK_DEPOSIT, amount = 10000),
    ShopItem("${prefix}_saq_500", "Sacar R$ 500", "Dinheiro vivo na mao, sem taxa.", 0, 0f, action = ShopAction.BANK_WITHDRAW, amount = 500),
    ShopItem("${prefix}_saq_2000", "Sacar R$ 2.000", "Saque medio no balcao ou no caixa eletronico.", 0, 0f, action = ShopAction.BANK_WITHDRAW, amount = 2000),
    ShopItem("${prefix}_saq_10000", "Sacar R$ 10.000", "Saque grande para compras importantes.", 0, 0f, action = ShopAction.BANK_WITHDRAW, amount = 10000),
  )

  private fun healItems(prefix: String, premium: Boolean): List<ShopItem> {
    val base = listOf(
      ShopItem("${prefix}_curativo", "Curativo Rapido", "Fecha o machucado e recupera um pouco de vida.", 40, 0f, healthRestore = 35f, action = ShopAction.HEAL, amount = 35),
      ShopItem("${prefix}_vitamina", "Vitamina + Isotonico", "Energia e disposicao para continuar o dia.", 25, 12f, healthRestore = 15f, isDrink = true, action = ShopAction.HEAL, amount = 15),
      ShopItem("${prefix}_consulta", "Consulta + Medicamento", "Atendimento completo na salinha ao lado.", 90, 0f, healthRestore = 70f, action = ShopAction.HEAL, amount = 70),
    )
    return if (premium) {
      base + ShopItem("${prefix}_kit", "Kit Medico Completo", "Recupera a vida inteira, sem deixar sequela.", 160, 0f, healthRestore = 100f, action = ShopAction.HEAL, amount = 100)
    } else {
      base
    }
  }

  private fun fuelItems(prefix: String): List<ShopItem> = listOf(
    ShopItem("${prefix}_tanque_cheio", "Tanque Cheio", "Completa o combustivel do seu carro.", 180, 0f, action = ShopAction.FUEL, amount = 100),
    ShopItem("${prefix}_meio_tanque", "Meio Tanque", "Abastece metade do tanque.", 100, 0f, action = ShopAction.FUEL, amount = 50),
    ShopItem("${prefix}_galao", "Galao de Emergencia", "Um pouco de combustivel para nao ficar a pe.", 60, 0f, action = ShopAction.FUEL, amount = 25),
  )

  private fun repairItems(prefix: String): List<ShopItem> = listOf(
    ShopItem("${prefix}_reparo_total", "Reparo Completo", "Funilaria, motor e pintura: carro como novo.", 300, 0f, action = ShopAction.REPAIR, amount = 100),
    ShopItem("${prefix}_funilaria", "Funilaria e Pintura", "Tira amassados e riscos da lataria.", 150, 0f, action = ShopAction.REPAIR, amount = 55),
    ShopItem("${prefix}_revisao", "Revisao Rapida", "Oleo, freios e alinhamento.", 80, 0f, action = ShopAction.REPAIR, amount = 25),
  )

  private fun fineItems(prefix: String): List<ShopItem> = listOf(
    ShopItem("${prefix}_multa_leve", "Pagar Multa Leve", "Regulariza infracoes leves e limpa seu nome.", 150, 0f, action = ShopAction.FINE, amount = 150),
    ShopItem("${prefix}_multa_grave", "Pagar Multa Grave", "Infracoes graves, direcao perigosa e afins.", 400, 0f, action = ShopAction.FINE, amount = 400),
    ShopItem("${prefix}_documentos", "Regularizar Documentos", "Segunda via e taxas do cartorio da delegacia.", 80, 0f, action = ShopAction.FINE, amount = 80),
  )

  private fun hotelItems(prefix: String, suitePrice: Int): List<ShopItem> = listOf(
    ShopItem("${prefix}_diaria", "Diaria Quarto Standard", "Dorme, recupera vida e salva o progresso.", 150, 10f, healthRestore = 60f, action = ShopAction.HOTEL_SLEEP),
    ShopItem("${prefix}_suite", "Suite Luxo com Cafe", "Cama king, cafe da manha e descanso total.", suitePrice, 35f, healthRestore = 100f, action = ShopAction.HOTEL_SLEEP),
  )

  private fun courseItems(): List<ShopItem> = listOf(
    ShopItem("curso_nivel_1", "Curso Nivel 1 • Fundamentos", "Primeiro passo: aumenta sua habilidade.", 500, 0f, action = ShopAction.COURSE, targetId = "curso_1", amount = 1),
    ShopItem("curso_nivel_2", "Curso Nivel 2 • Profissional", "Qualificacao para trabalhos melhores.", 1200, 0f, action = ShopAction.COURSE, targetId = "curso_2", amount = 2),
    ShopItem("curso_nivel_3", "Curso Nivel 3 • Especialista", "Topo da carreira: habilidade maxima.", 2500, 0f, action = ShopAction.COURSE, targetId = "curso_3", amount = 3),
    ShopItem("curso_cafe", "Cafe da Cantina", "Para aguentar a aula inteira.", 8, 18f, 3f, isDrink = true),
  )

  // ================= REDLAND =================
  // Plots: quarteiroes livres fora do anel da praca (avenida em +-55) e
  // faixas entre as avenidas de 80/105, longe de praca, lago, morro,
  // restaurante/RedCorp (leste), residencial (sul) e loja de armas.

  fun buildRedland() {
    registerShop(
      id = "shop_roupas_redland", name = "Loja de Roupas Estilo Red",
      subtitle = "Moda & skins • Zona Oeste", category = ShopCategory.CLOTHES,
      clerkName = "Bia (Estilista)",
      greeting = "Oi! Chegaram looks novos e skins de arma. O provador com espelho fica no canto!",
      centerX = -68f, centerZ = -43f, worldW = 14f, worldD = 14f, doorSide = "east",
      kind = "clothes", accentColor = pink, chunkName = "redland-norte",
      topModel = "kc-loja-esquina.rgm", floorColor = floorWood,
      items = outfitItems("redland", listOf("esportivo", "praia", "terno", "policial", "luxo")) + weaponSkinItems("redland"),
    )
    registerShop(
      id = "shop_banco_redland", name = "Banco RedBank",
      subtitle = "Conta, deposito e saque • Zona Oeste", category = ShopCategory.BANK,
      clerkName = "Otavio (Gerente)",
      greeting = "Bem-vindo ao RedBank. Deposite e seu saldo rende juros quando voce dorme; saque quando precisar, sem taxa.",
      centerX = -68f, centerZ = 8f, worldW = 14f, worldD = 16f, doorSide = "east",
      kind = "bank", accentColor = blue, chunkName = "redland-oeste",
      topModel = "kc-banco.rgm", wallColor = wallCool,
      items = bankItems("redbank"),
    )
    registerShop(
      id = "shop_farmacia_redland", name = "Farmacia & Clinica Vida Red",
      subtitle = "Saude 24h • Zona Leste", category = ShopCategory.HEALTH,
      clerkName = "Dra. Paula (Farmaceutica)",
      greeting = "Se machucou? Temos curativo, consulta e kit medico completo.",
      centerX = 65.5f, centerZ = 25f, worldW = 11f, worldD = 12f, doorSide = "west",
      kind = "pharmacy", accentColor = green, chunkName = "redland-leste",
      topModel = "kc-hospital.rgm", wallColor = wallCool,
      items = healItems("vida_red", premium = true),
    )
    registerShop(
      id = "shop_hotel_redland", name = "Hotel Redland",
      subtitle = "Hospedagem & descanso • Zona Sul", category = ShopCategory.HOTEL,
      clerkName = "Renata (Recepcao)",
      greeting = "Boa noite! Diaria com descanso completo e salvamento. A suite tem cafe da manha incluso.",
      centerX = -42f, centerZ = 44f, worldW = 16f, worldD = 14f, doorSide = "north",
      kind = "hotel", accentColor = purple, chunkName = "redland-sul",
      topModel = "kc-hotel.rgm", h = 5.0f, floorColor = floorWood,
      items = hotelItems("hotel_redland", suitePrice = 320),
    )
    // Posto + oficina no Posto Redland ja existente (cobertura e bombas
    // em x -65..-51, z 23..33): o predio entravel fica a oeste das bombas.
    registerShop(
      id = "shop_posto_oficina_redland", name = "Posto & Oficina Redland",
      subtitle = "Combustivel e reparo • Zona Oeste", category = ShopCategory.FUEL,
      clerkName = "Mecanico Dudu",
      greeting = "Fala, piloto! Tanque cheio nas bombas la fora e reparo completo no elevador aqui dentro.",
      centerX = -70f, centerZ = 27f, worldW = 10f, worldD = 12f, doorSide = "east",
      kind = "fuel_repair", accentColor = orange, chunkName = "redland-oeste",
      floorColor = floorDark, crosswalk = false, bench = false, signTotem = false,
      items = fuelItems("posto_redland") + repairItems("oficina_redland") + listOf(
        ShopItem("posto_redland_salgado", "Salgado da Conveniencia", "Coxinha e cafe para a estrada.", 11, 26f, 4f),
        ShopItem("posto_redland_refri", "Refrigerante Gelado", "Lata trincando da geladeira.", 8, 18f, 0f, isDrink = true),
      ),
    )
    // totem de precos do posto, na calcada leste das bombas
    begin(-70f, 27f, 10f, 12f, "east", 4.6f, "redland-oeste", orange)
    totem(9.5f, -10.5f)
    registerShop(
      id = "shop_delegacia_redland", name = "Delegacia de Redland",
      subtitle = "Multas e documentos • Zona Leste", category = ShopCategory.POLICE,
      clerkName = "Delegada Marta",
      greeting = "Multa pendente ou documento vencido? Regulariza aqui comigo e sai de ficha limpa.",
      centerX = 45f, centerZ = 30f, worldW = 12f, worldD = 12f, doorSide = "west",
      kind = "police", accentColor = blue, chunkName = "redland-leste",
      topModel = "kc-policia.rgm", wallColor = wallCool,
      items = fineItems("delegacia_redland"),
    )
    // viatura estacionada em frente a delegacia
    w.addPlacement(ModelPlacement("kay-car-police.rgm", 31f, 35.5f, yawDeg = 90f, chunk = "redland-leste"))
    registerShop(
      id = "shop_universidade_redland", name = "Universidade Redland",
      subtitle = "Cursos e qualificacao • Zona Norte", category = ShopCategory.EDUCATION,
      clerkName = "Prof. Helena (Secretaria)",
      greeting = "Matriculas abertas! Cada nivel de curso aumenta sua habilidade e libera trabalhos melhores.",
      centerX = 28f, centerZ = -128f, worldW = 28f, worldD = 10f, doorSide = "south",
      kind = "university", accentColor = green, chunkName = "redland-norte",
      topModel = "kc-universidade.rgm", h = 5.2f, floorColor = floorWood,
      items = courseItems(),
    )
    // mastro da bandeira em frente a universidade
    begin(28f, -128f, 28f, 10f, "south", 5.2f, "redland-norte", green)
    lbox(11.5f, 3.4f, -7.6f, 0.18f, 6.8f, 0.18f, metal, MaterialKind.CAR_METALLIC)
    lbox(12.7f, 6.15f, -7.6f, 2.4f, 1.25f, 0.10f, green, collide = false)
    lbox(12.7f, 6.15f, -7.72f, 1.1f, 0.62f, 0.06f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.45f)

    registerHouse(
      id = "casa_redland_sul", name = "Casa Jardim do Sul", city = "Redland", price = 45000,
      centerX = 0f, centerZ = 92f, worldW = 16f, worldD = 10f, doorSide = "north",
      accentColor = teal, chunkName = "redland-sul", topModel = "kc-casa-media.rgm",
      garageTangentSign = -1f,
    )
    registerHouse(
      id = "mansao_lago_redland", name = "Mansao Vista do Lago", city = "Redland", price = 80000,
      centerX = 93f, centerZ = -14f, worldW = 10f, worldD = 20f, doorSide = "west",
      accentColor = gold, chunkName = "redland-leste", topModel = "kc-casa-terraco.rgm",
      garageTangentSign = 1f, h = 5.0f, garageFrontLx = 4.8f,
    )
  }

  // ================= VILA AURORA (centro 430,0) =================
  // A grade interna (quarteiroes em 391/417/443/469 x -39..39) ja esta
  // ocupada; os predios funcionais ficam no perimetro norte/sul/leste,
  // de frente para as ruas de z=+-52 e x=482.

  fun buildVilaAurora() {
    registerShop(
      id = "shop_mercado_vila_aurora", name = "Mercado Aurora",
      subtitle = "Mercearia completa • Vila Aurora", category = ShopCategory.MARKET,
      clerkName = "Dona Rosa (Mercado)",
      greeting = "Entra! Tem cesta basica, fruta da feira e marmita pronta.",
      centerX = 417f, centerZ = -66f, worldW = 16f, worldD = 14f, doorSide = "south",
      kind = "market", accentColor = green, chunkName = "vila-aurora",
      topModel = "kc-mercado.rgm",
      items = listOf(
        ShopItem("mercado_aurora_cesta", "Cesta Basica da Aurora", "Arroz, feijao, farinha e cafe da roca.", 35, 80f, 16f),
        ShopItem("mercado_aurora_frutas", "Frutas da Feira", "Banana, mamao e laranja fresquinhos.", 14, 34f, 10f),
        ShopItem("mercado_aurora_marmita", "Marmita Caseira", "Comida de mae, feita hoje cedo.", 20, 58f, 12f),
        ShopItem("mercado_aurora_queijo", "Queijo Minas + Goiabada", "Classico mineiro da Vila Aurora.", 16, 36f, 8f),
        ShopItem("mercado_aurora_suco", "Suco de Caju", "Natural e gelado.", 8, 20f, 5f, isDrink = true),
      ),
    )
    registerShop(
      id = "shop_padaria_vila_aurora", name = "Padaria Pao Dourado",
      subtitle = "Paes e salgados • Vila Aurora", category = ShopCategory.RESTAURANT,
      clerkName = "Seu Antonio (Padeiro)",
      greeting = "Pao de queijo saiu do forno agora! Tem bolo, salgado e cafe passado.",
      centerX = 443f, centerZ = -66f, worldW = 16f, worldD = 14f, doorSide = "south",
      kind = "bakery", accentColor = orange, chunkName = "vila-aurora",
      topModel = "br-padaria-toldo.rgm", floorColor = floorWood,
      items = listOf(
        ShopItem("padaria_aurora_pao_queijo", "Pao de Queijo (6 un)", "Quentinho, crocante por fora e macio por dentro.", 12, 32f, 6f),
        ShopItem("padaria_aurora_bolo", "Bolo de Fuba com Goiabada", "Receita da vo do Seu Antonio.", 15, 38f, 8f),
        ShopItem("padaria_aurora_salgado", "Esfiha de Carne", "Assada na hora.", 10, 28f, 5f),
        ShopItem("padaria_aurora_cafe", "Cafe Passado + Leite", "Para acompanhar o pao de queijo.", 7, 18f, 4f, isDrink = true),
      ),
    )
    registerShop(
      id = "shop_farmacia_vila_aurora", name = "Farmacia Aurora",
      subtitle = "Remedios e curativos • Vila Aurora", category = ShopCategory.HEALTH,
      clerkName = "Juliana (Farmaceutica)",
      greeting = "Oi! Curativo, vitamina e consulta rapida e aqui mesmo.",
      centerX = 417f, centerZ = 66f, worldW = 16f, worldD = 14f, doorSide = "north",
      kind = "pharmacy", accentColor = green, chunkName = "vila-aurora",
      topModel = "kc-posto-saude.rgm", wallColor = wallCool,
      items = healItems("farmacia_aurora", premium = false),
    )
    registerShop(
      id = "shop_roupas_vila_aurora", name = "Roupas da Vila",
      subtitle = "Moda simples e barata • Vila Aurora", category = ShopCategory.CLOTHES,
      clerkName = "Camila (Vendedora)",
      greeting = "Looks leves para o calor da Vila! Experimenta no espelho do provador.",
      centerX = 443f, centerZ = 66f, worldW = 16f, worldD = 14f, doorSide = "north",
      kind = "clothes", accentColor = teal, chunkName = "vila-aurora",
      topModel = "kc-loja-simples.rgm", floorColor = floorWood,
      items = outfitItems("vila_aurora", listOf("esportivo", "praia")),
    )
    // Posto a leste, com bombas e cobertura no patio em frente (oeste)
    registerShop(
      id = "shop_posto_vila_aurora", name = "Posto Aurora",
      subtitle = "Combustivel • Vila Aurora", category = ShopCategory.FUEL,
      clerkName = "Frentista Leo",
      greeting = "Completa o tanque ai nas bombas e pega um salgado na conveniencia!",
      centerX = 502f, centerZ = -13.8f, worldW = 14f, worldD = 16f, doorSide = "west",
      kind = "fuel", accentColor = red, chunkName = "vila-aurora",
      floorColor = floorDark, crosswalk = false, bench = false, signTotem = false,
      items = fuelItems("posto_aurora") + listOf(
        ShopItem("posto_aurora_pastel", "Pastel da Conveniencia", "Queijo e presunto, frito na hora.", 11, 30f, 5f),
        ShopItem("posto_aurora_agua", "Agua Mineral Gelada", "Garrafinha para a viagem.", 5, 14f, 3f, isDrink = true),
      ),
    )
    begin(500f, -13f, 14f, 16f, "west", 4.6f, "vila-aurora", red)
    // patio: cobertura sobre as bombas (frente oeste, local lz negativo)
    lbox(0f, 0.05f, -10.5f, 17f, 0.08f, 7.5f, floorDark, MaterialKind.ASPHALT_ROAD, collide = false)
    lbox(0f, 4.35f, -10.5f, 16f, 0.45f, 7.0f, red, collide = false)
    lbox(0f, 4.72f, -10.5f, 16.4f, 0.28f, 7.4f, gold, MaterialKind.EMISSIVE_NEON, collide = false, emissive = 0.7f)
    for (px in listOf(-7.2f, 7.2f)) {
      lbox(px, 2.1f, -13.4f, 0.45f, 4.2f, 0.45f, dark, MaterialKind.CAR_METALLIC)
      lbox(px, 2.1f, -7.6f, 0.45f, 4.2f, 0.45f, dark, MaterialKind.CAR_METALLIC)
    }
    fuelPump(-5f, -10.5f)
    fuelPump(0f, -10.5f)
    fuelPump(5f, -10.5f)
    totem(9.6f, -11.5f)

    registerHouse(
      id = "casa_vila_aurora_simples", name = "Casa Simples da Vila", city = "Vila Aurora", price = 15000,
      centerX = 362f, centerZ = 39f, worldW = 14f, worldD = 16f, doorSide = "east",
      accentColor = orange, chunkName = "vila-aurora", topModel = "kc-casa-simples.rgm",
      garageTangentSign = 1f, garageFrontLx = -4.8f,
    )
    registerHouse(
      id = "sobrado_vila_aurora", name = "Sobrado Aurora", city = "Vila Aurora", price = 35000,
      centerX = 498f, centerZ = -39f, worldW = 14f, worldD = 16f, doorSide = "west",
      accentColor = teal, chunkName = "vila-aurora", topModel = "kc-casa-sobrado.rgm",
      garageTangentSign = -1f, garageFrontLx = -4.8f,
    )
  }

  // ================= PORTO ALTO (centro 0,-430) =================
  // Grade interna ocupada por torres; servicos no perimetro oeste/leste/
  // norte e a concessionaria no vao livre do bairro suburbano sul
  // (entre as casas de x=+-24, de frente para a rua z=-378).

  fun buildPortoAlto() {
    registerShop(
      id = "shop_mercado_porto_alto", name = "Mercado Porto Alto",
      subtitle = "Supermercado • Porto Alto", category = ShopCategory.MARKET,
      clerkName = "Fernanda (Gerente)",
      greeting = "Bem-vindo! Rotisserie, importados e marmita executiva no balcao.",
      centerX = -68f, centerZ = -417f, worldW = 16f, worldD = 16f, doorSide = "east",
      kind = "market", accentColor = teal, chunkName = "porto-alto",
      topModel = "kc-mercado.rgm",
      items = listOf(
        ShopItem("mercado_porto_executivo", "Marmita Executiva", "File, risoto e salada caesar.", 34, 66f, 16f),
        ShopItem("mercado_porto_sushi", "Combo Sushi Porto", "Combinado fresco do balcao oriental.", 42, 52f, 18f),
        ShopItem("mercado_porto_cesta", "Cesta Premium", "Importados e produtos selecionados.", 55, 85f, 20f),
        ShopItem("mercado_porto_suco", "Suco Detox Premium", "Prensado a frio.", 14, 26f, 10f, isDrink = true),
      ),
    )
    registerShop(
      id = "shop_roupas_porto_alto", name = "Boutique Porto Alto",
      subtitle = "Moda de luxo • Porto Alto", category = ShopCategory.CLOTHES,
      clerkName = "Valentina (Consultora)",
      greeting = "Colecao nova de ternos e pecas douradas. O provador fica no fundo, a direita.",
      centerX = 68f, centerZ = -417f, worldW = 16f, worldD = 16f, doorSide = "west",
      kind = "clothes", accentColor = gold, chunkName = "porto-alto",
      topModel = "kc-galeria-salas.rgm", floorColor = floorWood,
      items = outfitItems("porto_alto", listOf("terno", "luxo", "esportivo")),
    )
    registerShop(
      id = "shop_banco_porto_alto", name = "RedBank Porto Alto",
      subtitle = "Agencia premium • Porto Alto", category = ShopCategory.BANK,
      clerkName = "Ricardo (Gerente Premium)",
      greeting = "Agencia premium do RedBank: deposito rende juros ao dormir e saque sem taxa, como em Redland.",
      centerX = -14f, centerZ = -498f, worldW = 14f, worldD = 16f, doorSide = "south",
      kind = "bank", accentColor = blue, chunkName = "porto-alto",
      topModel = "kc-banco.rgm", wallColor = wallCool,
      items = bankItems("redbank_porto"),
    )
    registerShop(
      id = "shop_hotel_porto_alto", name = "Hotel Porto Alto Palace",
      subtitle = "Hospedagem de luxo • Porto Alto", category = ShopCategory.HOTEL,
      clerkName = "Sofia (Concierge)",
      greeting = "Seja bem-vindo ao Palace. Suite com vista para a cidade e cafe da manha incluso.",
      centerX = 14f, centerZ = -498f, worldW = 14f, worldD = 16f, doorSide = "south",
      kind = "hotel", accentColor = gold, chunkName = "porto-alto",
      topModel = "kc-hotel.rgm", h = 5.4f, floorColor = floorWood,
      items = hotelItems("hotel_porto", suitePrice = 450),
    )
    registerShop(
      id = "shop_oficina_porto_alto", name = "Oficina Porto Motors",
      subtitle = "Reparo e revisao • Porto Alto", category = ShopCategory.REPAIR,
      clerkName = "Mecanica Gabi",
      greeting = "Bateu o carro? Sobe no elevador que eu deixo ele como novo.",
      centerX = 68f, centerZ = -443f, worldW = 16f, worldD = 16f, doorSide = "west",
      kind = "repair", accentColor = orange, chunkName = "porto-alto",
      floorColor = floorDark, crosswalk = false,
      items = repairItems("oficina_porto") + fuelItems("oficina_porto"),
    )
    registerShop(
      id = "shop_delegacia_porto_alto", name = "Delegacia de Porto Alto",
      subtitle = "Multas e documentos • Porto Alto", category = ShopCategory.POLICE,
      clerkName = "Delegado Prado",
      greeting = "Multas e documentos se resolvem aqui. Ficha limpa, vida tranquila.",
      centerX = -68f, centerZ = -443f, worldW = 16f, worldD = 16f, doorSide = "east",
      kind = "police", accentColor = blue, chunkName = "porto-alto",
      topModel = "kc-policia.rgm", wallColor = wallCool,
      items = fineItems("delegacia_porto"),
    )

    // ---- RedMotors Luxo: showroom de vidro no bairro sul ----
    registerShop(
      id = "shop_redmotors_luxo", name = "RedMotors Luxo",
      subtitle = "Concessionaria • Porto Alto", category = ShopCategory.CARS,
      clerkName = "Vendedor Enzo",
      greeting = "Bem-vindo a RedMotors Luxo! Hatch esportivo, sedan GT, SUV Platinum e os de corrida estao na vitrine.",
      centerX = 38f, centerZ = -320f, worldW = 28f, worldD = 16f, doorSide = "west",
      kind = "dealership", accentColor = gold, chunkName = "porto-alto",
      h = 5.6f, floorColor = floorDark, wallColor = wallCool,
      crosswalk = false, bench = false, signTotem = false,
      items = carItems(),
    )
    // patio da concessionaria: vagas, totem e carros de test-drive
    begin(38f, -320f, 28f, 16f, "west", 5.6f, "porto-alto", gold)
    // acesso asfaltado do patio ate a BR-430 (predio fora do eixo, 2.6)
    lbox(0f, 0.04f, -24f, 16f, 0.07f, 18f, floorDark, MaterialKind.ASPHALT_ROAD, collide = false)
    for (px in listOf(-3.6f, 3.6f)) {
      parkingLines(px, -11.5f)
    }
    totem(15.6f, -11.0f)
    lampPost(-15.6f, -11.0f)
    displayCar(-10.5f, -11.5f, "sedan")
    displayCar(10.5f, -11.5f, "race")

    registerHouse(
      id = "casa_porto_alto", name = "Casa Porto Alto", city = "Porto Alto", price = 30000,
      centerX = -68f, centerZ = -469f, worldW = 16f, worldD = 16f, doorSide = "east",
      accentColor = blue, chunkName = "porto-alto", topModel = "sub-house-c.rgm",
      garageTangentSign = 1f, garageFrontLx = -4.8f,
    )
    registerHouse(
      id = "cobertura_porto_alto", name = "Cobertura Luxo Porto Alto", city = "Porto Alto", price = 70000,
      centerX = 39f, centerZ = -498f, worldW = 16f, worldD = 16f, doorSide = "south",
      accentColor = gold, chunkName = "porto-alto", topModel = "kc-casa-terraco.rgm",
      garageTangentSign = 1f, h = 5.0f, garageFrontLx = 4.8f,
    )
  }
}
