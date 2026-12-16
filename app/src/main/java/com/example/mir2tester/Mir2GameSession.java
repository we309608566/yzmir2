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
    public static volatile long actionResultSequence = 0L;
    public static volatile boolean lastActionAccepted = true;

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

    public static synchronized void restorePredictedPlayer(int x, int y, int dir) {
        playerX = x;
        playerY = y;
        direction = Math.max(0, Math.min(7, dir));
    }

    public static synchronized void reportActionResult(boolean accepted) {
        lastActionAccepted = accepted;
        actionResultSequence++;
    }

    /** Send a local CM_WALK/CM_RUN action to its target tile, as TActor.Run does. */
    public static boolean sendMove(boolean run, int targetX, int targetY, int dir) {
        Mir2Connection active = connection;
        if (active == null || playerX < 0 || playerY < 0) return false;
        boolean sent = active.sendGameMove(run, targetX, targetY, dir);
        if (sent) {
            playerX = targetX;
            playerY = targetY;
            direction = Math.max(0, Math.min(7, dir));
        }
        return sent;
    }

    /** Direction-only CM_TURN is sent when the requested tile is blocked. */
    public static boolean sendTurn(int x, int y, int dir) {
        Mir2Connection active = connection;
        if (active == null || x < 0 || y < 0) return false;
        boolean sent = active.sendGameTurn(x, y, dir);
        if (sent) direction = Math.max(0, Math.min(7, dir));
        return sent;
    }

    public static synchronized void reset() {
        playerId = -1;
        playerX = -1;
        playerY = -1;
        direction = 4;
        lastActionAccepted = true;
        actionResultSequence++;
        updateSequence++;
    }
}
