package com.example.game.model

import com.example.engine.graphics.GraphicsPreset
import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.game.multiplayer.ChatMessage
import com.example.game.multiplayer.MultiplayerStatus

enum class PlayerPosture(val label: String) {
  IDLE("Parado"),
  WALK("Andando"),
  RUN("Correndo"),
  JUMP("Pulando"),
  CROUCH("Agachado"),
  PRONE("Deitado"),
  EATING("Comendo"),
  SITTING("Sentado"),
  DRIVING("Dirigindo"),
  // 2.6: passageiro sentado num banco do carro (sem dirigir/atirar)
  PASSENGER("Passageiro"),
  SWIMMING("Nadando"),
}

data class PlazaBench(
  val id: String,
  val center: Vec3,
  val yawDeg: Float,
)

data class PlayerState(
  val position: Vec3 = Vec3(0f, 0f, 15.5f),
  val velocity: Vec3 = Vec3.ZERO,
  val yawDeg: Float = 180f, // Facing North (-Z) toward the Redland Heart Monument
  val posture: PlayerPosture = PlayerPosture.IDLE,
  val isGrounded: Boolean = true,
  val isSprinting: Boolean = false,
  val isCrouching: Boolean = false,
  val isProne: Boolean = false,
  val animTime: Float = 0f,
  val eatingTimer: Float = 0f,
  val health: Float = 100f,
  val hunger: Float = 86f,
  val cash: Int = 500,
  val vehicleId: String? = null,
  /** 2.6: banco ocupado: -1 a pe, 0 motorista, >=1 passageiro. */
  val vehicleSeat: Int = -1,
  val benchId: String? = null,
  val weapon: WeaponKind = WeaponKind.NONE,
  val ammo: Int = 0,
  val shootTimer: Float = 0f,
  // 2.4: economia/posse persistentes
  val bankBalance: Int = 0,
  val outfitId: String = "casual",
  val weaponSkinId: String = "padrao",
  val ownedHouseId: String? = null,
  val skillLevel: Int = 0,
)

enum class WeaponKind(
  val displayName: String,
  val damage: Float,
  val fireIntervalSec: Float,
  val rangeM: Float,
  val pellets: Int = 1,
) {
  NONE("Sem arma", 0f, 0f, 0f),
  PISTOL("Pistola Red9", 26f, 0.34f, 34f),
  SMG("Submetralhadora Raptor", 15f, 0.11f, 30f),
  SHOTGUN("Escopeta Brejo-12", 13f, 0.85f, 18f, pellets = 6),
  RIFLE("Fuzil Redland AR", 38f, 0.16f, 48f),
}

enum class VehicleKind {
  TAXI_SEDAN,
  CITY_SEDAN,
  SPORT_COUPE,
  HATCHBACK,
  SUV,
  POLICE,
  AMBULANCE,
  VAN,
  DELIVERY,
  TRUCK,
  FIRETRUCK,
  LUXURY_SUV,
  RACE,
  RACE_FUTURE,
}

data class VehicleState(
  val id: String,
  val displayName: String,
  val kind: VehicleKind,
  val colorRgb: FloatArray,
  val position: Vec3,
  val yawDeg: Float,
  val speed: Float = 0f,
  val steerAngleDeg: Float = 0f,
  val wheelSpinDeg: Float = 0f,
  val pitchDeg: Float = 0f,
  val rollDeg: Float = 0f,
  val isTraffic: Boolean = false,
  /** true = jogador LOCAL dirigindo (fisica local). Passageiro local NAO liga isto. */
  val isOccupiedByPlayer: Boolean = false,
  /** 2.6: id do jogador remoto dirigindo este carro (transform vem da rede). */
  val remoteDriverId: String? = null,
  val hornTimer: Float = 0f,
  val routeWaypoints: List<Vec3> = emptyList(),
  val currentWaypointIdx: Int = 0,
  // 2.3: carro na agua afunda (0 = seco, ~1.15 = submerso ate o teto)
  val sinkDepth: Float = 0f,
  val engineDead: Boolean = false,
  val sunkTimer: Float = 0f,
  val homePosition: Vec3 = position,
  val homeYawDeg: Float = yawDeg,
  // 2.4: combustivel, posse e nitro
  val fuel: Float = 100f,
  val ownedByPlayer: Boolean = false,
  val catalogId: String? = null,
  val nitro: Float = 100f,
  val damage: Float = 0f,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is VehicleState) return false
    return id == other.id
  }

  override fun hashCode(): Int = id.hashCode()
}

