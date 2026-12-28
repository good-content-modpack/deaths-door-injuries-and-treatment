package com.goodcontent.deathsdoor.network;

import com.goodcontent.deathsdoor.state.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BodyViewRowsTest {
    @Test void reusesAggregatedRowsAcrossCountdownSnapshotsButNotMutation() {
        var subject = java.util.UUID.randomUUID();
        var state = new BodyState();
        state.addMaim(Region.LEFT_ARM, MaimType.CRACKED, 0);
        var cache = new BodyViewRows.Cache();
        var rows = cache.get(BodySnapshot.of(subject, 20, 20, state, 0));
        assertSame(rows, cache.get(BodySnapshot.of(subject, 18, 20, state, 50)));
        state.cureOldest(Region.LEFT_ARM, MaimType.CRACKED, "test", 51);
        var cured = cache.get(BodySnapshot.of(subject, 18, 20, state, 51));
        assertNotSame(rows, cured);
        assertEquals(1, cured.get(Region.LEFT_ARM.ordinal()).treated());
    }
    @Test void largeHistoryAndActiveCountsKeepTheirRegionAndKindWithoutMutatingPublishedRows() {
        var state = new BodyState();
        for (int i = 0; i < 500; i++) {
            state.addMaim(Region.LEFT_ARM, MaimType.CRACKED, i);
            assertTrue(state.cureOldest(Region.LEFT_ARM, MaimType.CRACKED, "test", i).isPresent());
        }
        state.addMaim(Region.RIGHT_LEG, MaimType.BURNT, 600);
        state.addMaim(Region.LEFT_ARM, MaimType.OPENED, 600);
        var subject = UUID.randomUUID();
        var before = BodySnapshot.of(subject, 20, 20, state, 600);
        var rows = BodyViewRows.from(before);
        var arm = rows.get(Region.LEFT_ARM.ordinal());
        assertEquals(500, arm.treatedCount(MaimType.CRACKED));
        assertEquals(0, arm.count(MaimType.CRACKED));
        assertEquals(1, arm.count(MaimType.OPENED));
        assertEquals(1, rows.get(Region.RIGHT_LEG.ordinal()).count(MaimType.BURNT));
        assertEquals(before.regionalReduction(Region.LEFT_ARM), arm.reduction());
        state.clear();
        assertEquals(500, arm.treated());
        assertEquals(0, BodyViewRows.from(BodySnapshot.of(subject, 20, 20, state, 601)).get(Region.LEFT_ARM.ordinal()).treated());
    }
}
