package com.goodcontent.deathsdoor;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Snapshot at final damage, not at respawn (the projectile may already be gone). */
public final class DeathSpectator {
    public static final String WATCH = "deaths_door:watch";
    private static final String KEY = "deaths_door:final_impact";
    private DeathSpectator() {}

    public static void capture(ServerPlayer player, DamageSource source) {
        var tag = new CompoundTag();
        tag.putString("dimension", player.level().dimension().location().toString());
        tag.putDouble("x", player.getX()); tag.putDouble("y", player.getY()); tag.putDouble("z", player.getZ());
        tag.putFloat("yaw", player.getYRot()); tag.putFloat("pitch", player.getXRot());
        var push = impulse(RevivalManager.incomingDirection(player, source), source.is(DamageTypeTags.IS_EXPLOSION));
        tag.putDouble("dx", push.x); tag.putDouble("dy", push.y); tag.putDouble("dz", push.z);
        player.getPersistentData().put(KEY, tag);
    }

    static Vec3 impulse(Vec3 towardSource, boolean explosion) {
        if (towardSource.lengthSqr() < 1e-6) return new Vec3(0, .12, 0);
        return towardSource.normalize().scale(explosion ? -.55 : -.38).add(0, .14, 0);
    }

    public static void clear(ServerPlayer player) {
        player.getPersistentData().remove(WATCH);
        player.getPersistentData().remove(KEY);
    }

    record Impact(ResourceLocation dimension, Vec3 position, float yaw, float pitch, Vec3 push) {}

    static Impact decode(CompoundTag tag) {
        if (!tag.contains("dimension", Tag.TAG_STRING) || !tag.contains("yaw", Tag.TAG_FLOAT)
                || !tag.contains("pitch", Tag.TAG_FLOAT)) return null;
        for (String field : new String[]{"x", "y", "z", "dx", "dy", "dz"})
            if (!tag.contains(field, Tag.TAG_DOUBLE)) return null;
        var dim = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dim == null || dim.getPath().isEmpty()) return null;
        double x = tag.getDouble("x"), y = tag.getDouble("y"), z = tag.getDouble("z");
        if (!inside(x, -Level.MAX_LEVEL_SIZE, Level.MAX_LEVEL_SIZE)
                || !inside(z, -Level.MAX_LEVEL_SIZE, Level.MAX_LEVEL_SIZE)
                || !inside(y, Level.MIN_ENTITY_SPAWN_Y, Level.MAX_ENTITY_SPAWN_Y)) return null;
        float yaw = tag.getFloat("yaw"), pitch = tag.getFloat("pitch");
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return null;
        var push = new Vec3(tag.getDouble("dx"), tag.getDouble("dy"), tag.getDouble("dz"));
        // The captured impulse is normalized and below one block per tick, even for blasts.
        if (!(push.lengthSqr() <= 1)) return null;
        return new Impact(dim, new Vec3(x, y, z), yaw, pitch, push);
    }

    private static boolean inside(double value, int min, int max) { return value >= min && value < max; }

    /** Called once on the native replacement, after the shared spectator gate succeeds. */
    public static Vec3 enter(ServerPlayer original, ServerPlayer player) {
        if (!player.isSpectator()) return null;
        var impact = decode(original.getPersistentData().getCompound(KEY));
        if (impact == null) return null;
        var level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, impact.dimension()));
        if (level == null) return null;
        var position = impact.position();
        player.teleportTo(level, position.x, Math.max(level.getMinBuildHeight(), position.y),
                position.z, impact.yaw(), impact.pitch());
        return impact.push();
    }
}
