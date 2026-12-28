package com.goodcontent.deathsdoor.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.DoubleSupplier;

/** Mutable current-life state, accessed on the authoritative server thread only. */
public final class BodyState {
    public static final String ROOT_TAG = "deaths_door:body";
    private boolean atDoor;
    private long healingLockedUntil;
    public static final int HEARTBEAT_WINDOW_TICKS = 600;
    private long heartbeatUntil;
    private long nextMaimId = 1;
    private boolean sparseMaimIds;
    private final List<Maim> activeMaims = new ArrayList<>();
    private final List<TreatmentRecord> treatmentHistory = new ArrayList<>();
    private List<TreatmentRecord> historySnapshot;
    private final List<Long> traumaExpiries = new ArrayList<>();

    public boolean atDoor() { return atDoor; }
    public long healingLockedUntil() { return healingLockedUntil; }
    public boolean healingLocked(long now) { return atDoor && now < healingLockedUntil; }
    public int heartbeatRemainingTicks(long now) {
        return atDoor ? (int) Math.max(0, Math.min(HEARTBEAT_WINDOW_TICKS, heartbeatUntil - now)) : 0;
    }
    /** Called only after native damage admission established actual HP or absorption loss. */
    public void refreshHeartbeat(long now) { if (atDoor) heartbeatUntil = now + HEARTBEAT_WINDOW_TICKS; }
    public List<Maim> activeMaims() { return List.copyOf(activeMaims); }
    public List<TreatmentRecord> treatmentHistory() {
        if (historySnapshot == null) historySnapshot = List.copyOf(treatmentHistory);
        return historySnapshot;
    }
    public double treatmentSeconds(long now, BodyTuning tuning) {
        return BodyRules.treatmentSeconds(count(Region.LEFT_ARM) + count(Region.RIGHT_ARM), traumaCount(now), tuning);
    }
    public List<Long> traumaExpiries() { return List.copyOf(traumaExpiries); }
    public int count(Region region) { return (int) activeMaims.stream().filter(m -> m.region() == region).count(); }

