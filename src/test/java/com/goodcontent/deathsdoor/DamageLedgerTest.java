package com.goodcontent.deathsdoor;

import com.goodcontent.deathsdoor.api.HealthGate;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DamageLedgerTest {
    @Test void survivingHitRecordsOutcomeOnceAndKeepsUnobservableRemainder() {
        var result = DamageLedger.accountHit(DamageLedger.Summary.empty(), 10, 8, 8, 3, 0, 3);
        assertEquals(1, result.hits());
        assertEquals(10, result.incoming());
        assertEquals(0, result.mitigation());
        assertEquals(3, result.applied());
        assertEquals(3, result.healthLost());
        assertEquals(7, result.unknown());
    }

    @Test void absorptionIsAttributedBeforeHealthLossAtFinalDeath() {
        var result = DamageLedger.accountHit(DamageLedger.Summary.empty(), 12, 12, 8, 8, 4, 1);
        assertEquals(4, result.absorption());
        assertEquals(8, result.applied());
        assertEquals(1, result.healthLost());
        assertEquals(0, result.unknown());
    }

    @Test void semanticDoorHpExcludesSentinelAtEntryAndFinalHit() {
        double total = 0;
        for (int i = 0; i < 5; i++) total += DamageLedger.semanticHpLoss(25, 20, RevivalManager.SENTINEL - 20, true, true);
        assertEquals(100, total);
        assertEquals(0, DamageLedger.semanticHpLoss(100, RevivalManager.SENTINEL, -RevivalManager.SENTINEL, true, false));
        assertEquals(0, DamageLedger.semanticHpLoss(100, RevivalManager.SENTINEL, 0, true, false));
        assertEquals(2, DamageLedger.semanticHpLoss(2, 20, -2, false, false));
        assertEquals(0, DamageLedger.semanticHpLoss(0, 20, -10, false, false));
        assertEquals(2, DamageLedger.semanticHpLoss(2, 20, -10, false, false));
        var entry = DamageLedger.accountHit(DamageLedger.Summary.empty(), 25, 25, 25, 25, 0, total / 5);
        var death = DamageLedger.accountHit(entry, 100, 100, 100, 100, 0, 0);
        assertEquals(20, DamageLedger.Summary.load(death.save()).healthLost());
    }

    @Test void aRepeatedDeathEventCannotBeRepresentedAsTheSameHit() {
        var once = DamageLedger.accountHit(DamageLedger.Summary.empty(), 5, 5, 5, 5, 0, 1);
        var twice = DamageLedger.accountHit(once, 5, 5, 5, 5, 0, 1);
        assertEquals(1, once.hits());
        assertEquals(2, twice.hits());
    }

    @Test void canceledUnpaidHitDoesNotCountButFullyAbsorbedHitDoes() {
        var before = DamageLedger.Summary.empty();
        assertFalse(DamageLedger.accepts(Float.NaN, 0));
        assertSame(before, DamageLedger.accountHit(before, 4, 4, 4, 0, 0, 0));
        var absorbed = DamageLedger.accountHit(before, 4, 4, 0, 0, 4, 0);
        assertEquals(1, absorbed.hits());
        assertEquals(4, absorbed.absorption());
        assertEquals(0, absorbed.healthLost());
    }

    @Test void invalidSavedTotalsAndHookAmountsDoNotPoisonValidNeighborsOrLaterHits() {
        var damaged = new CompoundTag();
        damaged.putLong("hits", Long.MAX_VALUE);
        damaged.putDouble("incoming", Double.NaN);
        damaged.putDouble("absorption", 4);
        damaged.putDouble("applied", -2);
        damaged.putDouble("unknown", -3);
        damaged.putDouble("mitigation", Double.POSITIVE_INFINITY);
        var loaded = DamageLedger.Summary.load(damaged);
        assertEquals(new DamageLedger.Summary(Long.MAX_VALUE, 0, 0, 4, 0, 0, -3), loaded);
        var next = DamageLedger.accountHit(loaded, 6, Float.NaN, Float.POSITIVE_INFINITY, 4, Double.NaN, 4);
        assertEquals(new DamageLedger.Summary(Long.MAX_VALUE, 6, 0, 4, 4, 4, -1), DamageLedger.Summary.load(next.save()));
    }

    @Test void nestedWriteDoesNotInflateOuterBodilyHpLoss() {
        var writes = new HealthGate.Writes();
        var subject = new Object();
        float[] hp = {20};
        var child = new DamageLedger.Summary[]{DamageLedger.Summary.empty()};
        writes.execute(subject, () -> hp[0], frame -> 2, Integer::floatValue, damage -> {
            hp[0] -= damage;
            writes.execute(subject, () -> hp[0], frame -> 3, Integer::floatValue, hit -> hp[0] -= hit,
                (frame, hit, normal) -> child[0] = DamageLedger.accountHit(child[0], 4, 4, 3, 3, 1,
                    DamageLedger.semanticHpLoss(3, frame.before(), frame.ownDelta(), false, false)));
        }, (frame, damage, normal) -> {
            // The admitted amount allows up to four HP; only two were paid by this write.
            var total = DamageLedger.accountHit(child[0], 6, 6, 4, 4, 2,
                    DamageLedger.semanticHpLoss(4, frame.before(), frame.ownDelta(), false, false));
            assertEquals(2, total.hits());
            assertEquals(5, total.healthLost());
            assertEquals(3, total.absorption());
        });
        assertEquals(15, hp[0]);
    }
}
