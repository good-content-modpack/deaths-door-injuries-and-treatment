package com.goodcontent.deathsdoor.network;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-thread ownership of an explicitly opened inspection view, indexed by viewer and subject. */
final class BodyInspectionViews {
    private final Map<UUID, UUID> targets = new HashMap<>();
    private final Map<UUID, Set<UUID>> bySubject = new HashMap<>();

    void show(UUID viewer, UUID subject) {
        UUID previous = targets.put(viewer, subject);
        if (subject.equals(previous)) return;
        if (previous != null) removeViewer(previous, viewer);
        bySubject.computeIfAbsent(subject, ignored -> new HashSet<>()).add(viewer);
    }

    boolean viewing(UUID viewer, UUID subject) { return subject.equals(targets.get(viewer)); }

    void close(UUID viewer) {
        UUID subject = targets.remove(viewer);
        if (subject != null) removeViewer(subject, viewer);
    }

    boolean close(UUID viewer, UUID subject) {
        if (!targets.remove(viewer, subject)) return false;
        removeViewer(subject, viewer);
        return true;
    }

    void clear() { targets.clear(); bySubject.clear(); }

    List<UUID> viewersOf(UUID subject) {
        Set<UUID> viewers = bySubject.get(subject);
        return viewers == null ? List.of() : List.copyOf(viewers);
    }

    List<UUID> removeSubject(UUID subject) {
        Set<UUID> viewers = bySubject.remove(subject);
        if (viewers == null) return List.of();
        for (UUID viewer : viewers) targets.remove(viewer, subject);
        return List.copyOf(viewers);
    }

    private void removeViewer(UUID subject, UUID viewer) {
        Set<UUID> viewers = bySubject.get(subject);
        if (viewers != null && viewers.remove(viewer) && viewers.isEmpty()) bySubject.remove(subject);
    }
}
