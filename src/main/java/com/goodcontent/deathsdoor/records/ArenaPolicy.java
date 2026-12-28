package com.goodcontent.deathsdoor.records;

import java.util.Objects;
import java.util.function.Predicate;

final class ArenaPolicy<T> {
    private record Rules<T>(Predicate<T> participant, Predicate<T> collectionSuspended) {}
    private record Override<T>(T actor, boolean participant, boolean collectionSuspended, Override<T> parent) {}
    private volatile Rules<T> rules = new Rules<>(ignored -> false, ignored -> false);
    private final ThreadLocal<Override<T>> overrides = new ThreadLocal<>();

    void install(Predicate<T> participant, Predicate<T> collectionSuspended) {
        rules = new Rules<>(Objects.requireNonNull(participant), Objects.requireNonNull(collectionSuspended));
    }

    private Override<T> find(T actor) {
        for (var binding = overrides.get(); binding != null; binding = binding.parent)
            if (binding.actor == actor) return binding;
        return null;
    }

    boolean participant(T actor) {
        var binding = find(actor);
        return binding == null ? rules.participant.test(actor) : binding.participant;
    }

    boolean collectionSuspended(T actor) {
        var binding = find(actor);
        return binding == null ? rules.collectionSuspended.test(actor) : binding.collectionSuspended;
    }

    void withFixture(T actor, boolean participant, boolean collectionSuspended, Runnable action) {
        var parent = overrides.get();
        overrides.set(new Override<>(actor, participant, collectionSuspended, parent));
        try { action.run(); }
        finally { if (parent == null) overrides.remove(); else overrides.set(parent); }
    }
}
