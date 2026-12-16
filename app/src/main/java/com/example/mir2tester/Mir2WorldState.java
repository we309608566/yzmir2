package com.example.mir2tester;

import android.os.SystemClock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Thread-safe current-map actor registry, keyed by the Delphi Recog id. */
public final class Mir2WorldState {
    private static final Map<Integer, Mir2WorldActor> ACTORS = new LinkedHashMap<>();

    private Mir2WorldState() {}

    public static synchronized void update(int id, int x, int y, int direction,
                                           int feature, int status, String name, int action) {
        long now = SystemClock.uptimeMillis();
        Mir2WorldActor actor = ACTORS.get(id);
        if (actor == null) {
            actor = new Mir2WorldActor(id, x, y, direction, feature, status, name);
            ACTORS.put(id, actor);
            if (action != 10) actor.update(x, y, direction, feature, status, name, action, now);
        } else {
            actor.update(x, y, direction, feature, status, name, action, now);
        }
    }

    public static synchronized void updateAction(int id, int x, int y, int direction, int action) {
        Mir2WorldActor actor = ACTORS.get(id);
        if (actor == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (action == 31) actor.setAction(action, now); // Delphi SM_STRUCK keeps the current tile and facing.
        else actor.update(x, y, direction, actor.feature, actor.status, actor.name, action, now);
    }

    public static synchronized void updateFeature(int id, int feature, int featureEx) {
        Mir2WorldActor actor = ACTORS.get(id);
        if (actor == null) return;
        actor.feature = feature;
        actor.featureEx = featureEx;
    }

    public static synchronized void updateName(int id, String name) {
        Mir2WorldActor actor = ACTORS.get(id);
        if (actor != null && name != null && !name.isEmpty()) actor.name = name;
    }

    public static synchronized void updateStatus(int id, int status) {
        Mir2WorldActor actor = ACTORS.get(id);
        if (actor != null) actor.status = status;
    }

    public static synchronized void remove(int id) {
        ACTORS.remove(id);
    }

    public static synchronized List<Mir2WorldActor> snapshot() {
        return new ArrayList<>(ACTORS.values());
    }

    public static synchronized void clear() {
        ACTORS.clear();
    }
}