/**
 * Bancos por tipo de veiculo (2.6). Banco 0 = motorista (lado esquerdo,
 * -X local, mesmo lado da saida antiga), 1 = passageiro da frente (+X),
 * depois traseiros esquerdo/direito/meio e terceira fileira.
 * Frente do modelo Kenney = +Z local. offset = (lateral, altura da raiz
 * do personagem sentado, longitudinal) no espaco do carro.
 */
object VehicleSeats {
  fun seatCount(kind: VehicleKind): Int = when (kind) {
    VehicleKind.SPORT_COUPE, VehicleKind.RACE, VehicleKind.RACE_FUTURE -> 2
    VehicleKind.TRUCK -> 3
    VehicleKind.TAXI_SEDAN, VehicleKind.CITY_SEDAN, VehicleKind.HATCHBACK,
    VehicleKind.POLICE, VehicleKind.AMBULANCE, VehicleKind.FIRETRUCK -> 4
    VehicleKind.SUV, VehicleKind.LUXURY_SUV -> 5
    VehicleKind.VAN, VehicleKind.DELIVERY -> 6
  }

  fun seatLabel(kind: VehicleKind, seat: Int): String = when {
    seat == 0 -> "motorista"
    seat == 1 -> "passageiro da frente"
    seat == 2 && seatCount(kind) == 3 -> "banco do meio da cabine"
    seat == 2 -> "banco de trás (esquerda)"
    seat == 3 -> "banco de trás (direita)"
    seat == 4 && seatCount(kind) == 5 -> "banco de trás (meio)"
    else -> "terceira fileira"
  }

