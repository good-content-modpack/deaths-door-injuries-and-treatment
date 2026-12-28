package com.goodcontent.deathsdoor.network;

import com.goodcontent.deathsdoor.*;
import com.goodcontent.deathsdoor.state.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.*;

public final class RevivalNetwork {
    private static final String PROTOCOL = "12";
    private static final Map<UUID, LastBodiesPacket> LAST_BODIES = new HashMap<>();
    private static final Map<UUID, MaimSyncPacket> LAST_VISUALS = new HashMap<>();
    private static final Map<UUID, BodyViewRows.Cache> ROWS = new HashMap<>();
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RevivalMod.MOD_ID, "main"), () -> PROTOCOL,
            PROTOCOL::equals, PROTOCOL::equals);
    private static final BodyInspectionViews VIEWERS = new BodyInspectionViews();
    private RevivalNetwork() {}
    public static void clear() { VIEWERS.clear(); LAST_BODIES.clear(); LAST_VISUALS.clear(); ROWS.clear(); }
    public static void forgetSubject(ServerPlayer player) { LAST_VISUALS.remove(player.getUUID()); ROWS.remove(player.getUUID()); }
    public static void forgetBodies(ServerPlayer viewer) { LAST_BODIES.remove(viewer.getUUID()); }

    // Track proximity to the site, not to the respawned owner's live entity.
    public static void syncLastBodies(List<ServerPlayer> players) {
        var online = new ArrayList<LastBodiesPacket.Body>();
        for (var owner : players) {
            owner.getLastDeathLocation().ifPresent(death -> online.add(new LastBodiesPacket.Body(
                    owner.getUUID(), death.dimension().location(), death.pos(), LastBodiesPacket.layers(owner))));
        }
        var sites = new LastBodiesPacket.Sites(online);
        for (var viewer : players) {
            var id = viewer.getUUID();
            var next = sites.nearby(id, viewer.level().dimension().location(), viewer.getEyePosition());
            if (next.bodies().isEmpty()) {
                if (LAST_BODIES.remove(id) != null) send(viewer, next);
            } else if (!next.equals(LAST_BODIES.put(id, next))) send(viewer, next);
        }
    }
    public static void register() {
        CHANNEL.registerMessage(0, StateSyncPacket.class, StateSyncPacket::encode,
                StateSyncPacket::decode, StateSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, BodyActionPacket.class, BodyActionPacket::encode,
                BodyActionPacket::decode, BodyActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(2, UiControlPacket.class, UiControlPacket::encode,
                UiControlPacket::decode, UiControlPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, MaimSyncPacket.class, MaimSyncPacket::encode,
                MaimSyncPacket::decode, MaimSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, TreatmentStatusPacket.class, TreatmentStatusPacket::encode,
                TreatmentStatusPacket::decode, TreatmentStatusPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5, LifeRecapPacket.class, LifeRecapPacket::encode,
                LifeRecapPacket::decode, LifeRecapPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(6, LastBodiesPacket.class, LastBodiesPacket::encode,
                LastBodiesPacket::decode, LastBodiesPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
    public static boolean canInspect(ServerPlayer viewer, ServerPlayer subject) {
        return RevivalManager.validTreatmentTarget(viewer, subject);
    }
    public static boolean isViewing(ServerPlayer viewer, ServerPlayer subject) {
        return subject != null && isViewing(viewer, subject.getUUID());
    }
    public static boolean isViewing(ServerPlayer viewer, UUID subject) {
        return VIEWERS.viewing(viewer.getUUID(), subject);
    }
    public static BodyView view(ServerPlayer viewer, ServerPlayer subject, BodySnapshot snapshot) {
        return view(viewer, subject, snapshot, ROWS.computeIfAbsent(subject.getUUID(), id -> new BodyViewRows.Cache()).get(snapshot));
    }
    private static BodyView view(ServerPlayer viewer, ServerPlayer subject, BodySnapshot snapshot, List<BodyView.RegionView> rows) {
        return new BodyView(subject.getUUID(), subject.getGameProfile().getName(),
                snapshot.health(), snapshot.maxHealth(), snapshot.atDoor(),
                (int) snapshot.healingLockTicks(), snapshot.traumaCount(),
                snapshot.tuning().traumaLifetimeTicks(), snapshot.injuryRiskPreview(),
                snapshot.functionalMultiplier(), RevivalManager.treatmentSeconds(viewer),
                rows, RevivalManager.isTreating(viewer, subject), RevivalManager.state(subject).heartbeatRemainingTicks(RevivalManager.now(subject)));
    }
    public static boolean sendBody(ServerPlayer viewer, ServerPlayer subject, BodySnapshot snapshot) {
        if (!canInspect(viewer, subject)) return false;
        VIEWERS.show(viewer.getUUID(), subject.getUUID());
        var packet = new StateSyncPacket(view(viewer, subject, snapshot), viewer == subject ? 0 : 1);
        if (!authorizedView(viewer, subject)) return false;
        send(viewer, packet);
        return true;
    }
    public static void closeBody(ServerPlayer viewer) { VIEWERS.close(viewer.getUUID()); }

    public static void closeSubject(ServerPlayer subject) {
        UUID subjectId = subject.getUUID();
        for (UUID viewerId : VIEWERS.removeSubject(subjectId)) {
            if (viewerId.equals(subjectId)) continue;
            ServerPlayer viewer = subject.server.getPlayerList().getPlayer(viewerId);
            if (viewer != null) notifyClosed(viewer, subjectId);
        }
    }

    private static void notifyClosed(ServerPlayer viewer, UUID subject) {
        send(viewer, new UiControlPacket("close-body", subject.toString(), 0, 0));
    }

    private static boolean authorizedView(ServerPlayer viewer, ServerPlayer subject) {
        if (!isViewing(viewer, subject)) return false;
        if (canInspect(viewer, subject)) return true;
        if (VIEWERS.close(viewer.getUUID(), subject.getUUID())) notifyClosed(viewer, subject.getUUID());
        return false;
    }

    public static void refreshViewing(ServerPlayer viewer, ServerPlayer subject) {
        if (!authorizedView(viewer, subject)) return;
        var snapshot = RevivalManager.snapshot(subject);
        var packet = new StateSyncPacket(view(viewer, subject, snapshot), viewer == subject ? 0 : 3);
        if (authorizedView(viewer, subject)) send(viewer, packet);
    }
    public static void sync(ServerPlayer player, BodySnapshot snapshot) {
        var rows = ROWS.computeIfAbsent(player.getUUID(), id -> new BodyViewRows.Cache()).get(snapshot);
        send(player, new StateSyncPacket(view(player, player, snapshot, rows), 0));
        var visual = MaimSyncPacket.from(snapshot);
        if (!visual.sameVisuals(LAST_VISUALS.get(player.getUUID()))) {
            CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> player), visual);
            LAST_VISUALS.put(player.getUUID(), visual);
        }
        for (UUID viewerId : VIEWERS.viewersOf(player.getUUID())) {
            ServerPlayer viewer = player.server.getPlayerList().getPlayer(viewerId);
            if (viewer == null) { VIEWERS.close(viewerId, player.getUUID()); continue; }
            if (viewer == player || !authorizedView(viewer, player)) continue;
            var packet = new StateSyncPacket(view(viewer, player, snapshot, rows), 3);
            if (authorizedView(viewer, player)) send(viewer, packet);
        }
    }
    public static void startTracking(ServerPlayer viewer, ServerPlayer subject) {
        send(viewer, MaimSyncPacket.from(RevivalManager.snapshot(subject)));
    }
    public static void stopTracking(ServerPlayer viewer, ServerPlayer subject) {
        send(viewer, MaimSyncPacket.empty(subject.getUUID()));
    }
    public static void sendRecap(ServerPlayer player, BodySnapshot snapshot, DamageLedger.Summary damage) {
        send(player, new StateSyncPacket(view(player, player, snapshot), 2, damage));
    }
    public static void treatmentStatus(ServerPlayer viewer, ServerPlayer subject, float progress, String message) {
        send(viewer, new TreatmentStatusPacket(subject.getUUID(), progress, message));
    }
    public static void send(ServerPlayer player, Object packet) {
        if (player.connection != null)
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