    public void enterDoor(long now) { enterDoor(now, BodyTuning.DEFAULT); }
    public void enterDoor(long now, BodyTuning tuning) {
        if (atDoor) return;
        atDoor = true;
        healingLockedUntil = now + tuning.healingLockTicks();
        refreshHeartbeat(now);
    }
    public void exitDoor() { atDoor = false; healingLockedUntil = 0; heartbeatUntil = 0; }
    /** Read-only eligibility. A request or a heal event must not leave Door by itself. */
    public boolean canHeal(long now) { return !healingLocked(now); }
    /** Commit only after the actual native write produced positive own HP gain. */
    public boolean commitHealing(long now, double actualOwnGain) {
        if (!atDoor || !Double.isFinite(actualOwnGain) || actualOwnGain <= 0 || !canHeal(now)) return false;
        exitDoor();
        return true;
    }
    /** Legacy pure/body API; runtime health writes use observed commitHealing instead. */
    public boolean tryHeal(long now) {
        if (!canHeal(now)) return false;
        exitDoor();
        return true;
    }
    public Maim addMaim(Region region, MaimType type, long now) {
        if (sparseMaimIds || !usableId(nextMaimId)) {
            // Only malformed/extreme saves need hole-filling instead of the normal monotonic counter.
            sparseMaimIds = true;
            var allocated = allocatedIds();
            while (usableId(nextMaimId) && allocated.contains(nextMaimId)) nextMaimId++;
            if (!usableId(nextMaimId)) nextMaimId = firstUnusedId(allocated);
        }
        Maim maim = new Maim(nextMaimId++, region, type, now);
        activeMaims.add(maim);
        return maim;
    }
    public Optional<TreatmentRecord> cureOldest(Region region, MaimType type, String itemId, long now) {
        Optional<Maim> target = activeMaims.stream().filter(m -> m.region() == region && m.type() == type)
            .min(Comparator.comparingLong(Maim::tick).thenComparingLong(Maim::id));
        return target.map(maim -> cure(maim, itemId, now));
    }
    public Optional<TreatmentRecord> cureExact(long id, Region region, MaimType type, String itemId, long now) {
        return activeMaims.stream().filter(maim -> maim.id() == id && maim.region() == region && maim.type() == type)
            .findFirst().map(maim -> cure(maim, itemId, now));
    }
    private TreatmentRecord cure(Maim maim, String itemId, long now) {
        var record = new TreatmentRecord(maim.id(), maim.region(), maim.type(), itemId, now);
        activeMaims.remove(maim);
        treatmentHistory.add(record);
        historySnapshot = null;
        return record;
    }
    private Set<Long> allocatedIds() {
        var ids = new HashSet<Long>();
        activeMaims.forEach(maim -> ids.add(maim.id()));
        treatmentHistory.forEach(record -> ids.add(record.maimId()));
        return ids;
    }
    private static boolean usableId(long id) { return id > 0 && id < Long.MAX_VALUE; }
    private static long firstUnusedId(Set<Long> ids) {
        long id = 1;
        while (ids.contains(id)) id++;
        return id;
    }
    public void addTrauma(long now) { addTrauma(now, BodyTuning.DEFAULT); }
    public void addTrauma(long now, BodyTuning tuning) {
        expireTrauma(now);
        traumaExpiries.add(now + tuning.traumaLifetimeTicks());
    }
    public double armReduction(long now, BodyTuning tuning) {
        return BodyRules.armReduction(count(Region.LEFT_ARM) + count(Region.RIGHT_ARM), traumaCount(now), tuning);
    }
    public int traumaCount(long now) { return (int) traumaExpiries.stream().filter(expiry -> expiry > now).count(); }
    public boolean expireTrauma(long now) { return traumaExpiries.removeIf(expiry -> expiry <= now); }

    /** The caller already established HP-consuming accepted damage. Absorption-only hits never call this. */
    public HitResult resolveHit(boolean reachesZero, Region region, MaimType type, long now,
                                DoubleSupplier deathRoll, BodyTuning tuning) {
        if (!atDoor) {
            if (!reachesZero) return HitResult.HEALTH_DAMAGE;
            enterDoor(now, tuning);
            addMaim(region, type, now);
            return HitResult.ENTERED_DOOR;
        }
        double chance = BodyRules.deathProbability(activeMaims.size(), count(Region.HEAD), tuning);
        if (chance >= 1 || (chance > 0 && deathRoll.getAsDouble() < chance)) return HitResult.FINAL_DEATH;
        addMaim(region, type, now);
        return HitResult.MAIMED;
    }
    public enum HitResult { HEALTH_DAMAGE, ENTERED_DOOR, MAIMED, FINAL_DEATH }

