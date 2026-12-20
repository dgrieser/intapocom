package dev.intapocom;

import java.util.ArrayList;
import java.util.List;

/** A single tile can address a camera or a saved set of cameras. */
interface TalkTarget {
    String id();
    String name();
    TileStyle style();
    List<Camera> members(List<Camera> cameras);

    default String label() {
        return this instanceof CameraGroup ? "Group · " + name() : name();
    }

    static List<TalkTarget> ordered(List<Camera> cameras, List<CameraGroup> groups) {
        List<TalkTarget> targets = new ArrayList<>(cameras);
        // Groups are stored in display order, with their index in the combined grid.
        for (CameraGroup group : groups) {
            targets.add(Math.min(group.position(), targets.size()), group);
        }
        return targets;
    }
}
