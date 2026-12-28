package com.goodcontent.deathsdoor.state;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class BodyStateTest {
    private static final BodyTuning T = BodyTuning.DEFAULT;
    @Test void positiveHealthNeverMaimsAndCrossingNeverRollsDeathEvenWithCertainOdds() {
        BodyState state = new BodyState();
        assertEquals(BodyState.HitResult.HEALTH_DAMAGE, state.resolveHit(false, Region.TORSO, MaimType.OPENED, 0, () -> fail("Unexpected roll"), T));
        assertTrue(state.activeMaims().isEmpty());
        for (int i = 0; i < 7; i++) state.addMaim(Region.HEAD, MaimType.CRACKED, i);
        assertEquals(BodyState.HitResult.ENTERED_DOOR, state.resolveHit(true, Region.TORSO, MaimType.OPENED, 10, () -> fail("Entry must not roll"), T));
        assertEquals(8, state.activeMaims().size());
        assertEquals(BodyState.HitResult.FINAL_DEATH, state.resolveHit(true, Region.TORSO, MaimType.OPENED, 11, () -> .99, T));
        assertEquals(8, state.activeMaims().size());
    }
    @Test void baseRiskAppliesAtDoorEvenWithoutInjuries() {
        UUID id = UUID.randomUUID();
        BodyState state = new BodyState();
        assertEquals(0, BodySnapshot.of(id, 20, 20, state, 0, T).deathProbability());
        state.enterDoor(0);
        assertEquals(.10, BodySnapshot.of(id, .01f, 20, state, 1, T).deathProbability());
        assertEquals(BodyState.HitResult.FINAL_DEATH, state.copy().resolveHit(true, Region.HEAD, MaimType.CRACKED, 1, () -> .09, T));
        assertEquals(BodyState.HitResult.MAIMED, state.resolveHit(true, Region.HEAD, MaimType.CRACKED, 1, () -> .10, T));
        assertEquals(1, state.activeMaims().size());
        // Pre-hit risk is .40; post-hit would be .70. A .50 roll must survive only the first check.
        assertEquals(BodyState.HitResult.MAIMED, state.resolveHit(true, Region.HEAD, MaimType.CRACKED, 1, () -> .50, T));
        assertEquals(2, state.activeMaims().size());
        assertEquals(BodyState.HitResult.FINAL_DEATH, state.resolveHit(true, Region.TORSO, MaimType.OPENED, 1, () -> .50, T));
        assertEquals(2, state.activeMaims().size());
    }
    @Test void leavingDoorRemovesFatalityRollButKeepsTheInjuryPreview() {
        var state = new BodyState(); var id = UUID.randomUUID();
        state.enterDoor(0);
        state.addMaim(Region.HEAD, MaimType.CRACKED, 0);
        var down = BodySnapshot.of(id, 0, 20, state, 1, T);
        assertEquals(.40, down.deathProbability(), 1e-12);
        assertTrue(state.tryHeal(40));
        var up = BodySnapshot.of(id, 2, 20, state, 40, T);
        assertEquals(0, up.deathProbability());
        assertEquals(.30, up.injuryRiskPreview(), 1e-12);
    }

    @Test void healingBoundaryIsFortyTicksAndHitsDoNotRestartIt() {
        BodyState state = new BodyState(); state.enterDoor(100); state.addMaim(Region.LEFT_LEG, MaimType.CRACKED, 100);
        state.enterDoor(120);
        assertFalse(state.tryHeal(139)); assertTrue(state.atDoor());
        assertTrue(state.tryHeal(140)); assertFalse(state.atDoor()); assertEquals(1, state.activeMaims().size());
        state.enterDoor(141); assertEquals(181, state.healingLockedUntil());
    }
    @Test void independentTraumaExpiriesRetainStacksBeyondFunctionalCap() {
        BodyState state = new BodyState();
        for (int i = 0; i < 8; i++) state.addTrauma(i * 10L);
        assertEquals(8, state.traumaCount(1199)); assertEquals(7, state.traumaCount(1200));
        assertEquals(1, BodyRules.functionalMultiplier(state.traumaCount(1200)));
        assertEquals(5, state.traumaCount(1220)); assertEquals(4, state.traumaCount(1230));
        assertTrue(state.expireTrauma(1270)); assertEquals(0, state.traumaCount(1270));
    }
    @Test void curingOldestMatchingInjuryPreservesOtherInjuriesAndHistory() {
        BodyState state = new BodyState();
        Maim old = state.addMaim(Region.LEFT_LEG, MaimType.CRACKED, 2);
        Maim newer = state.addMaim(Region.LEFT_LEG, MaimType.CRACKED, 3);
        state.addMaim(Region.LEFT_LEG, MaimType.BURNT, 1);
        TreatmentRecord cured = state.cureOldest(Region.LEFT_LEG, MaimType.CRACKED, "minecraft:stick", 10).orElseThrow();
        assertEquals(old.id(), cured.maimId()); assertTrue(state.activeMaims().contains(newer));
        assertEquals(2, state.count(Region.LEFT_LEG)); assertEquals(1, state.treatmentHistory().size());
        assertTrue(state.cureOldest(Region.HEAD, MaimType.CRACKED, "minecraft:stick", 10).isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> state.activeMaims().clear());
    }
    @Test void targetSpecificCureCannotFallBackToAnIdenticalOlderInjury() {
        BodyState state = new BodyState();
        Maim old = state.addMaim(Region.LEFT_LEG, MaimType.CRACKED, 1);
        Maim selected = state.addMaim(Region.LEFT_LEG, MaimType.CRACKED, 2);
        assertTrue(state.cureExact(selected.id(), Region.HEAD, selected.type(), "test:care", 3).isEmpty());
        assertEquals(selected.id(), state.cureExact(selected.id(), selected.region(), selected.type(), "test:care", 3).orElseThrow().maimId());
        assertTrue(state.cureExact(selected.id(), selected.region(), selected.type(), "test:care", 4).isEmpty());
        assertEquals(java.util.List.of(old), state.activeMaims());
        assertEquals(1, state.treatmentHistory().size());
    }
    @Test void malformedSavedIdsAreRepairedWithoutLosingInjuriesOrReusingAnIdentity() {
        BodyState state = new BodyState();
        for (int i = 0; i < 4; i++) state.addMaim(Region.LEFT_ARM, MaimType.BURNT, i);
        state.cureOldest(Region.LEFT_ARM, MaimType.BURNT, "test:care", 5);
        var saved = state.save();
        var active = saved.getList("activeMaims", net.minecraft.nbt.Tag.TAG_COMPOUND);
        active.getCompound(0).putLong("id", Long.MAX_VALUE - 1);
        active.getCompound(1).putLong("id", Long.MAX_VALUE - 1);
        active.getCompound(2).remove("id");
        saved.getList("treatmentHistory", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).putLong("id", 3);
        saved.putLong("nextMaimId", Long.MAX_VALUE);
        var loaded = BodyState.load(saved, 6);
        assertEquals(3, loaded.activeMaims().size());
        assertEquals(1, loaded.treatmentHistory().size());
        assertEquals(Long.MAX_VALUE - 1, loaded.activeMaims().get(0).id());
        assertEquals(3, loaded.treatmentHistory().get(0).maimId());
        var ids = new java.util.HashSet<Long>();
        loaded.activeMaims().forEach(maim -> assertTrue(ids.add(maim.id())));
        assertTrue(ids.add(loaded.treatmentHistory().get(0).maimId()));
        for (int i = 0; i < 5; i++) assertTrue(ids.add(loaded.addMaim(Region.HEAD, MaimType.CRACKED, 7).id()));
        assertEquals(loaded.activeMaims(), BodyState.load(loaded.save(), 8).activeMaims());
    }
    @Test void incompleteSavedHistoryIsSkippedWithoutChangingValidTreatmentOrLiveMaim() {
        BodyState state = new BodyState();
        state.addMaim(Region.LEFT_ARM, MaimType.OPENED, 1);
        var valid = state.cureOldest(Region.LEFT_ARM, MaimType.OPENED, "test:care", 2).orElseThrow();
        var stillInjured = state.addMaim(Region.LEFT_ARM, MaimType.OPENED, 3);
        assertThrows(IllegalArgumentException.class, () -> state.cureOldest(Region.LEFT_ARM, MaimType.OPENED, " ", 4));
        var saved = state.save();
        var history = saved.getList("treatmentHistory", net.minecraft.nbt.Tag.TAG_COMPOUND);
        var noId = history.getCompound(0).copy();
        noId.remove("id");
        var zeroId = history.getCompound(0).copy();
        zeroId.putLong("id", 0);
        var noTreatment = history.getCompound(0).copy();
        noTreatment.putLong("id", 99);
        noTreatment.remove("itemId");
        history.add(noId); history.add(zeroId); history.add(noTreatment);
        var loaded = BodyState.load(saved, 4);
        assertEquals(java.util.List.of(valid), loaded.treatmentHistory());
        assertEquals(java.util.List.of(stillInjured), loaded.activeMaims());
        assertEquals(loaded.treatmentHistory(), BodyState.load(loaded.save(), 5).treatmentHistory());
    }

    @Test void recapAcceptsCappedTuningAndFallsBackWhenItCannotBeRead() {
        var saved = new net.minecraft.nbt.CompoundTag();
        double[] values = {.15, .2, .5, .1, .5, 3, .5, 3, .1, 2, 8.0 / 3.0};
        for (int i = 0; i < values.length; ++i) saved.putDouble("v" + i, values[i]);
        saved.putInt("healing", 40);
        saved.putInt("trauma", 1200);
        assertEquals(.15, BodyTuning.fromRecap(saved).globalDeathPerMaim());
        assertEquals(.5, BodyTuning.fromRecap(saved).torsoLimit());
        assertThrows(IllegalArgumentException.class,
                () -> new BodyTuning(.1, .2, .5, .1, Math.nextUp(.5), 3, .5, 3, .1, 2, 8.0 / 3.0, 40, 1200));
        saved.putDouble("v4", 1);
        assertSame(T, BodyTuning.fromRecap(saved));
        saved.remove("v4");
        assertSame(T, BodyTuning.fromRecap(saved));
    }

    @Test void persistenceAndCopiesRetainHistoryWithoutSlots() {
        BodyState state = new BodyState(); state.enterDoor(100); state.addTrauma(100);
        for (int i = 0; i < 500; i++) {
            state.addMaim(Region.RIGHT_ARM, MaimType.OPENED, i);
            state.cureOldest(Region.RIGHT_ARM, MaimType.OPENED, "deaths_door:soocher", i);
        }
        state.addMaim(Region.TORSO, MaimType.BURNT, 500);
        BodyState restored = BodyState.load(state.save(), 120);
        assertEquals(state.activeMaims(), restored.activeMaims());
        assertEquals(state.treatmentHistory(), restored.treatmentHistory()); assertEquals(500, restored.treatmentHistory().size());
        assertTrue(restored.healingLocked(139)); assertEquals(1, restored.traumaCount(120));
        BodyState copy = restored.copy(); copy.clear(); assertEquals(500, restored.treatmentHistory().size());
        assertTrue(BodyState.load(state.save(), 1300).traumaExpiries().isEmpty());
    }
    @Test void repeatedHistoryReadsReuseTheImmutableSnapshotUntilACommittedChange() {
        BodyState state = new BodyState();
        state.addMaim(Region.LEFT_ARM, MaimType.OPENED, 1);
        state.cureOldest(Region.LEFT_ARM, MaimType.OPENED, "test:care", 2);
        var first = state.treatmentHistory();
        state.addMaim(Region.RIGHT_ARM, MaimType.BURNT, 3);
        state.addTrauma(3);
        assertSame(first, state.treatmentHistory(), "An unread change must not repeatedly copy the same history");
        var body = BodySnapshot.of(UUID.randomUUID(), 18, 20, state, 3);
        assertEquals(body.treatmentSeconds(), state.treatmentSeconds(3, BodyTuning.DEFAULT));
        state.cureOldest(Region.RIGHT_ARM, MaimType.BURNT, "test:care", 4);
        var second = state.treatmentHistory();
        assertEquals(1, first.size());
        assertEquals(2, second.size());
        assertThrows(UnsupportedOperationException.class, second::clear);
        assertEquals(second, BodyState.load(state.save(), 4).treatmentHistory());
        state.clear();
        assertTrue(state.treatmentHistory().isEmpty());
        assertEquals(2, second.size());
    }
    @Test void lightweightArmReductionMatchesTheSnapshotWithBilateralInjuriesAndHistory() {
        BodyState state = new BodyState();
        for (int i = 0; i < 500; ++i) {
            state.addMaim(Region.LEFT_ARM, MaimType.CRACKED, i);
            assertTrue(state.cureOldest(Region.LEFT_ARM, MaimType.CRACKED, "test:care", i).isPresent());
        }
        assertEquals(0, state.armReduction(600, T));
        state.addMaim(Region.LEFT_ARM, MaimType.OPENED, 600);
        state.addMaim(Region.RIGHT_ARM, MaimType.BURNT, 600);
        state.addTrauma(600);
        var snapshot = BodySnapshot.of(UUID.randomUUID(), 20, 20, state, 610, T);
        assertEquals(snapshot.regionalReduction(Region.LEFT_ARM), state.armReduction(610, T));
        assertEquals(snapshot.regionalReduction(Region.RIGHT_ARM), state.armReduction(610, T));
    }

    @Test void snapshotIsImmutableAndUsesActualTuningForPressure() {
        BodyState state = new BodyState(); state.enterDoor(10); state.addMaim(Region.HEAD, MaimType.BURNT, 10);
        BodyTuning tuning = new BodyTuning(.2, .3, .5, .1, .5, 3, .5, 3, .1, 2, 8.0/3, 40, 1200);
        BodySnapshot snapshot = BodySnapshot.of(UUID.randomUUID(), .01f, 20, state, 11, tuning);
        assertEquals(0, snapshot.health()); assertEquals(.6, snapshot.deathProbability(), 1e-12); assertEquals(39, snapshot.healingLockTicks());
        state.clear(); assertEquals(1, snapshot.activeMaims().size());
    }
}