    public void clear() {
        exitDoor(); activeMaims.clear(); treatmentHistory.clear(); historySnapshot = null;
        traumaExpiries.clear(); nextMaimId = 1; sparseMaimIds = false;
    }
    public BodyState copy() {
        BodyState copy = new BodyState();
        copy.atDoor = atDoor; copy.healingLockedUntil = healingLockedUntil; copy.heartbeatUntil = heartbeatUntil;
        copy.nextMaimId = nextMaimId; copy.sparseMaimIds = sparseMaimIds;
        copy.activeMaims.addAll(activeMaims); copy.treatmentHistory.addAll(treatmentHistory); copy.traumaExpiries.addAll(traumaExpiries);
        return copy;
    }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 1); tag.putBoolean("atDoor", atDoor); tag.putLong("healingLockedUntil", healingLockedUntil);
        tag.putLong("heartbeatUntil", heartbeatUntil);
        tag.putLong("nextMaimId", nextMaimId);
        ListTag maims = new ListTag();
        for (Maim m : activeMaims) { CompoundTag entry = entry(m.id(), m.region(), m.type(), m.tick()); maims.add(entry); }
        tag.put("activeMaims", maims);
        ListTag history = new ListTag();
        for (TreatmentRecord r : treatmentHistory) {
            CompoundTag entry = entry(r.maimId(), r.region(), r.type(), r.tick());
            entry.putString("itemId", r.itemId()); history.add(entry);
        }
        tag.put("treatmentHistory", history);
        tag.putLongArray("traumaExpiries", traumaExpiries);
        return tag;
    }
    private static CompoundTag entry(long id, Region region, MaimType type, long tick) {
        CompoundTag entry = new CompoundTag(); entry.putLong("id", id); entry.putString("region", region.name());
        entry.putString("type", type.name()); entry.putLong("tick", tick); return entry;
    }
    public static BodyState load(CompoundTag tag, long now) {
        BodyState state = new BodyState();
        state.atDoor = tag.getBoolean("atDoor"); state.healingLockedUntil = tag.getLong("healingLockedUntil");
        state.heartbeatUntil = state.atDoor ? tag.getLong("heartbeatUntil") : 0;
        ListTag active = tag.getList("activeMaims", Tag.TAG_COMPOUND);
        ListTag history = tag.getList("treatmentHistory", Tag.TAG_COMPOUND);
        var ids = new SavedMaimIds(active, history);
        for (Tag raw : active) {
            CompoundTag entry = (CompoundTag) raw;
            try {
                Region region = Region.valueOf(entry.getString("region"));
                MaimType type = MaimType.valueOf(entry.getString("type"));
                state.activeMaims.add(new Maim(ids.claim(entry), region, type, entry.getLong("tick")));
            } catch (IllegalArgumentException ignored) { /* Unrecognized future region/type must not corrupt other bodily records. */ }
        }
        for (Tag raw : history) {
            CompoundTag entry = (CompoundTag) raw;
            try {
                Region region = Region.valueOf(entry.getString("region"));
                MaimType type = MaimType.valueOf(entry.getString("type"));
                String item = entry.getString("itemId");
                // Repair duplicate positive IDs as before; don't invent a completed treatment
                // from a row that never recorded its maim or medicine.
                if (!entry.contains("id", Tag.TAG_LONG) || entry.getLong("id") <= 0 || item.isBlank()) continue;
                state.treatmentHistory.add(new TreatmentRecord(ids.claim(entry), region, type, item, entry.getLong("tick")));
            } catch (IllegalArgumentException ignored) { /* Other readable history survives unknown future entries. */ }
        }
        long savedNext = tag.getLong("nextMaimId");
        long next = Math.max(usableId(savedNext) ? savedNext : 1, ids.maximum + 1);
        state.sparseMaimIds = !usableId(next);
        state.nextMaimId = state.sparseMaimIds ? firstUnusedId(ids.used) : next;
        for (long expiry : tag.getLongArray("traumaExpiries")) if (expiry > now) state.traumaExpiries.add(expiry);
        return state;
    }

    private static final class SavedMaimIds {
        final Set<Long> reserved = new HashSet<>(), used = new HashSet<>();
        long repair = 1, maximum;
        SavedMaimIds(ListTag active, ListTag history) {
            for (var rows : List.of(active, history)) for (Tag raw : rows) {
                long id = readId((CompoundTag) raw);
                if (usableId(id)) reserved.add(id);
            }
        }
        long claim(CompoundTag entry) {
            long id = readId(entry);
            if (!usableId(id) || !used.add(id)) {
                while (reserved.contains(repair)) repair++;
                id = repair++;
                used.add(id);
            }
            maximum = Math.max(maximum, id);
            return id;
        }
        private static long readId(CompoundTag entry) { return entry.contains("id", Tag.TAG_LONG) ? entry.getLong("id") : 0; }
    }
}
