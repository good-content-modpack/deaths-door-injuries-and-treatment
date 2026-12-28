package com.goodcontent.deathsdoor.client;

import com.goodcontent.deathsdoor.DamageLedger;
import com.goodcontent.deathsdoor.network.*;
import com.goodcontent.deathsdoor.state.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.sounds.SoundEvents;
import java.util.*;

public final class ClientRevivalState {
    private static BodyView ownBody;
    private static final Map<UUID, int[]> VISUALS = new HashMap<>();
    private static final Map<UUID, Double> TRACKED_ARM_FACTORS = new HashMap<>();
    private static BodyView recap;
    private static DamageLedger.Summary recapDamage = DamageLedger.Summary.empty();
    private static boolean recapWasDead;
    private static int captureDelay = -1;
    private static String captureLabel;
    private ClientRevivalState() {}
    public static Optional<BodyView> get(UUID id) {
        return Optional.ofNullable(ownBody != null && ownBody.playerId().equals(id) ? ownBody : null);
    }
    public static int count(UUID id, Region region, MaimType type) {
        int[] counts = VISUALS.get(id);
        return counts == null ? 0 : counts[region.ordinal() * MaimType.values().length + type.ordinal()];
    }
    public static BodyView recap() { return recap; }
    public static DamageLedger.Summary recapDamage() { return recapDamage; }
    public static double trackedArmFactor(UUID id) { return TRACKED_ARM_FACTORS.getOrDefault(id, 1.); }
    public static void acceptMaims(MaimSyncPacket packet) {
        if (packet.armFactor() == 1) TRACKED_ARM_FACTORS.remove(packet.playerId());
        else TRACKED_ARM_FACTORS.put(packet.playerId(), packet.armFactor());
        updateVisuals(packet.playerId(), packet.counts());
    }
    private static void updateVisuals(UUID id, int[] counts) {
        if (Arrays.stream(counts).allMatch(count -> count == 0)) VISUALS.remove(id);
        else VISUALS.put(id, counts.clone());
    }
    public static void accept(StateSyncPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        BodyView body = packet.view();
        if (packet.mode() == 2) {
            recap = body; recapDamage = packet.damage(); recapWasDead = false; return;
        }
        if (packet.mode() == 1 || packet.mode() == 3) {
            MendScreen current = mc.screen instanceof MendScreen screen ? screen : null;
            UUID observed = current == null ? null : current.body().playerId();
            if (body.playerId().equals(observed)) {
                playInjuryCue(mc, current.body(), body);
                current.update(body);
            } else if (packet.mode() == 1) {
                // An initial view is a baseline, not newly observed damage.
                mc.setScreen(new MendScreen(body));
            }
            return;
        }
        if (mc.player == null || !mc.player.getUUID().equals(body.playerId())) return;
        BodyView previous = get(body.playerId()).orElse(null);
        ownBody = body;
        RevivalHud.syncHeartbeat(body);
        int[] counts = new int[Region.values().length * MaimType.values().length];
        for (Region region : Region.values())
            for (MaimType type : MaimType.values())
                counts[region.ordinal() * MaimType.values().length + type.ordinal()] = body.region(region).count(type);
        updateVisuals(body.playerId(), counts);
        playInjuryCue(mc, previous, body);
    }
    static boolean newlyObservedInjuries(BodyView previous, BodyView next) {
        return previous != null && previous.playerId().equals(next.playerId())
                && next.regions().stream().mapToInt(BodyView.RegionView::total).sum()
                    > previous.regions().stream().mapToInt(BodyView.RegionView::total).sum();
    }
    private static void playInjuryCue(Minecraft mc, BodyView previous, BodyView next) {
        if (newlyObservedInjuries(previous, next) && InjuryClientConfig.SOUND.get() && mc.player != null)
            mc.player.playSound(SoundEvents.ANVIL_LAND, .12f, .7f);
    }
    public static void control(UiControlPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        switch (packet.operation()) {
            case "own-body" -> {
                if (mc.player != null) mc.setScreen(new InventoryScreen(mc.player));
            }
            case "presentation" -> {
                InjuryClientConfig.REDUCED_MOTION.set(packet.progress() > 0);
                InjuryClientConfig.SOUND.set(Boolean.parseBoolean(packet.text()));
            }
            case "inventory" -> {
                if (mc.player != null) mc.setScreen(new InventoryScreen(mc.player));
            }
            case "capture" -> {
                captureLabel = reviewCaptureName(packet.text(), UUID.randomUUID());
                captureDelay = Math.max(2, Math.min(200, packet.delay()));
            }
            case "failed-proc" -> {
                if (InjuryClientConfig.SOUND.get() && mc.player != null)
                    mc.player.playSound(SoundEvents.ANVIL_LAND, .15f, .55f);
            }
            case "close-body" -> {
                UUID subject;
                try { subject = UUID.fromString(packet.text()); }
                catch (IllegalArgumentException malformed) { return; }
                if (mc.player != null && mc.player.getUUID().equals(subject)) return;
                if (mc.screen instanceof MendScreen screen && screen.body().playerId().equals(subject)) {
                    mc.setScreen(null);
                    if (mc.player != null) mc.player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("Treatment target is no longer available"), true);
                }
            }
            case "death-recap" -> {
                if (mc.player != null && !mc.player.isAlive()
                        && !(mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen))
                    mc.setScreen(new net.minecraft.client.gui.screens.DeathScreen(
                            null, mc.level.getLevelData().isHardcore()));
            }
            default -> {}
        }
    }
    public static void tick(Minecraft mc) {
        if (mc.player == null) { ownBody = null; VISUALS.clear(); TRACKED_ARM_FACTORS.clear(); return; }
        if ((recap != null || ClientLifeRecords.latest() != null) && !mc.player.isAlive()) recapWasDead = true;
        if (recapWasDead && mc.player.isAlive() && !DeathSpectatorHud.retainingRecap()) {
            recap = null; recapDamage = DamageLedger.Summary.empty(); recapWasDead = false;
            ClientLifeRecords.clear(); DeathRecapOverlay.reset();
        }
        if (captureDelay >= 0 && --captureDelay == 0) {
            Screenshot.grab(mc.gameDirectory, captureLabel, mc.getMainRenderTarget(),
                    message -> System.out.println("INJURY_GUI_CAPTURE " + message.getString()));
            captureDelay = -1;
            captureLabel = null;
        }
    }
    static String reviewCaptureName(String label, UUID localId) {
        String bounded = label.substring(0, Math.min(40, label.length())).replaceAll("[^a-zA-Z0-9_-]", "_");
        return "deathsdoor-review-" + bounded + "-" + localId + ".png";
    }
    public static void clear() {
        DeathSpectatorHud.stop();
        ownBody = null; VISUALS.clear(); TRACKED_ARM_FACTORS.clear(); recap = null;
        recapDamage = DamageLedger.Summary.empty(); recapWasDead = false;
        captureDelay = -1; captureLabel = null; MendUi.clear(); RevivalHud.reset();
        ClientLifeRecords.clear(); DeathRecapOverlay.reset();
    }
}
