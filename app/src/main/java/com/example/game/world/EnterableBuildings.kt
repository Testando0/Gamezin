package com.example.game.world

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.game.model.InteractKind
import com.example.game.model.InteractPoint
import com.example.game.model.MaterialKind
import com.example.game.model.NpcRole
import com.example.game.model.NpcState
import com.example.game.model.ShopAction
import com.example.game.model.ShopCategory
import com.example.game.model.ShopDefinition
import com.example.game.model.ShopItem
import kotlin.math.abs

/**
 * REDGOV 2.6: nenhum predio so visual. Toda casa/comercio/torre colocada
 * como modelo ganha porta fisica (vao no colisor), interior mobiliado
 * dentro da propria casca do modelo, morador/atendente e servico
 * funcional conforme o tipo. Roda por ultimo no init do mundo, depois
 * de todas as colocacoes (modelos no topo de predios funcionais, com
 * y > 0, sao ignorados: o interior deles ja existe embaixo).
 */
fun GhostCityWorld.buildEnterableBuildings() {
  val builder = EnterableBuilder(this)
  builder.build()
}

private enum class BuildingKind { HOUSE, COMMERCE, PUBLIC, TOWER }

private class EnterableBuilder(private val w: GhostCityWorld) {

  private val floorWood = floatArrayOf(0.62f, 0.44f, 0.28f)
  private val floorTile = floatArrayOf(0.80f, 0.81f, 0.83f)
  private val cream = floatArrayOf(0.93f, 0.86f, 0.72f)
  private val white = floatArrayOf(0.95f, 0.95f, 0.96f)
  private val dark = floatArrayOf(0.14f, 0.15f, 0.19f)
  private val woodDark = floatArrayOf(0.40f, 0.25f, 0.15f)
  private val woodLight = floatArrayOf(0.74f, 0.55f, 0.34f)
  private val teal = floatArrayOf(0.12f, 0.55f, 0.58f)
  private val red = floatArrayOf(0.82f, 0.16f, 0.24f)
  private val gold = floatArrayOf(0.95f, 0.72f, 0.20f)
  private val green = floatArrayOf(0.20f, 0.62f, 0.34f)
  private val blue = floatArrayOf(0.18f, 0.38f, 0.78f)
  private val pink = floatArrayOf(0.92f, 0.36f, 0.62f)
  private val accents = listOf(teal, red, gold, green, blue, pink)
  private val residentNames = listOf(
    "Moradora Ana", "Morador Carlos", "Moradora Lucia", "Morador Pedro",
    "Moradora Rita", "Morador Joao", "Moradora Clara", "Morador Rafael",
  )

  private fun classify(model: String): BuildingKind? = when {
    model.startsWith("car-") || model.contains("carro") || model.contains("-car-") ||
      model.contains("taxi") || model.contains("onibus") || model.contains("ambulancia") -> null
    model.contains("casa") || model.startsWith("sub-house") -> BuildingKind.HOUSE
    model.startsWith("ken-building") || model.startsWith("kay-building") ||
      model.startsWith("ken-skyscraper") || model.startsWith("quat-building") ||
      model.startsWith("ken-low-detail") || model.contains("escritorio") ||
      model.contains("predio") || model.contains("galeria") -> BuildingKind.TOWER
    model.contains("mercado") || model.contains("loja") || model.contains("restaurante") ||
      model.contains("padaria") || model.contains("feira") || model.contains("shopping") ||
      model.contains("banco") || model.contains("hotel") || model.contains("sobrado-comercio") ||
      model.contains("posto-combustivel") -> BuildingKind.COMMERCE
    model.contains("igreja") || model.contains("prefeitura") || model.contains("escola") ||
      model.contains("posto-saude") || model.contains("delegacia") || model.contains("hospital") ||
      model.contains("biblioteca") || model.contains("museu") || model.contains("universidade") ||
      model.contains("bombeiros") || model.contains("policia") -> BuildingKind.PUBLIC
    else -> null
  }

  private fun displayName(model: String): String {
    val base = model.removeSuffix(".rgm")
      .removePrefix("kc-").removePrefix("br-").removePrefix("ken-")
      .removePrefix("kay-").removePrefix("sub-").removePrefix("quat-")
    return base.split("-").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
  }

