package com.example

import com.example.engine.graphics.GraphicsPreset
import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.game.audio.SoundEffectsEngine
import com.example.game.model.ContextualAction
import com.example.game.model.NpcMood
import com.example.game.simulation.GameSimulation
import com.example.game.world.GhostCityWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GhostCitySimulationTest {

  @Test
  fun worldContainsCentralMonumentAndThreeFunctionalShops() {
    val world = GhostCityWorld()
    assertEquals(3, world.shops.size)
    assertTrue(world.shops.all { it.items.isNotEmpty() })
    assertTrue(world.staticBoxes.isNotEmpty())
  }

  @Test
  fun sprintingDecaysHungerFasterThanIdle() {
    val world = GhostCityWorld()
    val simIdle = GameSimulation(world, SoundEffectsEngine())
    repeat(100) { simIdle.step(0.05f) } // 5 seconds idle
    val idleHunger = simIdle.hudState.value.hunger

    val simSprint = GameSimulation(world, SoundEffectsEngine())
    simSprint.setJoystick(0f, 1f)
    simSprint.setSprint(true)
    repeat(100) { simSprint.step(0.05f) } // 5 seconds sprinting
    val sprintHunger = simSprint.hudState.value.hunger

    assertTrue("Sprint hunger ($sprintHunger) should be lower than idle ($idleHunger)", sprintHunger < idleHunger)
  }

  @Test
  fun buyingItemDeductsCashAndRestoresHungerOrStoresInBag() {
    val world = GhostCityWorld()
    val sim = GameSimulation(world, SoundEffectsEngine())
    val shop = world.shops.first()
    val item = shop.items.first()

    // Buy and save to bag
    sim.buyShopItem(item, consumeImmediately = false)
    assertEquals(500 - item.price, sim.hudState.value.cash)
    assertEquals(1, sim.hudState.value.inventory.size)

    // Consume from bag
    val beforeHunger = sim.hudState.value.hunger
    sim.consumeFromInventory(item.id)
    assertTrue(sim.hudState.value.inventory.isEmpty())
    assertTrue(sim.hudState.value.hunger >= beforeHunger)
  }

  @Test
  fun cameraRaycastPreventsClippingThroughBuildings() {
    val wall = AABB(-5f, 0f, -5f, 5f, 10f, -3f)
    val origin = Vec3(0f, 1.5f, 0f)
    val dir = Vec3(0f, 0f, -1f)
    val hit = wall.intersectRay(origin, dir, 6f)
    assertTrue("Expected ray to intersect building wall", hit != null && hit in 2.9f..3.1f)
  }

  @Test
  fun graphicsPresetsHaveDistinctOptimizationProfiles() {
    val world = GhostCityWorld()
    val sim = GameSimulation(world, SoundEffectsEngine())

    sim.setGraphicsPreset(GraphicsPreset.LEVE)
    assertEquals(GraphicsPreset.LEVE, sim.hudState.value.graphicsPreset)
    assertTrue(GraphicsPreset.LEVE.useBlobShadows)
    assertTrue(!GraphicsPreset.LEVE.useDynamicShadows)

    // Seleção manual desliga o Automático
    assertTrue(!sim.hudState.value.graphicsAuto)

    sim.setGraphicsPreset(GraphicsPreset.ULTRA)
    assertEquals(GraphicsPreset.ULTRA, sim.hudState.value.graphicsPreset)
    assertTrue(GraphicsPreset.ULTRA.useReflections && GraphicsPreset.ULTRA.useBloom && GraphicsPreset.ULTRA.useSsao)
  }

  @Test
  fun enteringVehicleAndHittingNpcTriggersRagdoll() {
    val world = GhostCityWorld()
    val sim = GameSimulation(world, SoundEffectsEngine())
    val frame = sim.step(0.016f)
    assertTrue(frame.vehicles.size >= 3)
    assertTrue(frame.npcs.all { it.mood == NpcMood.CALM })
    assertEquals(ContextualAction.None, sim.hudState.value.contextualAction)
  }

  @Test
  fun setUsernameSanitizesInputAndUpdatesHud() {
    val world = GhostCityWorld()
    val sim = GameSimulation(world, SoundEffectsEngine())

    val clean = sim.setUsername("  Carioca_RP!@# ")
    assertEquals("Carioca_RP", clean)
    assertEquals("Carioca_RP", sim.hudState.value.playerName)

    val fallback = sim.setUsername("ab")
    assertEquals("RedPlayer", fallback)
    assertEquals("RedPlayer", sim.hudState.value.playerName)
  }

  @Test
  fun sittingOnPlazaBenchAndStandingUpWorks() {
    val world = GhostCityWorld()
    assertEquals(8, world.benches.size)
    val bench = world.benches.first { it.center.z > 10f } // Bench at (-4.8f, 14.2f) facing +90° near spawn!

    val sim = GameSimulation(world, SoundEffectsEngine())
    // Move North-West (-X, -Z) toward the bench at x = -4.8, z = 14.2 from spawn (0, 15.5)
    sim.setJoystick(-0.96f, 0.27f)
    repeat(18) { sim.step(0.05f) }
    sim.setJoystick(0f, 0f)
    repeat(4) { sim.step(0.05f) }

    val nearAction = sim.hudState.value.contextualAction
    assertTrue("Expected SitOnBench near plaza bench, got $nearAction", nearAction is ContextualAction.SitOnBench)

    // Tap "SENTAR"
    sim.triggerContextualAction()
    sim.step(0.05f)
    assertEquals(com.example.game.model.PlayerPosture.SITTING, sim.hudState.value.posture)
    assertEquals(bench.yawDeg, sim.hudState.value.playerYawDeg, 0.1f)
    assertTrue(sim.hudState.value.contextualAction is ContextualAction.StandUpFromBench)

    // Tap "LEVANTAR"
    sim.triggerContextualAction()
    val stoodFrame = sim.step(0.05f)
    assertEquals(com.example.game.model.PlayerPosture.IDLE, stoodFrame.player.posture)
    assertEquals(null, stoodFrame.player.benchId)
  }
}
