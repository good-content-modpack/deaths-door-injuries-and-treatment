package com.goodcontent.deathsdoor.records;

import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class LifeRecordsDataTest {
    @Test void restartPreservesCurrentLifeBestsReachedIdsAndBoundedLatest() {
        UUID player = UUID.randomUUID(); LifeRecordsData data = new LifeRecordsData();
        LifeRecord r = data.getOrCreate(player, false); r.level(30); r.add(LifeMetric.HP_LOST, 123); LifeRecap first = r.freeze();
        r.nextLife(); r.add(LifeMetric.MOB_KILLS, 7); UUID current = r.lifeId();
        LifeRecordsData loaded = LifeRecordsData.load(data.save(new CompoundTag()));
        LifeRecord restored = loaded.find(player);
        assertEquals(current, restored.lifeId()); assertEquals(first, restored.latest()); assertEquals(3, restored.reachedTiers[1]);
        LifeRecap next = restored.freeze(); assertEquals(7, next.value(LifeMetric.MOB_KILLS)); assertEquals(30, next.previousBests().get(1));
        CompoundTag saved = loaded.save(new CompoundTag());
        assertEquals(1, saved.getList("players", Tag.TAG_COMPOUND).size());
        assertFalse(saved.toString().contains("history"));
    }
    @Test void milestonesPersistSeparatelyAndNeverAwardAgain() {
        LifeRecord r = new LifeRecord(false); r.level(10); r.freeze(); assertEquals(1, r.reachedTiers[1]);
        r.nextLife(); r.level(10); LifeRecap repeated = r.freeze();
        assertFalse(repeated.cards().stream().anyMatch(c -> c.badges().contains(LifeRecap.Badge.MILESTONE)));
        r.nextLife(); r.level(30); LifeRecap higher = r.freeze();
        assertEquals(3, higher.cards().get(0).milestoneTier()); assertEquals(3, r.reachedTiers[1]);
        LifeRecord partial = new LifeRecord(true); partial.level(30); partial.freeze(); assertEquals(0, partial.reachedTiers[1]);
    }
    @Test void unknownSchemaAndNanResetOnlyRecords() {
        UUID player = UUID.randomUUID(); LifeRecordsData data = new LifeRecordsData(); data.getOrCreate(player, false).level(10);
        CompoundTag saved = data.save(new CompoundTag()); saved.putInt("schema", 999);
        assertNull(LifeRecordsData.load(saved).find(player));
        saved = data.save(new CompoundTag());
        CompoundTag entry = saved.getList("players", Tag.TAG_COMPOUND).getCompound(0);
        ListTag values = entry.getList("values", Tag.TAG_DOUBLE); values.set(0, DoubleTag.valueOf(Double.NaN));
        assertNull(LifeRecordsData.load(saved).find(player));
        assertNotNull(data.find(player), "Reset must not mutate source/native player/body state");
    }
    @Test void freezeSurvivesModeInvalidationAndRepairsPreviouslyWrittenMismatch() {
        UUID player = UUID.randomUUID(); LifeRecordsData data = new LifeRecordsData();
        LifeRecord r = data.getOrCreate(player, false); r.level(30); LifeRecap recap = r.freeze();
        r.invalidate();
        assertTrue(r.eligible);
        assertSame(recap, r.freeze());
        CompoundTag saved = data.save(new CompoundTag());
        saved.getList("players", Tag.TAG_COMPOUND).getCompound(0).putBoolean("eligible", false);
        LifeRecordsData loaded = LifeRecordsData.load(saved);
        assertEquals(recap, loaded.find(player).latest());
        assertTrue(loaded.find(player).eligible);
        assertTrue(loaded.save(new CompoundTag()).getList("players", Tag.TAG_COMPOUND).getCompound(0).getBoolean("eligible"));
    }
    @Test void respawnHonoursCommittedDeathWithoutConsultingChangedArenaMembership() {
        LifeRecord world = new LifeRecord(false); LifeRecap recap = world.freeze();
        world.respawnAfterDeath(() -> { throw new AssertionError("world death was already committed"); });
        assertNotEquals(recap.lifeId(), world.lifeId());
        assertSame(recap, world.latest());
        LifeRecord arena = new LifeRecord(false); arena.containedDeath = true; UUID sameLife = arena.lifeId();
        arena.respawnAfterDeath(() -> { throw new AssertionError("Arena death was already contained"); });
        assertEquals(sameLife, arena.lifeId());
        assertFalse(arena.containedDeath);
    }
    @Test void corruptRowsQuarantineWithoutLosingAnotherPlayersRecap() {
        UUID valid = UUID.randomUUID(), missing = UUID.randomUUID(), malformed = UUID.randomUUID();
        LifeRecordsData data = new LifeRecordsData();
        LifeRecord survivor = data.getOrCreate(valid, false); survivor.level(20); LifeRecap recap = survivor.freeze();
        data.getOrCreate(missing, false).level(10);
        data.getOrCreate(malformed, false).level(10);
        CompoundTag saved = data.save(new CompoundTag());
        for (Tag raw : saved.getList("players", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            if (entry.getUUID("player").equals(missing)) entry.remove("partial");
            if (entry.getUUID("player").equals(malformed)) entry.putString("finalized", "false");
        }
        LifeRecordsData loaded = LifeRecordsData.load(saved);
        assertEquals(recap, loaded.find(valid).latest());
        assertNull(loaded.find(missing));
        assertNull(loaded.find(malformed));
        CompoundTag repaired = loaded.save(new CompoundTag());
        assertEquals(2, repaired.getList("quarantine", Tag.TAG_COMPOUND).size());
        LifeRecordsData restarted = LifeRecordsData.load(repaired);
        assertEquals(recap, restarted.find(valid).latest());
        assertTrue(restarted.getOrCreate(missing, false).freeze().partial());
        assertEquals(2, restarted.save(new CompoundTag()).getList("quarantine", Tag.TAG_COMPOUND).size());
    }
    @Test void derivesReachedTiersFromBestWithoutAllowingDuplicateMilestoneAwards() {
        UUID player = UUID.randomUUID(); LifeRecordsData data = new LifeRecordsData();
        LifeRecord r = data.getOrCreate(player, false);
        r.level(20); r.freeze(); r.nextLife();
        CompoundTag saved = data.save(new CompoundTag());
        CompoundTag entry = saved.getList("players", Tag.TAG_COMPOUND).getCompound(0);
        for (int invalidTier : new int[]{0, 3}) {
            int[] tiers = entry.getIntArray("reachedTiers"); tiers[1] = invalidTier; entry.putIntArray("reachedTiers", tiers);
            LifeRecord restored = LifeRecordsData.load(saved).find(player);
            assertEquals(LifeMetric.XP_LEVEL.tier(20), restored.reachedTiers[1]);
            restored.level(20);
            assertFalse(restored.freeze().cards().stream().anyMatch(c -> c.badges().contains(LifeRecap.Badge.MILESTONE)));
        }
    }
    @Test void unrecognisedSchemaDoesNotGetOverwrittenByFreshRecords() {
        LifeRecordsData data = new LifeRecordsData(); data.getOrCreate(UUID.randomUUID(), false).level(10);
        CompoundTag future = data.save(new CompoundTag()); future.putInt("schema", 999);
        LifeRecordsData loaded = LifeRecordsData.load(future);
        loaded.getOrCreate(UUID.randomUUID(), false).level(20);
        assertEquals(future, loaded.save(new CompoundTag()));
    }
    @Test void frozenRecapRejectsOversizeAndBadTier() {
        LifeRecord r = new LifeRecord(false); r.level(10); CompoundTag recap = LifeRecordsData.writeRecap(r.freeze());
        ListTag cards = recap.getList("cards", Tag.TAG_COMPOUND); CompoundTag card = cards.getCompound(0); card.putInt("tier", 4);
        assertThrows(IllegalArgumentException.class, () -> LifeRecordsData.readRecap(recap));
        card.putInt("tier", 1); cards.add(card.copy()); cards.add(card.copy()); cards.add(card.copy());
        assertThrows(IllegalArgumentException.class, () -> LifeRecordsData.readRecap(recap));
    }
}