  /** Offset local (x=lateral, y=raiz sentada, z=longitudinal, frente=+Z). */
  fun seatOffset(kind: VehicleKind, seat: Int): Vec3 {
    val count = seatCount(kind)
    val s = seat.coerceIn(0, count - 1)
    // Cabine: frente/traseira/terceira fileira + altura do assento por tipo.
    // 2.7.1 (forense nos assets .rgm.b64 + skinning replicado em Python):
    // a calibracao da 2.7 usava a altura TOTAL do modelo (letreiro do taxi
    // 1.92, giroflex da policia, caixa da ambulancia) e ignorava que a
    // cabeca fica ~0.17 a frente da raiz (testa ate +0.42 sem escala):
    // no caminhao (frontZ 0.72) a testa entrava no para-brisa (teto plano
    // 1.66 so ate z~0.65, caindo p/ 1.37 em z=0.92). Agora frontZ/rearZ
    // colocam a CABECA sob o teto plano medido triangulo a triangulo, e
    // seatY usa o teto real da cabine no banco (taxi 1.68, policia 1.54,
    // van 1.73 c/ degrau 1.66, esportivo 1.52, sedan/suv/caminhao 1.66).
    // Pose sentada 2.7.1: crouch 1.0 + escala 0.85 (jogador/remoto) /
    // 0.82x base (NPC) => topo da cabeca <= 1.15 acima da raiz em TODOS
    // os corpos (pior: small 1.332*0.85=1.13 + pitch 3 graus; procedural
    // 1.38*0.80+idleBob=1.12),
    // >=0.15 abaixo do teto da cabine em todo banco usado. Lateral
    // 0.30-0.32 mantem ombro/cabeca (x max ~0.53) dentro da borda do
    // teto (~0.58) e cotovelo (~0.72) dentro da porta (meia-largura
    // 0.87-0.96). Corrida e cockpit aberto: teto = halo 1.06 (race) /
    // canopy ~1.06-1.21 (future); cabeca fica abaixo dele.
    val (frontZ, rearZ, thirdZ, seatY, lateral) = when (kind) {
      VehicleKind.RACE ->
        SeatGeom(-0.10f, -0.85f, -1.55f, -0.26f, 0.24f)
      VehicleKind.RACE_FUTURE ->
        SeatGeom(-0.12f, -0.85f, -1.55f, -0.28f, 0.24f)
      VehicleKind.SPORT_COUPE, VehicleKind.HATCHBACK ->
        SeatGeom(0.00f, -0.72f, -1.45f, 0.16f, 0.30f)
      VehicleKind.SUV ->
        SeatGeom(0.05f, -0.70f, -1.45f, 0.30f, 0.32f)
      VehicleKind.LUXURY_SUV ->
        SeatGeom(0.10f, -0.70f, -1.45f, 0.30f, 0.32f)
      VehicleKind.VAN ->
        SeatGeom(0.45f, -0.35f, -1.15f, 0.36f, 0.32f)
      VehicleKind.DELIVERY, VehicleKind.AMBULANCE ->
        SeatGeom(0.35f, -0.35f, -1.25f, 0.40f, 0.32f)
      VehicleKind.FIRETRUCK ->
        SeatGeom(0.45f, -0.35f, -1.25f, 0.42f, 0.32f)
      VehicleKind.TRUCK ->
        SeatGeom(0.18f, -0.30f, -1.30f, 0.28f, 0.32f)
      VehicleKind.TAXI_SEDAN ->
        SeatGeom(0.00f, -0.72f, -1.50f, 0.30f, 0.32f)
      VehicleKind.POLICE ->
        SeatGeom(0.00f, -0.72f, -1.50f, 0.20f, 0.32f)
      else -> SeatGeom(0.00f, -0.72f, -1.50f, 0.28f, 0.32f)
    }
    return when {
      count == 3 -> when (s) { // caminhao: banco corrido da cabine
        0 -> Vec3(-lateral, seatY, frontZ)
        1 -> Vec3(lateral, seatY, frontZ)
        else -> Vec3(0f, seatY, frontZ)
      }
      s == 0 -> Vec3(-lateral, seatY, frontZ)
      s == 1 -> Vec3(lateral, seatY, frontZ)
      s == 2 -> Vec3(-lateral, seatY, rearZ)
      s == 3 -> Vec3(lateral, seatY, rearZ)
      count == 5 -> Vec3(0f, seatY, rearZ) // SUV: meio do banco traseiro
      s == 4 -> Vec3(-lateral, seatY, thirdZ)
      else -> Vec3(lateral, seatY, thirdZ)
    }
  }

  private data class SeatGeom(
    val frontZ: Float, val rearZ: Float, val thirdZ: Float,
    val seatY: Float, val lateral: Float,
  )

  /** Posicao mundial da raiz do personagem sentado neste banco. */
  fun seatWorldPosition(vehicle: VehicleState, seat: Int): Vec3 {
    val off = seatOffset(vehicle.kind, seat)
    val rad = vehicle.yawDeg * (kotlin.math.PI.toFloat() / 180f)
    val cosY = kotlin.math.cos(rad)
    val sinY = kotlin.math.sin(rad)
    return Vec3(
      vehicle.position.x + off.x * cosY + off.z * sinY,
      vehicle.position.y + off.y,
      vehicle.position.z - off.x * sinY + off.z * cosY,
    )
  }

  /** Lado da porta deste banco: -1 esquerda (motorista), +1 direita. */
  fun seatSide(kind: VehicleKind, seat: Int): Float =
    if (seatOffset(kind, seat).x < -0.05f) -1f else 1f
}

enum class NpcRole {
  PEDESTRIAN,
  CLERK,
  HOSTILE,
}

enum class NpcMood {
  CALM,
  SCARED,
  RAGDOLL,
}

