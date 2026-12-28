package com.goodcontent.deathsdoor.records;

import java.util.*;

/** Bounded immutable server-frozen DTO. No player-supplied labels or unbounded history. */
public record LifeRecap(int version, UUID lifeId, boolean partial, boolean eligible,
                        List<Double> values, List<Double> previousBests, List<Card> cards) {
    public static final int VERSION = 1;
    public enum Badge { BEST, MILESTONE, MATCHED, NEAR, FIRST }
    public record Card(LifeMetric metric, double value, double previousBest, List<Badge> badges, int milestoneTier) {
        public Card {
            Objects.requireNonNull(metric); check(value); check(previousBest);
            badges = List.copyOf(badges);
            if (badges.isEmpty() || milestoneTier != metric.tier(value) || !badges.equals(badgesFor(metric, value, previousBest)))
                throw new IllegalArgumentException("Invalid life card awards");
        }
    }
    public LifeRecap {
        if (version != VERSION) throw new IllegalArgumentException("Unknown life recap version");
        Objects.requireNonNull(lifeId);
        values = checked(values); previousBests = checked(previousBests); cards = List.copyOf(cards);
        if (!cards.equals(partial || !eligible ? List.of() : cardsFor(values, previousBests)))
            throw new IllegalArgumentException("Life cards disagree with frozen counters");
    }
    private static List<Badge> badgesFor(LifeMetric metric, double value, double previous) {
        List<Badge> badges = new ArrayList<>();
        if (previous > 0 && value > previous) badges.add(Badge.BEST);
        if (metric.tier(value) > metric.tier(previous)) badges.add(Badge.MILESTONE);
        if (previous > 0 && value == previous) badges.add(Badge.MATCHED);
        else if (previous > 0 && value < previous && value / previous >= .9) badges.add(Badge.NEAR);
        if (previous == 0 && value > 0) badges.add(Badge.FIRST);
        return badges;
    }

    private record Candidate(Card card, int category, double rank) {}

    static List<Card> cardsFor(List<Double> values, List<Double> bests) {
        List<Candidate> candidates = new ArrayList<>();
        for (LifeMetric metric : LifeMetric.values()) {
            double value = values.get(metric.ordinal()), previous = bests.get(metric.ordinal());
            var badges = badgesFor(metric, value, previous);
            if (badges.isEmpty()) continue;
            var card = new Card(metric, value, previous, badges, metric.tier(value));
            if (badges.contains(Badge.BEST)) candidates.add(new Candidate(card, 0, (value - previous) / previous));
            else if (badges.contains(Badge.MILESTONE)) candidates.add(new Candidate(card, 1, 0));
            else if (badges.contains(Badge.MATCHED) || badges.contains(Badge.NEAR)) candidates.add(new Candidate(card, 2, value / previous));
            else candidates.add(new Candidate(card, 3, value / metric.milestones()[0]));
        }
        return candidates.stream().sorted(Comparator.comparingInt(Candidate::category)
                .thenComparing(Comparator.comparingDouble(Candidate::rank).reversed())
                .thenComparingInt(candidate -> candidate.card.metric().ordinal()))
                .limit(3).map(Candidate::card).toList();
    }

    private static List<Double> checked(List<Double> values) {
        if (values.size() != LifeMetric.values().length) throw new IllegalArgumentException("Ten life metrics required");
        values.forEach(LifeRecap::check); return List.copyOf(values);
    }
    public static void check(double value) { if (!Double.isFinite(value) || value < 0 || value > Long.MAX_VALUE) throw new IllegalArgumentException("Invalid life counter"); }
    public double value(LifeMetric metric) { return values.get(metric.ordinal()); }
}