  fun build() {
    var index = 0
    // Copia: addBox nao adiciona placements, mas a lista original nao muda.
    for (p in ArrayList(w.modelPlacements)) {
      if (p.y > 0.1f || !p.collide) continue
      val kind = classify(p.model) ?: continue
      val b = ModelCatalog.bounds[p.model] ?: continue
      index++
      convert(p, kind, b, index)
    }
  }

  private fun convert(p: ModelPlacement, kind: BuildingKind, b: FloatArray, index: Int) {
    val yaw = ((p.yawDeg % 360f) + 360f) % 360f
    val swapped = yaw == 90f || yaw == 270f
    val halfX = (if (swapped) (b[5] - b[2]) else (b[3] - b[0])) * 0.5f * p.scale
    val halfZ = (if (swapped) (b[3] - b[0]) else (b[5] - b[2])) * 0.5f * p.scale
    if (halfX < 2.2f || halfZ < 2.2f) return
    val cx = p.x
    val cz = p.z

    // Porta voltada para o centro da cidade mais proxima (a rua).
    val centers = listOf(Vec3(430f, 0f, 0f), Vec3(0f, 0f, -430f), Vec3(0f, 0f, 0f))
    val center = centers.minByOrNull { (it.x - cx) * (it.x - cx) + (it.z - cz) * (it.z - cz) }!!
    val dx = center.x - cx
    val dz = center.z - cz
    // side: 0 sul(+z) 1 norte(-z) 2 leste(+x) 3 oeste(-x)
    val side = if (abs(dz) >= abs(dx)) {
      if (dz > 0f) 0 else 1
    } else {
      if (dx > 0f) 2 else 3
    }
    val doorDirX = when (side) { 2 -> 1f; 3 -> -1f; else -> 0f }
    val doorDirZ = when (side) { 0 -> 1f; 1 -> -1f; else -> 0f }
    val doorX = cx + doorDirX * halfX
    val doorZ = cz + doorDirZ * halfZ

    removeFullCollider(cx, cz, halfX, halfZ)
    addWalls(cx, cz, halfX, halfZ, side)
    furnish(p, kind, cx, cz, halfX, halfZ, side, index)

    val id = "predio_${index}_${p.model.removeSuffix(".rgm")}"
    w.interactPoints += InteractPoint(
      "porta_$id", "ENTRAR • ${displayName(p.model).uppercase()}",
      InteractKind.DOOR, Vec3(doorX + doorDirX * 0.8f, 0f, doorZ + doorDirZ * 0.8f), 2.6f, id,
    )
    registerService(p, kind, id, cx, cz, halfX, halfZ, doorX, doorZ, doorDirX, doorDirZ, index)
  }

  private fun removeFullCollider(cx: Float, cz: Float, halfX: Float, halfZ: Float) {
    fun matches(box: AABB): Boolean {
      val bcx = (box.minX + box.maxX) * 0.5f
      val bcz = (box.minZ + box.maxZ) * 0.5f
      val bhx = (box.maxX - box.minX) * 0.5f
      val bhz = (box.maxZ - box.minZ) * 0.5f
      return abs(bcx - cx) < 0.6f && abs(bcz - cz) < 0.6f &&
        abs(bhx - halfX) < 0.6f && abs(bhz - halfZ) < 0.6f && box.maxY > 3f
    }
    val solidIdx = w.solidColliders.indexOfFirst { matches(it) }
    if (solidIdx >= 0) w.solidColliders.removeAt(solidIdx)
    val camIdx = w.cameraColliders.indexOfFirst { matches(it) }
    if (camIdx >= 0) w.cameraColliders.removeAt(camIdx)
  }