data class NpcState(
  val id: String,
  val name: String,
  val role: NpcRole,
  val shopId: String? = null,
  val position: Vec3,
  val homePosition: Vec3 = position,
  val velocity: Vec3 = Vec3.ZERO,
  val yawDeg: Float = 0f,
  val shirtColor: FloatArray,
  val pantsColor: FloatArray,
  val hairColor: FloatArray,
  val mood: NpcMood = NpcMood.CALM,
  val health: Float = 100f,
  val animTime: Float = 0f,
  val scareTimer: Float = 0f,
  val ragdollTimer: Float = 0f,
  val ragdollSpinX: Float = 0f,
  val ragdollSpinZ: Float = 0f,
  val patrolWaypoints: List<Vec3> = emptyList(),
  val waypointIdx: Int = 0,
  val attackCooldown: Float = 0f,
  // Revide (2.7): so contra quem atirou/atropelou, por tempo limitado
  val dodgeTimer: Float = 0f,
  val dodgeCooldown: Float = 0f,
  val dodgeDirX: Float = 0f,
  val dodgeDirZ: Float = 0f,
  val aggroTimer: Float = 0f,
  // 2.7: quem provocou (atirou/atropelou): "player" = jogador local,
  // outro valor = id do jogador remoto. null = ninguem (passeando).
  val aggroTargetId: String? = null,
  val sinceHitTimer: Float = 99f,
  val strafeDir: Float = 1f,
  // 2.6: NPC acompanhante sentado num carro (so existe neste cliente)
  val vehicleId: String? = null,
  val vehicleSeat: Int = -1,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is NpcState) return false
    return id == other.id
  }

  override fun hashCode(): Int = id.hashCode()
}

enum class ShopCategory {
  RESTAURANT,
  MARKET,
  DRINKS,
  WEAPONS,
  CLOTHES,
  CARS,
  HOUSES,
  BANK,
  HEALTH,
  EDUCATION,
  HOTEL,
  FUEL,
  REPAIR,
  POLICE,
}

/** Acao especial de um item de loja/servico (2.4). */
enum class ShopAction {
  NONE, HEAL, COURSE, HOTEL_SLEEP, BANK_DEPOSIT, BANK_WITHDRAW,
  FUEL, REPAIR, CLOTHES, CAR, HOUSE, WEAPON_SKIN, FINE,
}

data class ShopItem(
  val id: String,
  val name: String,
  val description: String,
  val price: Int,
  val hungerRestore: Float,
  val healthRestore: Float = 0f,
  val isDrink: Boolean = false,
  val weapon: WeaponKind = WeaponKind.NONE,
  val ammoPack: Int = 0,
  val action: ShopAction = ShopAction.NONE,
  val targetId: String = "",
  val amount: Int = 0,
)

data class ShopDefinition(
  val id: String,
  val name: String,
  val subtitle: String,
  val category: ShopCategory,
  val clerkName: String,
  val clerkGreeting: String,
  val doorPosition: Vec3,
  val clerkPosition: Vec3,
  val interiorBounds: AABB,
  val items: List<ShopItem>,
)

data class InventoryItem(
  val item: ShopItem,
  val quantity: Int,
)

sealed class ContextualAction {
  data object None : ContextualAction()
  /** seat: 0 = motorista, >=1 = passageiro (2.6). Lado do carro decide. */
  data class EnterVehicle(
    val vehicleId: String,
    val vehicleName: String,
    val seat: Int = 0,
  ) : ContextualAction()
  data class ExitVehicle(val vehicleId: String) : ContextualAction()
  data class TalkShopClerk(val shopId: String, val shopName: String, val clerkName: String) : ContextualAction()
  data class SitOnBench(val benchId: String) : ContextualAction()
  data class StandUpFromBench(val benchId: String) : ContextualAction()
  data class UseInteractPoint(val pointId: String, val label: String) : ContextualAction()
}

enum class InteractKind {
  ELEVATOR_CALL,
  JOB_DESK,
  SLEEP_BED,
  EAT_TABLE,
  DOOR,
  HOUSE_SIGN,
  GARAGE,
}

