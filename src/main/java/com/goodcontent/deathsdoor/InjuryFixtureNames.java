package com.goodcontent.deathsdoor;

import java.util.List;

final class InjuryFixtureNames {
    private InjuryFixtureNames() {}
    static final List<String> SUGGESTIONS = List.of("healthy", "mixed", "severe", "long_history", "door", "healing_lock", "trauma_expiry", "final_death");

    static String canonical(String input) {
        String option = input.replace('-', '_');
        return SUGGESTIONS.contains(option) ? option.replace('_', '-') : null;
    }
}
