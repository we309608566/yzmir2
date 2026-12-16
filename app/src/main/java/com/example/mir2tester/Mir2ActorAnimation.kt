package com.example.mir2tester

/**
 * Player frame addressing ported from jootm2/frontend/actor/actorData.mjs
 * (HA + actionFrames) and ActorSprite.mjs (PLAYER_SEG).
 */
object Mir2ActorAnimation {
    enum class Action(val start: Int, val frames: Int, val skip: Int, val frameTimeMs: Int) {
        STAND(0, 4, 4, 200),
        WALK(64, 6, 2, 90),
        RUN(128, 6, 2, 120),
        ATTACK(200, 6, 2, 85),
        HEAVY_HIT(264, 6, 2, 90),
        BIG_HIT(328, 8, 0, 70),
        FIRE_HIT_READY(192, 6, 4, 70),
        SPELL(392, 6, 2, 60),
        SITDOWN(456, 2, 0, 300),
        STRUCK(472, 3, 5, 70),
        DIE(536, 4, 4, 120)
    }

    /** Returns the frame inside a 600-frame human appearance block (0..599). */
    fun frameIndex(
        nowMs: Long,
        action: Action,
        direction: Int,
        actionStartedAtMs: Long = nowMs,
        phaseMs: Long = 0L
    ): Int {
        val dir = ((direction % 8) + 8) % 8
        val start = action.start + dir * (action.frames + action.skip)
        val elapsed = (nowMs - if (action == Action.STAND) -phaseMs else actionStartedAtMs).coerceAtLeast(0L)
        val frame = when (action) {
            Action.DIE -> ((elapsed / action.frameTimeMs).toInt()).coerceAtMost(action.frames - 1)
            else -> ((elapsed / action.frameTimeMs).toInt() % action.frames)
        }
        return start + frame
    }
}
