package com.goodcontent.deathsdoor.heartreview;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.UUID;

/** Explicit proof for a nonshipping fixture that is allowed to overwrite its own disposable ledger. */
final class LifeReviewOwnership {
    static final String MARKER = ".deaths-door-life-review";
    private LifeReviewOwnership() {}

    static boolean authorized(Path actualWorld, String configuredWorld, String token) {
        if (configuredWorld == null || configuredWorld.isBlank() || token == null || !token.matches("[0-9a-f]{32}")) return false;
        try {
            Path world = actualWorld.toRealPath();
            if (!Path.of(configuredWorld).isAbsolute() || !world.equals(Path.of(configuredWorld).toRealPath())) return false;
            Path marker = world.resolve(MARKER);
            if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return false;
            try (var input = Files.newInputStream(marker, LinkOption.NOFOLLOW_LINKS)) {
                byte[] identity = input.readNBytes(65);
                return identity.length <= 64 && token.equals(new String(identity, StandardCharsets.US_ASCII).strip());
            }
        } catch (IOException | RuntimeException invalid) { return false; }
    }

    static boolean containsOnlyFixturePlayer(CompoundTag ledger, UUID player) {
        if (!ledger.contains("schema", Tag.TAG_INT) || ledger.getInt("schema") != 1
                || ledger.contains("quarantine") || !(ledger.get("players") instanceof ListTag entries)
                || entries.size() > 1) return false;
        return entries.isEmpty() || entries.get(0) instanceof CompoundTag entry
                && entry.hasUUID("player") && entry.getUUID("player").equals(player);
    }
}
