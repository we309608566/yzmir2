package com.example.mir2tester

import org.junit.Assert.*
import org.junit.Test

class Mir2EngineModulesTest {
    @Test fun preWorldFlowRequiresExplicitSceneTransitions() {
        val machine = Mir2EngineStateMachine()
        assertTrue(machine.transition(EngineState.LOGIN))
        assertTrue(machine.transition(EngineState.SERVER_SELECT))
        assertTrue(machine.transition(EngineState.CHARACTER_SELECT))
        assertTrue(machine.transition(EngineState.GATE_ANIMATION))
        assertTrue(machine.transition(EngineState.ANNOUNCEMENT))
        assertTrue(machine.transition(EngineState.WORLD_LOADING))
        assertTrue(machine.transition(EngineState.IN_WORLD))
        assertFalse(machine.transition(EngineState.BOOT))
    }

    @Test fun localCombatProducesLootAndPickupUpdatesInventory() {
        val bus = InProcessMessageBus()
        val world = Mir2LocalWorld(bus)
        val monster = world.spawnTestMonster(12, 18)

        assertTrue(world.attack(monster.id, 10))
        assertEquals(20, monster.hp)
        assertTrue(world.attack(monster.id, 20))
        assertTrue(world.monsters().isEmpty())

        val loot = world.loot().single()
        assertEquals(monster.dropItemId, loot.itemId)
        assertTrue(world.pickUp(loot.id))
        assertTrue(world.loot().isEmpty())
        assertEquals(1, world.inventory()[monster.dropItemId])
        assertFalse(world.pickUp(loot.id))
    }

    @Test fun messageBusDrainsInFifoOrderAndHonorsLimit() {
        val bus = InProcessMessageBus()
        bus.post(EngineMessage("one"))
        bus.post(EngineMessage("two"))
        bus.post(EngineMessage("three"))
        val received = mutableListOf<String>()

        bus.drain({ received.add(it.type) }, 2)
        assertEquals(listOf("one", "two"), received)
        assertEquals(1, bus.pendingCount())
        assertEquals("three", bus.poll()?.type)
    }
}