/** Ponto de interacao do mundo (elevador, emprego, cama, mesa). */
data class InteractPoint(
  val id: String,
  val label: String,
  val kind: InteractKind,
  val position: Vec3,
  val radius: Float = 2.6f,
  val targetId: String = "",
)

enum class MaterialKind(val shaderId: Int) {
  MATTE_PLASTER(0),
  ASPHALT_ROAD(1),
  BUILDING_WINDOWS(2),
  CAR_METALLIC(3),
  GLASS_STOREFRONT(4),
  EMISSIVE_NEON(5),
  GRASS_FOLIAGE(6),
  PLAZA_TILE(7),
  WOOD_BARK(8),
}

data class WorldBoxPrimitive(
  val x: Float,
  val y: Float,
  val z: Float,
  val sx: Float,
  val sy: Float,
  val sz: Float,
  val color: FloatArray,
  val material: MaterialKind,
  val yawDeg: Float = 0f,
  val emissiveStrength: Float = 0f,
  val hasCollider: Boolean = true,
  val blocksCamera: Boolean = true,
)

data class RemotePlayerState(
  val id: String,
  val username: String,
  val position: Vec3,
  val targetPosition: Vec3 = position,
  val yawDeg: Float = 0f,
  val targetYawDeg: Float = yawDeg,
  val posture: PlayerPosture = PlayerPosture.IDLE,
  val animTime: Float = 0f,
  val isInVehicle: Boolean = false,
  /** 2.6: carro/banco do jogador remoto (null/-1 = cliente antigo ou a pe). */
  val vehicleId: String? = null,
  val vehicleSeat: Int = -1,
  val vehicleKind: VehicleKind? = null,
  val vehicleSpeed: Float = 0f,
  val vehicleColorRgb: FloatArray = floatArrayOf(0.95f, 0.78f, 0.18f),
  val shirtColorRgb: FloatArray = floatArrayOf(0.24f, 0.56f, 0.86f),
  val lastChatMessage: String? = null,
  val chatTimer: Float = 0f,
  /** Falando no chat de voz por proximidade agora (2.5). */
  val isSpeaking: Boolean = false,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is RemotePlayerState) return false
    return id == other.id &&
      username == other.username &&
      position == other.position &&
      yawDeg == other.yawDeg &&
      posture == other.posture &&
      isInVehicle == other.isInVehicle &&
      vehicleId == other.vehicleId &&
      vehicleSeat == other.vehicleSeat &&
      lastChatMessage == other.lastChatMessage
  }

  override fun hashCode(): Int = id.hashCode()
}

data class ProjectedNametag(
  val playerId: String,
  val username: String,
  val chatMessage: String? = null,
  val normX: Float,
  val normY: Float,
  val isHostile: Boolean = false,
  val isSpeaking: Boolean = false,
)

/** Rastro visual de um tiro (linha emissiva curta entre atirador e alvo). */
data class TracerEffect(
  val from: Vec3,
  val to: Vec3,
  val timer: Float,
)

