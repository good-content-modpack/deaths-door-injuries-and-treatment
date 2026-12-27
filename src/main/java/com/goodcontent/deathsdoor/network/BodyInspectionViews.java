package com.goodcontent.deathsdoor.network;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-thread ownership of an explicitly opened inspection view. */
final class BodyInspectionViews {
    private final Map<UUID, UUID> targets = new HashMap<>();

    void show(UUID viewer, UUID subject) { targets.put(viewer, subject); }
    boolean viewing(UUID viewer, UUID subject) { return subject.equals(targets.get(viewer)); }
    void close(UUID viewer) { targets.remove(viewer); }
    boolean close(UUID viewer, UUID subject) { return targets.remove(viewer, subject); }
    void clear() { targets.clear(); }

    List<UUID> viewersOf(UUID subject) {
        var viewers = new ArrayList<UUID>();
        targets.forEach((viewer, target) -> { if (subject.equals(target)) viewers.add(viewer); });
        return viewers;
    }

    List<UUID> removeSubject(UUID subject) {
        var closed = new ArrayList<UUID>();
        targets.entrySet().removeIf(entry -> {
            if (!subject.equals(entry.getValue())) return false;
            closed.add(entry.getKey());
            return true;
        });
        return closed;
    }
}
