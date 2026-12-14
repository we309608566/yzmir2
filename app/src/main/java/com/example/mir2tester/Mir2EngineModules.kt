package com.example.mir2tester

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference

enum class EngineState { BOOT, LOGIN, SERVER_SELECT, CHARACTER_SELECT, CHARACTER_CREATE, GATE_ANIMATION, ANNOUNCEMENT, WORLD_LOADING, IN_WORLD, PAUSED, STOPPED }
enum class SessionMode { LOCAL_SIMULATION, SINGLE_PLAYER_M2, LAN_HOST, LAN_CLIENT, PATCH_DUAL_SOURCE }
enum class RenderLayer(val order: Int) { GROUND(0), GROUND_OBJECTS(1), ACTORS_AND_LOOT(2), FOREGROUND_OCCLUSION(3), EFFECTS(4), HUD(5) }

data class EngineMessage(val type: String, val payload: Map<String, String> = emptyMap(), val createdAtMillis: Long = System.currentTimeMillis())

class InProcessMessageBus {
    private val queue = ConcurrentLinkedQueue<EngineMessage>()
    fun post(message: EngineMessage) { queue.offer(message) }
    fun poll(): EngineMessage? = queue.poll()
    fun drain(consumer: (EngineMessage) -> Unit, limit: Int = 512) {
        var count = 0
        while (count++ < limit) { val message = poll() ?: break; consumer(message) }
    }
    fun pendingCount(): Int = queue.size
}

interface EngineModule { fun start(); fun update(deltaSeconds: Float); fun stop() }

class Mir2EngineStateMachine(initial: EngineState = EngineState.BOOT) {
    private val current = AtomicReference(initial)
    fun state(): EngineState = current.get()
    fun transition(next: EngineState): Boolean {
        val from = current.get()
        val allowed = when (from) {
            EngineState.BOOT -> setOf(EngineState.LOGIN, EngineState.STOPPED)
            EngineState.LOGIN -> setOf(EngineState.SERVER_SELECT, EngineState.CHARACTER_SELECT, EngineState.STOPPED)
            EngineState.SERVER_SELECT -> setOf(EngineState.LOGIN, EngineState.CHARACTER_SELECT, EngineState.STOPPED)
            EngineState.CHARACTER_SELECT -> setOf(EngineState.CHARACTER_CREATE, EngineState.GATE_ANIMATION, EngineState.WORLD_LOADING, EngineState.LOGIN, EngineState.STOPPED)
            EngineState.CHARACTER_CREATE -> setOf(EngineState.CHARACTER_SELECT, EngineState.STOPPED)
            EngineState.GATE_ANIMATION -> setOf(EngineState.ANNOUNCEMENT, EngineState.WORLD_LOADING, EngineState.CHARACTER_SELECT, EngineState.STOPPED)
            EngineState.ANNOUNCEMENT -> setOf(EngineState.WORLD_LOADING, EngineState.CHARACTER_SELECT, EngineState.STOPPED)
            EngineState.WORLD_LOADING -> setOf(EngineState.IN_WORLD, EngineState.CHARACTER_SELECT, EngineState.STOPPED)
            EngineState.IN_WORLD -> setOf(EngineState.PAUSED, EngineState.LOGIN, EngineState.STOPPED)
            EngineState.PAUSED -> setOf(EngineState.IN_WORLD, EngineState.STOPPED)
            EngineState.STOPPED -> emptySet()
        }
        return next in allowed && current.compareAndSet(from, next)
    }
}

interface Mir2SessionAdapter {
    val mode: SessionMode
    fun send(message: EngineMessage): Boolean
    fun close()
}
class LocalSimulationSession(private val bus: InProcessMessageBus) : Mir2SessionAdapter {
    override val mode = SessionMode.LOCAL_SIMULATION
    override fun send(message: EngineMessage): Boolean { bus.post(message); return true }
    override fun close() {}
}

interface Mir2ResourceProvider {
    fun readBytes(relativePath: String, maxBytes: Long): ByteArray
    fun existsCaseInsensitive(relativePath: String): Boolean
}

data class SpriteRenderSpec(
    val imageIndex: Int, val x: Float, val y: Float,
    val scaleX: Float = 1f, val scaleY: Float = 1f,
    val anchorX: Float = 0.5f, val anchorY: Float = 1f,
    val depth: Float = 0f, val projection2p5D: Float = 0f
)
data class SceneDrawCommand(val layer: RenderLayer, val sprite: SpriteRenderSpec, val stableOrder: Long = 0L)
interface Mir2SceneRenderer {
    fun beginFrame(viewWidth: Int, viewHeight: Int, cameraX: Float, cameraY: Float)
    fun submit(command: SceneDrawCommand)
    fun endFrame()
}
interface Mir2GlRenderer : Mir2SceneRenderer {
    fun onSurfaceCreated()
    fun onSurfaceChanged(width: Int, height: Int)
    fun release()
}
interface Mir2AudioEngine { fun playEffect(resourcePath: String, volume: Float = 1f); fun stopAll() }

data class WorldMonster(val id: Long, val name: String, var hp: Int, val maxHp: Int, val x: Int, val y: Int, val dropItemId: String)
data class WorldLoot(val id: Long, val itemId: String, val x: Int, val y: Int)

/** Deterministic local combat/loot model; rendering and persistence consume its events/state. */
class Mir2LocalWorld(private val bus: InProcessMessageBus) {
    private val monsters = LinkedHashMap<Long, WorldMonster>()
    private val loot = LinkedHashMap<Long, WorldLoot>()
    private val inventory = LinkedHashMap<String, Int>()
    private var nextId = 1L

    @Synchronized fun spawnTestMonster(x: Int, y: Int): WorldMonster {
        val monster = WorldMonster(nextId++, "稻草人", 30, 30, x, y, "straw_doll_core")
        monsters[monster.id] = monster
        bus.post(EngineMessage("monster.spawn", mapOf("id" to monster.id.toString())))
        return monster
    }
    @Synchronized fun attack(monsterId: Long, damage: Int = 10): Boolean {
        val monster = monsters[monsterId] ?: return false
        if (damage <= 0 || monster.hp <= 0) return false
        monster.hp = (monster.hp - damage).coerceAtLeast(0)
        bus.post(EngineMessage("combat.damage", mapOf("id" to monsterId.toString(), "hp" to monster.hp.toString())))
        if (monster.hp == 0) {
            monsters.remove(monsterId)
            val item = WorldLoot(nextId++, monster.dropItemId, monster.x, monster.y)
            loot[item.id] = item
            bus.post(EngineMessage("monster.killed", mapOf("id" to monsterId.toString(), "lootId" to item.id.toString())))
        }
        return true
    }
    @Synchronized fun pickUp(lootId: Long): Boolean {
        val item = loot.remove(lootId) ?: return false
        inventory[item.itemId] = (inventory[item.itemId] ?: 0) + 1
        bus.post(EngineMessage("loot.picked", mapOf("itemId" to item.itemId, "count" to inventory[item.itemId].toString())))
        return true
    }
    @Synchronized fun monsters(): List<WorldMonster> = monsters.values.toList()
    @Synchronized fun loot(): List<WorldLoot> = loot.values.toList()
    @Synchronized fun inventory(): Map<String, Int> = inventory.toMap()
}