  /** Paredes perimetrais com vao de porta de 2.2m no lado da rua. */
  private fun addWalls(cx: Float, cz: Float, halfX: Float, halfZ: Float, side: Int) {
    val t = 0.4f
    val h = 3.4f
    val ix = halfX - 0.25f
    val iz = halfZ - 0.25f
    fun wall(minX: Float, minZ: Float, maxX: Float, maxZ: Float) {
      if (maxX - minX < 0.15f || maxZ - minZ < 0.15f) return
      val box = AABB(minX, 0f, minZ, maxX, h, maxZ)
      w.solidColliders.add(box)
      w.cameraColliders.add(box)
    }
    // Norte (-z) e sul (+z): segmentos ao longo de x
    for (s in listOf(0, 1)) {
      val zc = if (s == 0) cz + iz else cz - iz
      if (side == s) {
        wall(cx - ix, zc - t / 2f, cx - 1.1f, zc + t / 2f)
        wall(cx + 1.1f, zc - t / 2f, cx + ix, zc + t / 2f)
      } else {
        wall(cx - ix, zc - t / 2f, cx + ix, zc + t / 2f)
      }
    }
    // Leste (+x) e oeste (-x): segmentos ao longo de z
    for (s in listOf(2, 3)) {
      val xc = if (s == 2) cx + ix else cx - ix
      if (side == s) {
        wall(xc - t / 2f, cz - iz, xc + t / 2f, cz - 1.1f)
        wall(xc - t / 2f, cz + 1.1f, xc + t / 2f, cz + iz)
      } else {
        wall(xc - t / 2f, cz - iz, xc + t / 2f, cz + iz)
      }
    }
    // Folha da porta aberta, encostada por dentro + batentes + placa
    val accent = accents[(cx.toInt() + cz.toInt()).mod(accents.size)]
    val doorDirX = when (side) { 2 -> 1f; 3 -> -1f; else -> 0f }
    val doorDirZ = when (side) { 0 -> 1f; 1 -> -1f; else -> 0f }
    val perpX = doorDirZ
    val perpZ = doorDirX
    val leafX = cx + doorDirX * (halfX - 0.7f) + perpX * 1.55f
    val leafZ = cz + doorDirZ * (halfZ - 0.7f) + perpZ * 1.55f
    val leafSx = if (doorDirX != 0f) 0.14f else 1.05f
    val leafSz = if (doorDirX != 0f) 1.05f else 0.14f
    w.addBox(leafX, 1.35f, leafZ, leafSx, 2.7f, leafSz, woodDark, MaterialKind.WOOD_BARK, hasCollider = false, blocksCamera = false)
    for (sgn in listOf(-1f, 1f)) {
      val bx = cx + doorDirX * halfX + perpX * sgn * 1.22f
      val bz = cz + doorDirZ * halfZ + perpZ * sgn * 1.22f
      w.addBox(bx, 1.7f, bz, 0.26f, 3.4f, 0.26f, accent, MaterialKind.MATTE_PLASTER, hasCollider = false, blocksCamera = false)
    }
    val signX = cx + doorDirX * (halfX + 0.15f)
    val signZ = cz + doorDirZ * (halfZ + 0.15f)
    w.addBox(
      signX, 3.15f, signZ,
      if (doorDirX != 0f) 0.18f else 3.2f, 0.7f, if (doorDirX != 0f) 3.2f else 0.18f,
      accent, MaterialKind.EMISSIVE_NEON, emissive = 0.7f, hasCollider = false, blocksCamera = false,
    )
    // Calcada em frente a porta (nunca na pista: encosta na fachada)
    w.addBox(
      cx + doorDirX * (halfX + 1.1f), 0.05f, cz + doorDirZ * (halfZ + 1.1f),
      if (doorDirX != 0f) 2.2f else 5.5f, 0.09f, if (doorDirX != 0f) 5.5f else 2.2f,
      floorTile, MaterialKind.PLAZA_TILE, hasCollider = false, blocksCamera = false,
    )
  }

  private fun box(
    x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float,
    color: FloatArray, mat: MaterialKind = MaterialKind.MATTE_PLASTER, collide: Boolean = true,
  ) {
    w.addBox(x, y, z, sx, sy, sz, color, mat, hasCollider = collide, blocksCamera = collide)
  }

