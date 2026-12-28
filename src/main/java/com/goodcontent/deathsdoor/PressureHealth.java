package com.goodcontent.deathsdoor;

import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.UUID;

/** Test pressure is transient; the player's native saved maximum-health base is never edited. */
final class PressureHealth {
    private static final UUID ID = UUID.fromString("72f6e692-6ad8-40da-aa2f-491394e8d204");
    private PressureHealth() {}

    static void set(AttributeInstance attribute, int fixtureBase) {
        if (attribute == null) return;
        clear(attribute);
        double delta = fixtureBase - attribute.getBaseValue();
        if (delta != 0) attribute.addTransientModifier(new AttributeModifier(ID, "deathsdoor_review_pressure", delta,
                AttributeModifier.Operation.ADDITION));
    }

    static void clear(AttributeInstance attribute) {
        if (attribute != null && attribute.getModifier(ID) != null) attribute.removeModifier(ID);
    }
}
