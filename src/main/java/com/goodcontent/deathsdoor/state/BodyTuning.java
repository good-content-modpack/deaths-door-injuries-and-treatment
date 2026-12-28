package com.goodcontent.deathsdoor.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** One explicit set of tunable bodily rules. Region and medicine never select separate debuffs. */
public record BodyTuning(double globalDeathPerMaim, double headDeathPerMaim,
                         double restingFunctionalMultiplier, double traumaIncrement,
                         double torsoLimit, double torsoHalfSaturation,
                         double legLimit, double legHalfSaturation, double armIncrement,
                         double treatmentBaseSeconds, double treatmentArmSeconds,
                         int healingLockTicks, int traumaLifetimeTicks) {
    public static final double MAX_TORSO_REDUCTION = .5;
    public static final BodyTuning DEFAULT = new BodyTuning(.10, .20, .5, .1,
        .5, 3, .5, 3, .1, 2, 8.0 / 3.0, 40, 1200);
    public BodyTuning {
        double[] values = {globalDeathPerMaim, headDeathPerMaim, restingFunctionalMultiplier,
            traumaIncrement, torsoLimit, legLimit, armIncrement, treatmentBaseSeconds, treatmentArmSeconds};
        for (double value : values) if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid body coefficient");
        if (!Double.isFinite(torsoHalfSaturation) || torsoHalfSaturation <= 0 || !Double.isFinite(legHalfSaturation)
            || legHalfSaturation <= 0 || healingLockTicks < 0 || traumaLifetimeTicks <= 0
            || restingFunctionalMultiplier > 1 || torsoLimit > MAX_TORSO_REDUCTION || legLimit > .5)
            throw new IllegalArgumentException("Invalid body curve or deadline");
    }

    /** Malformed or out-of-policy historical tuning must not suppress the rest of a saved recap. */
    public static BodyTuning fromRecap(CompoundTag tag) {
        for (int i = 0; i <= 10; ++i) if (!tag.contains("v" + i, Tag.TAG_DOUBLE)) return DEFAULT;
        if (!tag.contains("healing", Tag.TAG_INT) || !tag.contains("trauma", Tag.TAG_INT)) return DEFAULT;
        try {
            return new BodyTuning(tag.getDouble("v0"), tag.getDouble("v1"), tag.getDouble("v2"), tag.getDouble("v3"),
                tag.getDouble("v4"), tag.getDouble("v5"), tag.getDouble("v6"), tag.getDouble("v7"), tag.getDouble("v8"),
                tag.getDouble("v9"), tag.getDouble("v10"), tag.getInt("healing"), tag.getInt("trauma"));
        } catch (IllegalArgumentException invalid) {
            return DEFAULT;
        }
    }
}
