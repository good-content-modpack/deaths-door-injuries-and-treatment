package com.goodcontent.deathsdoor.records;

import com.goodcontent.deathsdoor.RevivalMod;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import com.mojang.logging.LogUtils;
import java.util.*;

/** A damaged player row is kept for recovery without discarding adjacent lives or awarding from it. */
public final class LifeRecordsData extends SavedData {
    private static final int SCHEMA = 1;
    private static final String QUARANTINE = "quarantine";
    private final Map<UUID, LifeRecord> players = new HashMap<>();
    private ListTag quarantine = new ListTag();
    private final Set<UUID> quarantinedPlayers = new HashSet<>();
    private CompoundTag unreadableRoot;
    public static LifeRecordsData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(LifeRecordsData::load, LifeRecordsData::new, RevivalMod.MOD_ID + "_life_records");
    }
    public LifeRecord find(UUID player) { return players.get(player); }
    public LifeRecord getOrCreate(UUID player, boolean partial) {
        LifeRecord old = players.get(player);
        if (old != null) return old;
        LifeRecord created = new LifeRecord(partial || quarantinedPlayers.contains(player));
        players.put(player, created); setDirty(); return created;
    }
    public static LifeRecordsData load(CompoundTag tag) {
        LifeRecordsData data = new LifeRecordsData();
        if (!tag.contains("schema", Tag.TAG_INT) || tag.getInt("schema") != SCHEMA
                || !(tag.get("players") instanceof ListTag entries)
                || !entries.isEmpty() && entries.getElementType() != Tag.TAG_COMPOUND) {
            LogUtils.getLogger().warn("Death's Door life records root is unreadable; preserving it and collecting no durable records");
            data.unreadableRoot = tag.copy();
            return data;
        }
        if (tag.get(QUARANTINE) instanceof ListTag old && (old.isEmpty() || old.getElementType() == Tag.TAG_COMPOUND)) {
            data.quarantine = old.copy();
            for (Tag raw : old) data.rememberQuarantinedPlayer((CompoundTag) raw);
        }
        int repaired = 0, rejected = 0;
        for (Tag raw : entries) {
            CompoundTag entry = (CompoundTag) raw;
            try {
                UUID uuid = entry.getUUID("player");
                LifeRecord record = readPlayer(entry);
                if (data.players.putIfAbsent(uuid, record) != null) throw new IllegalArgumentException("Duplicate player");
                if (entry.getBoolean("eligible") != record.eligible
                        || !Arrays.equals(entry.getIntArray("reachedTiers"), record.reachedTiers)) repaired++;
            } catch (IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException bad) {
                data.quarantine.add(entry.copy());
                data.rememberQuarantinedPlayer(entry);
                rejected++;
            }
        }
        if (repaired > 0 || rejected > 0) {
            LogUtils.getLogger().warn("Death's Door life records loaded with {} repaired and {} quarantined player rows", repaired, rejected);
            data.setDirty();
        }
        return data;
    }
    private void rememberQuarantinedPlayer(CompoundTag entry) {
        if (entry.hasUUID("player")) quarantinedPlayers.add(entry.getUUID("player"));
    }
    private static LifeRecord readPlayer(CompoundTag entry) {
        LifeRecord record = new LifeRecord(readFlag(entry, "partial"));
        record.lifeId = entry.getUUID("life");
        record.eligible = readFlag(entry, "eligible");
        record.finalized = readFlag(entry, "finalized");
        record.containedDeath = readFlag(entry, "containedDeath");
        readCounters(entry.getList("values", Tag.TAG_DOUBLE), record.values);
        readCounters(entry.getList("bests", Tag.TAG_DOUBLE), record.bests);
        int[] milestones = entry.getIntArray("milestones"), reached = entry.getIntArray("reachedTiers");
        if (milestones.length != 10 || reached.length != 10) throw new IllegalArgumentException("Milestone length");
        for (int i = 0; i < 10; i++) {
            LifeMetric metric = LifeMetric.values()[i];
            if (milestones[i] != metric.tier(record.values[i])) throw new IllegalArgumentException("Milestone value");
            record.milestoneIds[i] = milestones[i];
            if (reached[i] < 0 || reached[i] > 3) throw new IllegalArgumentException("Reached tier");
            record.reachedTiers[i] = metric.tier(record.bests[i]);
        }
        if (entry.contains("recap")) record.latest = readRecap(entry.getCompound("recap"));
        if (record.finalized) {
            if (record.latest == null || !record.latest.lifeId().equals(record.lifeId)
                    || !record.latest.values().equals(LifeRecord.list(record.values)) || record.latest.partial() != record.partial
                    || record.eligible && !record.latest.eligible()) throw new IllegalArgumentException("Inconsistent frozen recap");
            // Older mode changes could invalidate the stored flag after this recap was frozen.
            record.eligible = record.latest.eligible();
        }
        return record;
    }
    private static boolean readFlag(CompoundTag entry, String key) {
        if (!entry.contains(key, Tag.TAG_BYTE) || (entry.getByte(key) != 0 && entry.getByte(key) != 1))
            throw new IllegalArgumentException("Missing/invalid life records flag: " + key);
        return entry.getBoolean(key);
    }
    @Override public CompoundTag save(CompoundTag tag) {
        if (unreadableRoot != null) return unreadableRoot.copy();
        tag.putInt("schema", SCHEMA); ListTag entries = new ListTag();
        players.forEach((uuid, record) -> {
            CompoundTag e = new CompoundTag(); e.putUUID("player", uuid); e.putUUID("life", record.lifeId);
            e.putBoolean("partial", record.partial); e.putBoolean("eligible", record.eligible); e.putBoolean("finalized", record.finalized); e.putBoolean("containedDeath", record.containedDeath);
            e.put("values", counters(LifeRecord.list(record.values))); e.put("bests", counters(LifeRecord.list(record.bests)));
            e.putIntArray("milestones", record.milestoneIds); e.putIntArray("reachedTiers", record.reachedTiers);
            if (record.latest != null) e.put("recap", writeRecap(record.latest)); entries.add(e);
        });
        tag.put("players", entries);
        if (!quarantine.isEmpty()) tag.put(QUARANTINE, quarantine.copy());
        return tag;
    }
    private static ListTag counters(List<Double> values) { ListTag list = new ListTag(); values.forEach(v -> list.add(DoubleTag.valueOf(v))); return list; }
    private static void readCounters(ListTag list, double[] destination) {
        if (list.size() != 10) throw new IllegalArgumentException("Counter length");
        for (int i = 0; i < 10; i++) { double value = list.getDouble(i); LifeRecap.check(value); destination[i] = value; }
    }
    public static CompoundTag writeRecap(LifeRecap recap) {
        CompoundTag tag = new CompoundTag(); tag.putInt("version", recap.version()); tag.putUUID("life", recap.lifeId());
        tag.putBoolean("partial", recap.partial()); tag.putBoolean("eligible", recap.eligible());
        tag.put("values", counters(recap.values())); tag.put("bests", counters(recap.previousBests()));
        ListTag cards = new ListTag();
        for (LifeRecap.Card card : recap.cards()) {
            CompoundTag c = new CompoundTag(); c.putInt("metric", card.metric().ordinal()); c.putInt("tier", card.milestoneTier());
            c.putIntArray("badges", card.badges().stream().mapToInt(Enum::ordinal).toArray()); cards.add(c);
        }
        tag.put("cards", cards); return tag;
    }
    public static LifeRecap readRecap(CompoundTag tag) {
        double[] values = new double[10], bests = new double[10];
        readCounters(tag.getList("values", Tag.TAG_DOUBLE), values); readCounters(tag.getList("bests", Tag.TAG_DOUBLE), bests);
        ListTag raw = tag.getList("cards", Tag.TAG_COMPOUND); if (raw.size() > 3) throw new IllegalArgumentException("Card bound");
        List<LifeRecap.Card> cards = new ArrayList<>();
        for (Tag t : raw) {
            CompoundTag c = (CompoundTag) t; LifeMetric metric = LifeMetric.values()[c.getInt("metric")];
            int[] ids = c.getIntArray("badges"); if (ids.length > 5) throw new IllegalArgumentException("Badge bound");
            List<LifeRecap.Badge> badges = Arrays.stream(ids).mapToObj(i -> LifeRecap.Badge.values()[i]).toList();
            cards.add(new LifeRecap.Card(metric, values[metric.ordinal()], bests[metric.ordinal()], badges, c.getInt("tier")));
        }
        return new LifeRecap(tag.getInt("version"), tag.getUUID("life"), readFlag(tag, "partial"), readFlag(tag, "eligible"), LifeRecord.list(values), LifeRecord.list(bests), cards);
    }
}