  private fun furnish(
    p: ModelPlacement, kind: BuildingKind, cx: Float, cz: Float,
    halfX: Float, halfZ: Float, side: Int, index: Int,
  ) {
    val accent = accents[index % accents.size]
    val iw = halfX * 2f - 1.2f
    val idp = halfZ * 2f - 1.2f
    // Piso, teto do terreo e luminarias
    box(cx, 0.06f, cz, iw, 0.1f, idp, if (kind == BuildingKind.HOUSE) floorWood else floorTile, MaterialKind.PLAZA_TILE, collide = false)
    box(cx, 3.45f, cz, iw, 0.18f, idp, cream, collide = false)
    box(cx, 3.3f, cz, 2.2f, 0.12f, 0.7f, white, MaterialKind.EMISSIVE_NEON, collide = false)
    box(cx, 0.13f, cz, minOf(iw - 2f, 6f), 0.05f, minOf(idp - 2f, 5f), accent, collide = false)

    // Eixos locais: u = ao longo da fachada, v = porta -> fundo
    val doorDirX = when (side) { 2 -> 1f; 3 -> -1f; else -> 0f }
    val doorDirZ = when (side) { 0 -> 1f; 1 -> -1f; else -> 0f }
    fun local(u: Float, v: Float): Pair<Float, Float> {
      // v positivo = fundo (oposto da porta)
      val x = cx + doorDirZ * u - doorDirX * v
      val z = cz + doorDirX * u - doorDirZ * v
      return x to z
    }
    fun lbox(u: Float, y: Float, v: Float, su: Float, sy: Float, sv: Float, color: FloatArray, collide: Boolean = true) {
      val (x, z) = local(u, v)
      if (doorDirX != 0f) box(x, y, z, sv, sy, su, color, collide = collide)
      else box(x, y, z, su, sy, sv, color, collide = collide)
    }
    val uHalf = (if (doorDirX != 0f) halfZ else halfX) - 0.7f
    val vHalf = (if (doorDirX != 0f) halfX else halfZ) - 0.7f

    when (kind) {
      BuildingKind.HOUSE -> {
        // Sala: sofa + TV; quarto: cama + guarda-roupa; cozinha; banheiro
        lbox(-uHalf + 2.2f, 0.52f, -vHalf + 2.6f, 3.6f, 0.75f, 1.2f, accent)
        lbox(-uHalf + 2.2f, 1.05f, -vHalf + 3.15f, 3.6f, 0.9f, 0.35f, accent, collide = false)
        lbox(-uHalf + 2.2f, 0.62f, -vHalf + 0.75f, 3.2f, 0.95f, 0.6f, woodDark)
        lbox(-uHalf + 2.2f, 1.95f, -vHalf + 0.55f, 2.9f, 1.6f, 0.14f, dark, collide = false)
        lbox(uHalf - 1.6f, 0.45f, vHalf - 2.0f, 2.2f, 0.6f, 3.4f, white)
        lbox(uHalf - 1.6f, 0.8f, vHalf - 2.4f, 2.3f, 0.22f, 2.4f, accent, collide = false)
        lbox(uHalf - 1.6f, 0.85f, vHalf - 0.65f, 1.7f, 0.28f, 0.75f, white, collide = false)
        lbox(-uHalf + 1.4f, 1.2f, vHalf - 0.7f, 2.6f, 2.4f, 0.95f, woodLight)
        lbox(0f, 0.55f, vHalf - 0.75f, 4.2f, 1.1f, 1.15f, cream)
        lbox(0f, 1.16f, vHalf - 0.75f, 4.4f, 0.12f, 1.3f, dark, collide = false)
        lbox(-uHalf + 1.2f, 0.55f, 0.4f, 1.6f, 1.1f, 2.2f, white)
        lbox(uHalf - 1.3f, 0.78f, -0.6f, 1.8f, 0.1f, 1.2f, woodLight)
        lbox(uHalf - 1.3f, 0.38f, -0.6f, 0.18f, 0.76f, 0.18f, woodDark, collide = false)
      }
      BuildingKind.COMMERCE, BuildingKind.PUBLIC -> {
        // Balcao no fundo, prateleiras nas laterais, mesas/cadeiras de espera
        lbox(0f, 0.58f, vHalf - 1.9f, minOf(7f, uHalf * 2f - 2f), 1.16f, 1.0f, woodDark, )
        lbox(0f, 1.22f, vHalf - 1.9f, minOf(7.3f, uHalf * 2f - 1.7f), 0.13f, 1.25f, cream, collide = false)
        for (sgn in listOf(-1f, 1f)) {
          lbox(sgn * (uHalf - 0.55f), 1.15f, -0.4f, 0.8f, 2.3f, minOf(6.5f, vHalf * 2f - 3f), woodLight)
          var i = 0
          while (i < 5) {
            val v = -vHalf + 1.8f + i * 1.15f
            if (v < vHalf - 2.8f) {
              lbox(sgn * (uHalf - 1.05f), 0.9f + (i % 3) * 0.65f, v, 0.3f, 0.55f, 0.7f, accents[(index + i) % accents.size], collide = false)
            }
            i++
          }
        }
        lbox(-uHalf + 2.4f, 0.48f, -vHalf + 1.6f, 3.4f, 0.12f, 0.6f, accent)
        lbox(-uHalf + 2.4f, 0.92f, -vHalf + 1.9f, 3.4f, 0.8f, 0.12f, accent, collide = false)
        lbox(uHalf - 1.3f, 0.45f, -vHalf + 1.3f, 0.9f, 0.9f, 0.9f, green)
        lbox(0f, 2.9f, vHalf - 0.35f, minOf(6f, uHalf * 2f - 2f), 1.1f, 0.14f, dark, collide = false)
        lbox(0f, 2.9f, vHalf - 0.46f, minOf(5.2f, uHalf * 2f - 2.6f), 0.7f, 0.07f, accent, collide = false)
      }
      BuildingKind.TOWER -> {
        // Lobby: recepcao, sofa de espera, elevador visual, plantas, mesas
        lbox(0f, 0.58f, vHalf - 1.9f, minOf(6.5f, uHalf * 2f - 2f), 1.16f, 1.0f, dark)
        lbox(0f, 1.22f, vHalf - 1.9f, minOf(6.8f, uHalf * 2f - 1.7f), 0.13f, 1.25f, cream, collide = false)
        lbox(-uHalf + 2.4f, 0.52f, -vHalf + 2.4f, 3.8f, 0.75f, 1.2f, accent)
        lbox(-uHalf + 2.4f, 1.05f, -vHalf + 2.95f, 3.8f, 0.9f, 0.35f, accent, collide = false)
        lbox(uHalf - 1.5f, 1.7f, vHalf - 1.5f, 2.4f, 3.4f, 0.5f, floatArrayOf(0.62f, 0.65f, 0.70f))
        lbox(uHalf - 1.5f, 3.05f, vHalf - 1.82f, 1.6f, 0.35f, 0.1f, gold, collide = false)
        lbox(uHalf - 2.4f, 0.76f, -0.6f, 1.9f, 0.1f, 0.95f, woodLight)
        lbox(uHalf - 2.4f, 1.2f, -0.35f, 0.95f, 0.62f, 0.08f, dark, collide = false)
        lbox(-uHalf + 1.2f, 0.45f, vHalf - 1.2f, 0.9f, 0.9f, 0.9f, green)
        lbox(uHalf - 1.2f, 0.45f, -vHalf + 1.2f, 0.9f, 0.9f, 0.9f, green)
      }
    }
  }