data class HudSnapshot(
  val playerName: String = "RedPlayer",
  val cash: Int = 500,
  val health: Float = 100f,
  val hunger: Float = 86f,
  val posture: PlayerPosture = PlayerPosture.IDLE,
  val isSprinting: Boolean = false,
  val isCrouching: Boolean = false,
  val isProne: Boolean = false,
  val isInVehicle: Boolean = false,
  /** 2.6: HUD pode esconder gas/freio/volante quando passageiro. */
  val isPassenger: Boolean = false,
  val vehicleSeat: Int = -1,
  val vehicleSeatCount: Int = 0,
  val vehiclePassengerCount: Int = 0,
  val vehicleName: String = "",
  val vehicleSpeedKmh: Int = 0,
  val contextualAction: ContextualAction = ContextualAction.None,
  val currentAreaName: String = "Praça Central - Redland",
  val playerX: Float = 0f,
  val playerZ: Float = 15.5f,
  val playerYawDeg: Float = 180f,
  val cameraYawDeg: Float = 0f,
  val minimapShops: List<MinimapMarker> = emptyList(),
  val minimapVehicles: List<MinimapMarker> = emptyList(),
  val minimapNpcs: List<MinimapMarker> = emptyList(),
  val minimapRemotePlayers: List<MinimapMarker> = emptyList(),
  val inventory: List<InventoryItem> = emptyList(),
  val graphicsPreset: GraphicsPreset = GraphicsPreset.MEDIO,
  /** 2.8: modo Automático (governador adaptativo) ligado; preset = teto. */
  val graphicsAuto: Boolean = true,
  val motionBlurEnabled: Boolean = true,
  val motionBlurIntensity: Float = 0.5f,
  val fps: Int = 60,
  val toastMessage: String? = null,
  val multiplayerStatus: MultiplayerStatus = MultiplayerStatus.DISCONNECTED,
  val multiplayerStatusDetail: String? = null,
  val multiplayerPingMs: Int = 0,
  val onlineCount: Int = 1,
  val roomCode: String? = null,
  val currentRoom: String = "",
  val remotePlayers: List<RemotePlayerState> = emptyList(),
  val chatMessages: List<ChatMessage> = emptyList(),
  val elevatorLabel: String? = null,
  val elevatorPanelOpen: Boolean = false,
  val elevatorFloor: Int = 0,
  val isSwimming: Boolean = false,
  val weaponName: String = "Sem arma",
  val ammo: Int = 0,
  val hasWeapon: Boolean = false,
  // 2.4
  val bankBalance: Int = 0,
  val outfitId: String = "casual",
  val ownedHouseName: String? = null,
  val vehicleFuel: Float = 100f,
  val vehicleNitro: Float = 100f,
  val vehicleDamage: Float = 0f,
  val isSportsCar: Boolean = false,
  // 2.5: chat de voz por proximidade
  val voiceMicOn: Boolean = false,
  val voiceNearbyCount: Int = 0,
  val voiceConnectedCount: Int = 0,
  val voiceUnavailable: Boolean = false,
)

data class MinimapMarker(
  val x: Float,
  val z: Float,
  val kind: MarkerKind,
)

enum class MarkerKind {
  SHOP,
  VEHICLE,
  NPC,
  MONUMENT,
  REMOTE_PLAYER,
  CITY,
  HOUSE,
  HOME,
  DEALERSHIP,
}

/** Fases da maquina de estados do elevador do Residencial Redland (2.2). */
enum class ElevatorPhase {
  IDLE_CLOSED,
  OPENING,
  OPEN,
  CLOSING,
  MOVING,
}

/** Estado do elevador exposto ao renderer/HUD a cada frame. */
data class ElevatorState(
  val floor: Int = 0,
  val targetFloor: Int = 0,
  val phase: ElevatorPhase = ElevatorPhase.IDLE_CLOSED,
  val doorOpen: Float = 0f,
  val cabinCenter: Vec3 = ElevatorLayout.dockCenter(0),
  val displayFloor: Float = 0f,
  // 2.3: deslocamento VERTICAL da viagem (a cabine nunca anda em XZ;
  // ela some do hall de origem com portas fechadas e reaparece no destino)
  val rideOffsetY: Float = 0f,
)

/**
 * Geometria fixa do elevador: cabine unica que atraca em 3 halls
 * (terreo no lobby, 3o andar corredor, 5o andar apartamento). A entrada
 * da cabine fica sempre no lado oeste (-X). Na viagem (2.3) a cabine
 * fechada sobe/desce na vertical dentro do poco (sem movimento em XZ
 * visivel) e so reaparece no dock de destino com as portas fechadas.
 */
object ElevatorLayout {
  val floors = listOf(0, 3, 5)
  const val CABIN_HALF_X = 1.6f
  const val CABIN_HALF_Z = 1.6f
  const val CABIN_HEIGHT = 3.1f
  const val DOOR_HALF_Z = 0.95f

