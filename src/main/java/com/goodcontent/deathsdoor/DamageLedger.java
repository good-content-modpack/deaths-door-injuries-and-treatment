package com.goodcontent.deathsdoor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import java.util.ArrayDeque;
import java.util.Deque;

/** Per-life accepted-hit accounting at the actual Player.actuallyHurt call sites. */
public final class DamageLedger {
    private static final String KEY = "deaths_door:damage_ledger";
    private static final ThreadLocal<Deque<Frame>> FRAMES = ThreadLocal.withInitial(ArrayDeque::new);
    private DamageLedger() {}

    private static final class Frame {
        final ServerPlayer player;
        final float incoming, healthBefore, maxHealthBefore;
        float admitted, unabsorbed, applied;
        double absorbed, healthLost;
        boolean accepted, committed;
        HealthDebit pendingWrite;
        Frame(ServerPlayer player, float incoming) {
            this.player = player; this.incoming = incoming;
            healthBefore = player.getHealth(); maxHealthBefore = player.getMaxHealth();
        }
    }

    public record Summary(long hits, double incoming, double mitigation, double absorption,
                          double applied, double healthLost, double unknown) {
        public Summary {
            hits = Math.max(0, hits);
            incoming = positive(incoming); mitigation = positive(mitigation); absorption = positive(absorption);
            applied = positive(applied); healthLost = positive(healthLost);
            if (!Double.isFinite(unknown)) unknown = 0;
        }
        public static Summary empty() { return new Summary(0, 0, 0, 0, 0, 0, 0); }
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("hits", hits); tag.putDouble("incoming", incoming);
            tag.putDouble("mitigation", mitigation); tag.putDouble("absorption", absorption);
            tag.putDouble("applied", applied); tag.putDouble("healthLost", healthLost);
            tag.putDouble("unknown", unknown);
            return tag;
        }
        public static Summary load(CompoundTag tag) {
            return new Summary(tag.getLong("hits"), tag.getDouble("incoming"), tag.getDouble("mitigation"),
                tag.getDouble("absorption"), tag.getDouble("applied"), tag.getDouble("healthLost"), tag.getDouble("unknown"));
        }
    }

    private static double positive(double value) { return Double.isFinite(value) && value > 0 ? value : 0; }
    static boolean accepts(double applied, double absorbed) { return positive(applied) > 0 || positive(absorbed) > 0; }

    /** Pure accumulation of the actual owned damage writes, not the outer hook's net player change. */
    static Summary accountHit(Summary old, float incoming, float admitted, float unabsorbed, float applied,
                              double absorbed, double lost) {
        if (!accepts(applied, absorbed)) return old;
        absorbed = positive(absorbed);
        double accepted = positive(applied), observedIncoming = positive(incoming);
        double mitigated = Math.max(0, positive(admitted) - (positive(unabsorbed) + absorbed));
        double unknown = observedIncoming - mitigated - absorbed - accepted;
        long hits = old.hits == Long.MAX_VALUE ? old.hits : old.hits + 1;
        return new Summary(hits, old.incoming + observedIncoming, old.mitigation + mitigated,
            old.absorption + absorbed, old.applied + accepted, old.healthLost + Math.min(positive(lost), accepted), old.unknown + unknown);
    }

    public static Summary snapshot(ServerPlayer player) { return Summary.load(player.getPersistentData().getCompound(KEY)); }
    public static void cloneLife(ServerPlayer old, ServerPlayer replacement, boolean death) {
        if (death) replacement.getPersistentData().remove(KEY);
        else replacement.getPersistentData().put(KEY, snapshot(old).save());
    }
    public static void begin(ServerPlayer player, float incoming) { FRAMES.get().push(new Frame(player, incoming)); }
    public static void admitted(ServerPlayer player, float amount) {
        Frame frame = current(player); if (frame != null) frame.admitted = amount;
    }
    public static void absorptionWritten(ServerPlayer player, float before, float after) {
        Frame frame = current(player);
        if (frame != null) frame.absorbed = positive((double) before - after);
    }
    public static boolean damaged(ServerPlayer player, float unabsorbed, float applied) {
        Frame frame = current(player);
        if (frame == null) return false;
        frame.unabsorbed = unabsorbed;
        frame.applied = (float) positive(applied);
        return frame.accepted = accepts(frame.applied, frame.absorbed);
    }
    /** Accepted damage, captured before bodily modifiers can change maximum HP. */
    public record AcceptedHit(float healthBefore, float maxHealthBefore, float hpDamage) {}
    public static AcceptedHit acceptedHit(ServerPlayer player) {
        Frame frame = current(player);
        return frame == null || !frame.accepted ? null
            : new AcceptedHit(frame.healthBefore, frame.maxHealthBefore, frame.applied);
    }

    static void damageHealth(ServerPlayer player, boolean enteringDoor, Runnable write) {
        Frame frame = current(player);
        if (frame == null || frame.applied <= 0 || frame.pendingWrite != null) { write.run(); return; }
        var debit = new HealthDebit(frame, enteringDoor);
        frame.pendingWrite = debit;
        try { write.run(); }
        finally { if (frame.pendingWrite == debit) frame.pendingWrite = null; }
    }

    static HealthDebit claimDamageHealth(ServerPlayer player) {
        Frame frame = current(player);
        if (frame == null) return null;
        HealthDebit debit = frame.pendingWrite;
        frame.pendingWrite = null;
        return debit;
    }

    static final class HealthDebit {
        private final Frame frame;
        private final boolean enteringDoor;
        private HealthDebit(Frame frame, boolean enteringDoor) { this.frame = frame; this.enteringDoor = enteringDoor; }
        void observe(float before, double ownDelta, boolean atDoor) {
            frame.healthLost = semanticHpLoss(frame.applied, before, ownDelta, atDoor, enteringDoor);
        }
    }
    public static void finish(ServerPlayer player) {
        Deque<Frame> stack = FRAMES.get();
        if (stack.isEmpty()) return;
        Frame frame = stack.pop();
        if (stack.isEmpty()) FRAMES.remove();
        if (frame.player != player) return;
        commit(player, frame);
    }
    /** FinalDeath occurs inside actuallyHurt, before its RETURN hook. Commit lethal damage once. */
    public static void commitCurrent(ServerPlayer player) {
        Frame frame = current(player); if (frame != null) commit(player, frame);
    }
    private static void commit(ServerPlayer player, Frame frame) {
        if (!frame.accepted || frame.committed) return;
        frame.committed = true;
        com.goodcontent.deathsdoor.records.LifeRecords.acceptedHpLoss(player, frame.healthLost);
        Summary next = accountHit(snapshot(player), frame.incoming, frame.admitted, frame.unabsorbed, frame.applied,
            frame.absorbed, frame.healthLost);
        player.getPersistentData().put(KEY, next.save());
    }
    /** HealthGate supplies only this write's change; a Door entry consumes bodily HP, not the sentinel. */
    static double semanticHpLoss(float accepted, float before, double ownDelta, boolean atDoor, boolean enteringDoor) {
        if (!Double.isFinite(ownDelta)) return 0;
        double lost = enteringDoor ? positive(before) : atDoor ? 0 : Math.min(positive(before), positive(-ownDelta));
        return Math.min(positive(accepted), lost);
    }
    private static Frame current(ServerPlayer player) {
        Deque<Frame> stack = FRAMES.get();
        Frame frame = stack.peek(); return frame != null && frame.player == player ? frame : null;
    }
}
