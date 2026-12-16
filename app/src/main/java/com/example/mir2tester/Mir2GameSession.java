package com.example.mir2tester;

/** Shared live session state while the login activity hands the scene to the game view. */
public final class Mir2GameSession {
    private Mir2GameSession() {}

    public static volatile Mir2Connection connection;
    public static volatile int playerId = -1;
    public static volatile int playerX = -1;
    public static volatile int playerY = -1;
    public static volatile int direction = 4;
    public static volatile long updateSequence = 0L;

    public static synchronized void attach(Mir2Connection value) {
        connection = value;
    }

    public static synchronized void updatePlayer(int id, int x, int y, int dir) {
        if (playerId >= 0 && id >= 0 && playerId != id) return;
        if (id >= 0) playerId = id;
        playerX = x;
        playerY = y;
        direction = Math.max(0, Math.min(7, dir));
        updateSequence++;
    }

    /** Send the last server-authoritative tile coordinates, matching Delphi TActor.SendMsg. */
    public static boolean sendMove(boolean run, int dir) {
        Mir2Connection active = connection;
        int x = playerX;
        int y = playerY;
        if (active == null || x < 0 || y < 0) return false;
        return active.sendGameMove(run, x, y, dir);
    }

    public static synchronized void reset() {
        playerId = -1;
        playerX = -1;
        playerY = -1;
        direction = 4;
        updateSequence++;
    }
}
