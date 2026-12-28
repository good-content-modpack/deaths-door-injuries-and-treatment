package com.goodcontent.deathsdoor;

import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PressureHealthTest {
    @Test void pressureChangeNeverChangesPersistentBaseOrAddsASavedModifier() throws ReflectiveOperationException {
        var attr = new RangedAttribute("test", 20, 1, 1024);
        var original = new AttributeInstance(attr, ignored -> {});
        original.setBaseValue(38);
        PressureHealth.set(original, 1);
        assertEquals(1, original.getValue());
        assertEquals(38, original.getBaseValue());
        // Native serialization uses this set; constructing the item/attribute registries is not needed.
        var persistent = AttributeInstance.class.getDeclaredField("permanentModifiers");
        persistent.setAccessible(true);
        assertTrue(((java.util.Set<?>) persistent.get(original)).isEmpty());
        PressureHealth.set(original, 12);
        assertEquals(12, original.getValue());
        PressureHealth.clear(original);
        assertEquals(38, original.getValue());
    }
}
