package com.example.mir2tester;

/** Depth comparison for isometric actors and tile objects. */
public final class Mir2SceneDepth {
    private Mir2SceneDepth() {}

    /**
     * An actor is painted before an object only when its exact X+Y depth is
     * not behind that object's tile diagonal. Do not floor actor depth.
     */
    public static boolean actorBeforeObject(float actorX, float actorY, int objectTileX, int objectTileY) {
        return actorX + actorY <= objectTileX + objectTileY;
    }
}
