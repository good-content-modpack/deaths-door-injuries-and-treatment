package com.goodcontent.deathsdoor.gametest;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

final class FixtureCleanupTest {
    @Test void preservesFailureAndStillRunsFollowingCleanup() {
        var operations = new ArrayList<String>();
        var original = new AssertionError("setup failed");
        var removal = new IllegalStateException("removal failed");
        var result = FixtureCleanup.attempt(original, () -> { throw removal; }, () -> operations.add("channel"));
        assertSame(original, result);
        assertArrayEquals(new Throwable[]{removal}, result.getSuppressed());
        assertEquals(List.of("channel"), operations);
        assertSame(removal, FixtureCleanup.attempt(null, () -> { throw removal; }));
    }
}
