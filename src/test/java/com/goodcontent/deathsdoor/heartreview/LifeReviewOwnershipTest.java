package com.goodcontent.deathsdoor.heartreview;

import com.goodcontent.deathsdoor.records.LifeRecordsData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LifeReviewOwnershipTest {
    @TempDir Path root;

    @Test void markerAuthorizesOnlyTheExactExplicitDisposableWorld() throws Exception {
        Path disposable = Files.createDirectory(root.resolve("disposable"));
        Path personal = Files.createDirectory(root.resolve("personal"));
        String token = "0123456789abcdef0123456789abcdef";
        assertFalse(LifeReviewOwnership.authorized(disposable, disposable.toString(), token));
        Files.writeString(disposable.resolve(LifeReviewOwnership.MARKER), token);
        assertTrue(LifeReviewOwnership.authorized(disposable, disposable.toString(), token));
        assertFalse(LifeReviewOwnership.authorized(personal, disposable.toString(), token));
        assertFalse(LifeReviewOwnership.authorized(disposable, disposable.toString(), null));
        assertFalse(LifeReviewOwnership.authorized(disposable, disposable.toString(), "f".repeat(32)));
    }

    @Test void ordinaryLedgerWithAnOfflinePlayerCannotBeReplaced() {
        UUID fixture = UUID.randomUUID(), offline = UUID.randomUUID();
        var data = new LifeRecordsData();
        data.getOrCreate(fixture, false).level(4);
        assertTrue(LifeReviewOwnership.containsOnlyFixturePlayer(data.save(new CompoundTag()), fixture));
        data.getOrCreate(offline, false).level(20);
        CompoundTag ledger = data.save(new CompoundTag()), before = ledger.copy();
        assertFalse(LifeReviewOwnership.containsOnlyFixturePlayer(ledger, fixture));
        assertEquals(before, ledger);
        assertFalse(LifeReviewOwnership.containsOnlyFixturePlayer(new CompoundTag(), fixture));
    }
}
