package com.goodcontent.deathsdoor;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class InjuryDebugValidationTest {
    @Test void scenarioSuggestionsIncludeEveryAcceptedFixtureAndRejectTypos() {
        for (String suggestion : InjuryFixtureNames.SUGGESTIONS) assertNotNull(InjuryFixtureNames.canonical(suggestion));
        assertTrue(InjuryFixtureNames.SUGGESTIONS.contains("door"));
        assertEquals("door", InjuryFixtureNames.canonical("door"));
        assertEquals("final-death", InjuryFixtureNames.canonical("final_death"));
        assertNull(InjuryFixtureNames.canonical("doorr"));
    }

    @Test void bypassNamesAdmitOptionalIdsAndMessageNamesButNotPaddedEntries() {
        assertTrue(RevivalConfig.validBypassType("gorgon"));
        assertTrue(RevivalConfig.validBypassType("optional_mod:special_kill"));
        assertFalse(RevivalConfig.validBypassType("minecraft:generic_kill "));
        assertFalse(RevivalConfig.validBypassType(" gorgon"));
        assertFalse(RevivalConfig.validBypassType("\t"));
    }
}
