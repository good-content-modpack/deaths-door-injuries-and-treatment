package com.goodcontent.deathsdoor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DeathSpectatorTest {
    @Test void pushesAwayFromSourceWithoutScalingWithDistance() {
        var near = DeathSpectator.impulse(new Vec3(1, 0, 0), false);
        var far = DeathSpectator.impulse(new Vec3(20, 0, 0), false);
        assertEquals(near, far);
        assertTrue(near.x < 0 && near.y > 0 && near.z == 0);
        assertTrue(DeathSpectator.impulse(new Vec3(1, 0, 0), true).x < near.x);
    }
    @Test void corruptImpactNeverBecomesAnOriginTeleportOrNonfiniteVelocity() {
        CompoundTag saved = new CompoundTag();
        saved.putString("dimension", "minecraft:overworld");
        saved.putDouble("x", -23.25); saved.putDouble("y", -70); saved.putDouble("z", 6);
        saved.putFloat("yaw", 189.5f); saved.putFloat("pitch", 20f);
        saved.putDouble("dx", .38); saved.putDouble("dy", .14); saved.putDouble("dz", 0);
        var valid = DeathSpectator.decode(saved);
        assertNotNull(valid);
        assertEquals(new Vec3(-23.25, -70, 6), valid.position()); // Legitimate void deaths still clamp on enter.
        assertEquals(new Vec3(.38, .14, 0), valid.push());
        for (String field : new String[]{"dimension", "x", "y", "z", "yaw", "pitch", "dx", "dy", "dz"}) {
            var incomplete = saved.copy(); incomplete.remove(field);
            assertNull(DeathSpectator.decode(incomplete), field);
        }
        var malformed = saved.copy(); malformed.putInt("x", 7);
        assertNull(DeathSpectator.decode(malformed));
        malformed.putDouble("x", 30_000_000);
        assertNull(DeathSpectator.decode(malformed));
        malformed.putDouble("x", Double.NaN);
        assertNull(DeathSpectator.decode(malformed));
        malformed = saved.copy(); malformed.putFloat("yaw", Float.NEGATIVE_INFINITY);
        assertNull(DeathSpectator.decode(malformed));
        malformed = saved.copy(); malformed.putDouble("dx", Double.NaN);
        assertNull(DeathSpectator.decode(malformed));
        malformed.putDouble("dx", 4);
        assertNull(DeathSpectator.decode(malformed));
    }
    @Test void noSourceOnlyDriftsUp() {
        var drift = DeathSpectator.impulse(Vec3.ZERO, false);
        assertEquals(0, drift.horizontalDistance());
        assertTrue(drift.y > 0 && drift.y < .2);
    }
}
