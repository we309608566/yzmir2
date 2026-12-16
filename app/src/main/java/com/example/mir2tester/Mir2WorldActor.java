package com.example.mir2tester;

/** One server-described actor in the current map, with Delphi-style tile action interpolation. */
public final class Mir2WorldActor {
    public final int id;
    public volatile int x, y, direction, feature, status, featureEx;
    public volatile String name = "";
    public volatile int action = 10;
    public volatile int fromX, fromY, targetX, targetY;
    public volatile long actionStartedAt, moveStartedAt;
    public volatile long moveDurationMs = 720L;
    public volatile boolean moving;

    Mir2WorldActor(int id, int x, int y, int direction, int feature, int status, String name) {
        this(id, x, y, direction, feature, status, name, android.os.SystemClock.uptimeMillis());
    }

    Mir2WorldActor(int id, int x, int y, int direction, int feature, int status, String name, long now) {
        this.id = id;
        this.x = this.fromX = this.targetX = x;
        this.y = this.fromY = this.targetY = y;
        this.direction = direction & 7;
        this.feature = feature;
        this.status = status;
        if (name != null) this.name = name;
        actionStartedAt = now;
    }

    synchronized void update(int x, int y, int direction, int feature, int status,
                             String name, int action, long now) {
        this.feature = feature;
        this.status = status;
        this.direction = direction & 7;
        if (name != null && !name.isEmpty()) this.name = name;
        if (action == 11 || action == 13 || action == 9) {
            int steps = action == 13 && race() == 0 ? 2 : 1;
            int dx = deltaX(this.direction);
            int dy = deltaY(this.direction);
            if (action == 9) { dx = -dx; dy = -dy; } // SM_BACKSTEP shifts opposite the facing direction.
            this.fromX = this.x;
            this.fromY = this.y;
            this.targetX = x;
            this.targetY = y;
            if (this.fromX == this.targetX && this.fromY == this.targetY) {
                this.fromX = x - dx * steps;
                this.fromY = y - dy * steps;
            }
            this.x = x;
            this.y = y;
            this.action = action;
            this.actionStartedAt = now;
            this.moveStartedAt = now;
            this.moveDurationMs = 720L;
            this.moving = true;
            return;
        }
        this.x = this.fromX = this.targetX = x;
        this.y = this.fromY = this.targetY = y;
        this.action = action;
        this.moving = false;
        this.actionStartedAt = now;
    }

    synchronized void setAction(int action, int direction, long now) {
        this.action = action;
        this.direction = direction & 7;
        this.moving = false;
        this.actionStartedAt = now;
    }

    public void setMoveDurationMs(long duration) {
        if (duration > 0) this.moveDurationMs = duration;
    }

    public float renderX(long now) {
        if (!moving) return x;
        float p = Math.min(1f, Math.max(0f, (now - moveStartedAt) / (float) moveDurationMs));
        return fromX + (targetX - fromX) * p;
    }

    public float renderY(long now) {
        if (!moving) return y;
        float p = Math.min(1f, Math.max(0f, (now - moveStartedAt) / (float) moveDurationMs));
        return fromY + (targetY - fromY) * p;
    }

    public int animationAction(long now) {
        return moving && now - moveStartedAt < moveDurationMs ? action : (moving ? 10 : action);
    }

    public long animationStartTime(long now) {
        if (moving && now - moveStartedAt < moveDurationMs) return moveStartedAt;
        if (moving) return moveStartedAt + moveDurationMs;
        return actionStartedAt;
    }

    public int appearance() { return (feature >>> 16) & 0xffff; }
    public boolean blocksMovement() {
        return action != 32 && action != 33 && action != 34;
    }

    public int race() { return feature & 0xff; }
    public int weapon() { return (feature >>> 8) & 0xff; }
    public int hair() { return (feature >>> 16) & 0xff; }
    public int dress() { return (feature >>> 24) & 0xff; }
    public int sex() { return dress() & 1; }
    public int bodyFileIndex() { return (dress() - sex()) / 2; }
    public int weaponFileIndex() { return (weapon() - sex()) / 2; }

    private static int deltaX(int direction) {
        switch (direction & 7) {
            case 1: case 2: case 3: return 1;
            case 5: case 6: case 7: return -1;
            default: return 0;
        }
    }
    private static int deltaY(int direction) {
        switch (direction & 7) {
            case 3: case 4: case 5: return 1;
            case 0: case 1: case 7: return -1;
            default: return 0;
        }
    }
}
