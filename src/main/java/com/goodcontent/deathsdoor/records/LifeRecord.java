package com.goodcontent.deathsdoor.records;

import java.util.*;

/** World-owned one-current-life state plus completed bests. Pure policy, independent of Minecraft. */
public final class LifeRecord {
    UUID lifeId = UUID.randomUUID();
    boolean partial, eligible = true, finalized, containedDeath;
    final double[] values = new double[10], bests = new double[10];
    final int[] milestoneIds = new int[10], reachedTiers = new int[10];
    LifeRecap latest;
    public LifeRecord(boolean partial) { this.partial = partial; }
    public UUID lifeId() { return lifeId; }
    public LifeRecap latest() { return latest; }
    public double value(LifeMetric metric) { return values[metric.ordinal()]; }
    public void invalidate() { if (!finalized) eligible = false; }
    public void add(LifeMetric metric, double amount) {
        if (finalized || !Double.isFinite(amount) || amount <= 0) return;
        int i = metric.ordinal(); values[i] = Math.min((double) Long.MAX_VALUE, values[i] + amount);
        milestoneIds[i] = Math.max(milestoneIds[i], metric.tier(values[i]));
    }
    public void level(int level) { if (!finalized && level > values[1]) { values[1] = level; milestoneIds[1] = LifeMetric.XP_LEVEL.tier(level); } }
    public void nextLife() {
        lifeId = UUID.randomUUID(); partial = false; eligible = true; finalized = false; containedDeath = false;
        Arrays.fill(values, 0); Arrays.fill(milestoneIds, 0);
    }
    void respawnAfterDeath(java.util.function.BooleanSupplier arenaFallback) {
        if (finalized) nextLife();
        else if (containedDeath) containedDeath = false;
        else if (!arenaFallback.getAsBoolean()) nextLife();
    }
    public LifeRecap freeze() {
        if (finalized) return latest;
        List<Double> frozenValues = list(values), previous = list(bests);
        latest = new LifeRecap(LifeRecap.VERSION, lifeId, partial, eligible, frozenValues, previous,
                partial || !eligible ? List.of() : LifeRecap.cardsFor(frozenValues, previous));
        finalized = true; // Freeze BEFORE updating bests. Repeated finalization returns the exact same DTO.
        if (!partial && eligible) for (int i = 0; i < 10; i++) {
            bests[i] = Math.max(bests[i], values[i]);
            reachedTiers[i] = Math.max(reachedTiers[i], milestoneIds[i]);
        }
        return latest;
    }
    static List<Double> list(double[] values) { return Arrays.stream(values).boxed().toList(); }
}