  fun dockCenter(floor: Int): Vec3 = when (floor) {
    3 -> Vec3(49.5f, 0f, 46f)
    5 -> Vec3(32.6f, 0f, 46f)
    else -> Vec3(9.6f, 0f, 46f)
  }

  fun floorLabel(floor: Int): String = when (floor) {
    0 -> "Térreo"
    3 -> "3º andar"
    5 -> "5º andar • Apartamento"
    else -> "${floor}º andar"
  }
}

/** Roupa comprável (2.4): skin+tint do modelo skinned do jogador. */
data class OutfitDef(
  val id: String, val name: String, val price: Int,
  val skin: String, val tintR: Float, val tintG: Float, val tintB: Float,
)
object OutfitCatalog {
  val all = listOf(
    OutfitDef("casual", "Casual Preto", 0, "criminal-masculine", 0.82f, 0.82f, 0.88f),
    OutfitDef("esportivo", "Esportivo Neon", 450, "skater-masculine", 0.55f, 1.10f, 0.75f),
    OutfitDef("praia", "Praia Tropical", 600, "skater-masculine", 1.15f, 0.85f, 0.45f),
    OutfitDef("terno", "Terno Executivo", 1800, "criminal-masculine", 0.45f, 0.48f, 0.62f),
    OutfitDef("policial", "Uniforme Policial", 1200, "adventurer", 0.45f, 0.60f, 1.05f),
    OutfitDef("luxo", "Luxo Dourado", 3500, "cyborg-feminine", 1.25f, 1.02f, 0.45f),
  )
  fun byId(id: String): OutfitDef = all.firstOrNull { it.id == id } ?: all[0]
}

/** Skin de arma comprável (2.4). */
data class WeaponSkinDef(
  val id: String, val name: String, val price: Int,
  val r: Float, val g: Float, val b: Float, val emissive: Float = 0f,
)
object WeaponSkinCatalog {
  val all = listOf(
    WeaponSkinDef("padrao", "Padrão Grafite", 0, 0.12f, 0.12f, 0.14f),
    WeaponSkinDef("dourada", "Dourada Real", 2500, 0.95f, 0.72f, 0.20f, 0.25f),
    WeaponSkinDef("neon", "Neon Rosa", 1500, 1.0f, 0.25f, 0.75f, 0.85f),
    WeaponSkinDef("camuflada", "Camuflada Militar", 900, 0.30f, 0.42f, 0.24f),
    WeaponSkinDef("gelo", "Gelo Cristal", 1800, 0.55f, 0.85f, 1.0f, 0.45f),
  )
  fun byId(id: String): WeaponSkinDef = all.firstOrNull { it.id == id } ?: all[0]
}

/** Carro do catalogo RedMotors Luxo (2.4). */
data class CarCatalogDef(
  val id: String, val name: String, val kind: VehicleKind,
  val price: Int, val topSpeedKmh: Int, val luxury: Boolean,
)
object CarCatalog {
  val all = listOf(
    CarCatalogDef("hatch_esportivo", "Hatch Esportivo R", VehicleKind.HATCHBACK, 12000, 180, false),
    CarCatalogDef("sedan_esportivo", "Sedan Esportivo GT", VehicleKind.SPORT_COUPE, 22000, 220, true),
    CarCatalogDef("suv_luxo", "SUV Luxo Platinum", VehicleKind.LUXURY_SUV, 38000, 200, true),
    CarCatalogDef("corrida", "Corrida RedF1", VehicleKind.RACE, 55000, 300, true),
    CarCatalogDef("corrida_futuro", "Corrida Futuro X", VehicleKind.RACE_FUTURE, 80000, 330, true),
  )
  fun byId(id: String): CarCatalogDef? = all.firstOrNull { it.id == id }
}

/** Casa a venda (2.4). door = porta, bed = cama, garage = vaga. */
data class HouseDef(
  val id: String, val name: String, val city: String, val price: Int,
  val door: Vec3, val bed: Vec3, val garage: Vec3,
)
