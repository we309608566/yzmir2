package com.example.mir2tester;

/**
 * Depth comparison matching the Delphi PlayScn row painter.
 * Objects and actors are submitted in increasing map-Y rows; X only orders
 * items within a row and is not added to the depth key.
 */
public final class Mir2SceneDepth {
    private Mir2SceneDepth() {}

    /** Same-row objects are painted first; the actor is then painted over them. */
    public static boolean actorBeforeObject(float actorMapY, int objectTileY) {
        return actorMapY < objectTileY;
    }
}