  private fun registerService(
    p: ModelPlacement, kind: BuildingKind, id: String,
    cx: Float, cz: Float, halfX: Float, halfZ: Float,
    doorX: Float, doorZ: Float, doorDirX: Float, doorDirZ: Float, index: Int,
  ) {
    val name = displayName(p.model)
    val clerkX = cx - doorDirX * (halfX - 1.6f).coerceAtLeast(1.2f)
    val clerkZ = cz - doorDirZ * (halfZ - 1.6f).coerceAtLeast(1.2f)
    val bounds = AABB(cx - halfX, 0f, cz - halfZ, cx + halfX, 4f, cz + halfZ)
    val m = p.model
    val (category, clerk, greeting, items) = when {
      kind == BuildingKind.HOUSE -> Quad(
        ShopCategory.HOUSES, residentNames[index % residentNames.size],
        "Oi! Pode entrar, a casa e simples mas e de coracao. Quer um cafe?",
        listOf(
          ShopItem("${id}_cafe", "Cafe da Casa", "Passado na hora, visita nao paga caro.", 6, 20f, 4f, isDrink = true),
          ShopItem("${id}_bolo", "Bolo Caseiro", "Fatia generosa do bolo do dia.", 10, 30f, 6f),
        ),
      )
      m.contains("hospital") || m.contains("posto-saude") -> Quad(
        ShopCategory.HEALTH, "Atendente de Saude",
        "Precisa de curativo ou consulta? A gente cuida de voce.",
        listOf(
          ShopItem("${id}_curativo", "Curativo", "Recupera vida na hora.", 40, 0f, healthRestore = 35f, action = ShopAction.HEAL, amount = 35),
          ShopItem("${id}_consulta", "Consulta", "Atendimento completo.", 90, 0f, healthRestore = 70f, action = ShopAction.HEAL, amount = 70),
        ),
      )
      m.contains("banco") -> Quad(
        ShopCategory.BANK, "Gerente da Agencia",
        "Deposite e saque sem taxa; o saldo rende juros ao dormir.",
        listOf(
          ShopItem("${id}_dep", "Depositar R$ 500", "Guarda no banco.", 0, 0f, action = ShopAction.BANK_DEPOSIT, amount = 500),
          ShopItem("${id}_saq", "Sacar R$ 500", "Dinheiro na mao.", 0, 0f, action = ShopAction.BANK_WITHDRAW, amount = 500),
        ),
      )
      m.contains("hotel") -> Quad(
        ShopCategory.HOTEL, "Recepcao do Hotel",
        "Diaria com descanso completo e salvamento.",
        listOf(ShopItem("${id}_diaria", "Diaria Standard", "Dorme e salva.", 150, 10f, healthRestore = 60f, action = ShopAction.HOTEL_SLEEP)),
      )
      m.contains("policia") || m.contains("delegacia") || m.contains("bombeiros") -> Quad(
        ShopCategory.POLICE, "Oficial de Plantao",
        "Multa ou documento? Regulariza aqui.",
        listOf(ShopItem("${id}_multa", "Pagar Multa Leve", "Limpa seu nome.", 150, 0f, action = ShopAction.FINE, amount = 150)),
      )
      m.contains("escola") || m.contains("universidade") || m.contains("biblioteca") -> Quad(
        ShopCategory.EDUCATION, "Secretaria",
        "Cursos que aumentam sua habilidade e seu salario.",
        listOf(
          ShopItem("${id}_curso1", "Curso Nivel 1", "Fundamentos.", 500, 0f, action = ShopAction.COURSE, targetId = "curso_1", amount = 1),
          ShopItem("${id}_cafe", "Cafe da Cantina", "Para aguentar a aula.", 8, 18f, 3f, isDrink = true),
        ),
      )
      m.contains("posto-combustivel") -> Quad(
        ShopCategory.FUEL, "Frentista",
        "Tanque cheio e salgado na conveniencia.",
        listOf(
          ShopItem("${id}_tanque", "Tanque Cheio", "Completa o combustivel.", 180, 0f, action = ShopAction.FUEL, amount = 100),
          ShopItem("${id}_salgado", "Salgado", "Coxinha da conveniencia.", 11, 26f, 4f),
        ),
      )
      kind == BuildingKind.TOWER -> Quad(
        ShopCategory.MARKET, "Recepcionista",
        "Bem-vindo ao predio! A recepcao vende lanches e bebidas.",
        listOf(
          ShopItem("${id}_lanche", "Lanche da Recepcao", "Sanduiche natural.", 14, 34f, 6f),
          ShopItem("${id}_suco", "Suco Natural", "Geladinho.", 8, 20f, 5f, isDrink = true),
        ),
      )
      else -> Quad(
        ShopCategory.MARKET, "Atendente",
        "Entra! Hoje tem oferta boa na prateleira.",
        listOf(
          ShopItem("${id}_marmita", "Marmita do Dia", "Comida caseira completa.", 20, 58f, 12f),
          ShopItem("${id}_suco", "Suco Natural", "Feito na hora.", 8, 20f, 5f, isDrink = true),
          ShopItem("${id}_doce", "Doce da Casa", "Sobremesa do dia.", 9, 22f, 5f),
        ),
      )
    }
    w.shops += ShopDefinition(
      id = "shop_$id",
      name = name,
      subtitle = "Aberto • entre pela porta",
      category = category,
      clerkName = clerk,
      clerkGreeting = greeting,
      doorPosition = Vec3(doorX, 0f, doorZ),
      clerkPosition = Vec3(clerkX, 0f, clerkZ),
      interiorBounds = bounds,
      items = items,
    )
    if (kind == BuildingKind.HOUSE) {
      w.extraNpcs += NpcState(
        id = "morador_$id",
        name = clerk,
        role = NpcRole.PEDESTRIAN,
        position = Vec3(clerkX, 0f, clerkZ),
        yawDeg = when {
          doorDirX > 0f -> 90f
          doorDirX < 0f -> 270f
          doorDirZ > 0f -> 0f
          else -> 180f
        },
        shirtColor = accents[index % accents.size],
        pantsColor = dark,
        hairColor = floatArrayOf(0.20f, 0.12f, 0.08f),
      )
    }
  }

  private data class Quad(
    val category: ShopCategory,
    val clerk: String,
    val greeting: String,
    val items: List<ShopItem>,
  )
}
