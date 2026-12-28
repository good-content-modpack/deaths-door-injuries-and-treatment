package com.goodcontent.deathsdoor.records;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArenaPolicyTest {
    @Test void scopedFixturePreservesBothNativePredicatesOutsideTheActorAndAfterFailure() {
        var policy = new ArenaPolicy<Object>();
        var fixture = new Object(); var participant = new Object(); var suspended = new Object();
        policy.install(p -> p == participant, p -> p == suspended);
        assertThrows(IllegalStateException.class, () -> policy.withFixture(fixture, true, true, () -> {
            assertTrue(policy.participant(fixture)); assertTrue(policy.collectionSuspended(fixture));
            assertTrue(policy.participant(participant)); assertFalse(policy.collectionSuspended(participant));
            assertFalse(policy.participant(suspended)); assertTrue(policy.collectionSuspended(suspended));
            policy.withFixture(fixture, false, false, () -> {
                assertFalse(policy.participant(fixture)); assertFalse(policy.collectionSuspended(fixture));
            });
            assertTrue(policy.participant(fixture));
            throw new IllegalStateException("fixture body");
        }));
        assertFalse(policy.participant(fixture)); assertFalse(policy.collectionSuspended(fixture));
        assertTrue(policy.participant(participant)); assertTrue(policy.collectionSuspended(suspended));
    }
}
