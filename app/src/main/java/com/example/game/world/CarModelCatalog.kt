package com.example.game.world

/** GERADO por tools/convert_cars.py — nao editar a mao.
 * Carros Quaternius CC0 (sedan/taxi/esportivos/hatch/suv/policia/corrida) + Kenney (ambulancia/van/entrega/caminhao/bombeiros): body recentrado em XZ com base y=0 e
 * rodas separadas com pivo na origem, para girar/esterçar. Frente = +Z.
 * wheelX/wheelY/wheelFrontZ/wheelBackZ sao os pivos das rodas no
 * espaco do body (rodas em (+-wheelX, wheelY, wheelFrontZ/wheelBackZ)).
 * Desenhar o body em y=+groundClearance para as rodas alinharem nos arcos. */
data class CarModelSpec(
  val bodyModel: String,
  val wheelLeftModel: String,
  val wheelRightModel: String,
  val wheelX: Float,
  val wheelY: Float,
  val wheelFrontZ: Float,
  val wheelBackZ: Float,
  val length: Float,
  val width: Float,
  val height: Float,
  val groundClearance: Float,
)

object CarModelCatalog {
  val specs: Map<String, CarModelSpec> = mapOf(
    "sedan" to CarModelSpec("car-sedan-body.rgm", "car-sedan-wheel-left.rgm", "car-sedan-wheel-right.rgm", 0.734f, 0.327f, 1.215f, -1.270f, 4.300f, 1.920f, 1.470f, 0.000f),
    "taxi" to CarModelSpec("car-taxi-body.rgm", "car-taxi-wheel-left.rgm", "car-taxi-wheel-right.rgm", 0.733f, 0.310f, 1.243f, -1.299f, 4.400f, 1.920f, 1.550f, 0.000f),
    "sedan-sports" to CarModelSpec("car-sedan-sports-body.rgm", "car-sedan-sports-wheel-left.rgm", "car-sedan-sports-wheel-right.rgm", 0.759f, 0.297f, 1.288f, -1.359f, 4.300f, 1.900f, 1.320f, 0.000f),
    "hatchback-sports" to CarModelSpec("car-hatchback-sports-body.rgm", "car-hatchback-sports-wheel-left.rgm", "car-hatchback-sports-wheel-right.rgm", 0.764f, 0.298f, 1.235f, -1.147f, 3.950f, 1.900f, 1.380f, 0.000f),
    "suv" to CarModelSpec("car-suv-body.rgm", "car-suv-wheel-left.rgm", "car-suv-wheel-right.rgm", 0.732f, 0.353f, 1.408f, -1.337f, 4.500f, 2.000f, 1.650f, 0.000f),
    "police" to CarModelSpec("car-police-body.rgm", "car-police-wheel-left.rgm", "car-police-wheel-right.rgm", 0.781f, 0.322f, 1.409f, -1.421f, 4.600f, 1.950f, 1.450f, 0.000f),
    "ambulance" to CarModelSpec("car-ambulance-body.rgm", "car-ambulance-wheel-left.rgm", "car-ambulance-wheel-right.rgm", 0.384f, 0.384f, 1.624f, -1.389f, 5.100f, 1.920f, 2.048f, 0.256f),
    "van" to CarModelSpec("car-van-body.rgm", "car-van-wheel-left.rgm", "car-van-wheel-right.rgm", 0.384f, 0.384f, 1.285f, -1.203f, 4.500f, 1.920f, 1.536f, 0.192f),
    "delivery" to CarModelSpec("car-delivery-body.rgm", "car-delivery-wheel-left.rgm", "car-delivery-wheel-right.rgm", 0.384f, 0.384f, 1.624f, -0.918f, 5.100f, 1.920f, 1.920f, 0.192f),
    "truck" to CarModelSpec("car-truck-body.rgm", "car-truck-wheel-left.rgm", "car-truck-wheel-right.rgm", 0.384f, 0.384f, 1.470f, -1.221f, 4.900f, 1.920f, 1.472f, 0.192f),
    "firetruck" to CarModelSpec("car-firetruck-body.rgm", "car-firetruck-wheel-left.rgm", "car-firetruck-wheel-right.rgm", 0.512f, 0.384f, 1.553f, -1.068f, 5.500f, 1.920f, 1.920f, 0.256f),
    "suv-luxury" to CarModelSpec("car-suv-luxury-body.rgm", "car-suv-luxury-wheel-left.rgm", "car-suv-luxury-wheel-right.rgm", 0.732f, 0.353f, 1.439f, -1.367f, 4.600f, 2.000f, 1.650f, 0.000f),
    "race" to CarModelSpec("car-race-body.rgm", "car-race-wheel-left.rgm", "car-race-wheel-right.rgm", 0.756f, 0.308f, 1.434f, -1.439f, 4.500f, 1.950f, 1.320f, 0.000f),
    "race-future" to CarModelSpec("car-race-future-body.rgm", "car-race-future-wheel-left.rgm", "car-race-future-wheel-right.rgm", 0.756f, 0.308f, 1.466f, -1.471f, 4.600f, 1.950f, 1.320f, 0.000f),
  )
}
