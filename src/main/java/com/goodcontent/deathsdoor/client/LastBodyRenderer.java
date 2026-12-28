package com.goodcontent.deathsdoor.client;

import com.goodcontent.deathsdoor.RevivalMod;
import com.goodcontent.deathsdoor.network.LastBodiesPacket;
import com.mojang.math.Axis;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.SplittableRandom;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Vanilla owns persistence. Remote sites are a connection-local snapshot. */
@Mod.EventBusSubscriber(modid = RevivalMod.MOD_ID, value = Dist.CLIENT)
public final class LastBodyRenderer {
    private static final float PLAYER_SCALE = .9375f; // PlayerRenderer.scale in 1.20.1
    private static PlayerModel<AbstractClientPlayer> wide, slim;
    private static PoseAngles widePose, slimPose;
    private static final SitePoses SITE_POSES = new SitePoses();
    private static List<LastBodiesPacket.Body> remote = List.of();
    private LastBodyRenderer() {}

    public static void accept(LastBodiesPacket packet) {
        remote = packet.bodies();
        SITE_POSES.remote(remote.stream().map(body -> new Site(body.dimension(), body.pos()))
                .collect(java.util.stream.Collectors.toSet()));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        remote = List.of(); SITE_POSES.remote(Set.of()); SITE_POSES.local(null);
        widePose = slimPose = null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        var level = mc.level;
        if (player == null || level == null || !player.isAlive()) return;
        var death = player.getLastDeathLocation().orElse(null);
        SITE_POSES.local(death == null ? null : Site.from(death));
        if (death != null) draw(event, death, player.getModelName(), player.getSkinTextureLocation(), LastBodiesPacket.layers(player));
        for (var body : remote) {
            if (!level.dimension().location().equals(body.dimension())) continue;
            var info = player.connection.getPlayerInfo(body.owner());
            if (info != null) draw(event, GlobalPos.of(level.dimension(), body.pos()),
                    info.getModelName(), info.getSkinLocation(), body.layers());
        }
    }

    private static void draw(RenderLevelStageEvent event, GlobalPos death, String modelName, ResourceLocation texture, int layers) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (!level.dimension().equals(death.dimension())) return;
        var pos = death.pos();
        var camera = event.getCamera().getPosition();
        if (pos.distToCenterSqr(camera) > LastBodiesPacket.RANGE * LastBodiesPacket.RANGE || !level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) return;

        // The saved position is the feet block, which can itself contain a slab or snow.
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        double floor = pos.getY() + supportHeight(shape, .5, .5);
        boolean narrowModel = "slim".equals(modelName);
        var model = narrowModel ? slim : wide;
        if (model == null) return;
        var angles = SITE_POSES.angles(Site.from(death));
        if ((narrowModel ? slimPose : widePose) != angles) {
            applyPose(model, angles);
            if (narrowModel) slimPose = angles;
            else widePose = angles;
        }
        model.hat.visible = (layers & PlayerModelPart.HAT.getMask()) != 0;
        model.jacket.visible = (layers & PlayerModelPart.JACKET.getMask()) != 0;
        model.leftSleeve.visible = (layers & PlayerModelPart.LEFT_SLEEVE.getMask()) != 0;
        model.rightSleeve.visible = (layers & PlayerModelPart.RIGHT_SLEEVE.getMask()) != 0;
        model.leftPants.visible = (layers & PlayerModelPart.LEFT_PANTS_LEG.getMask()) != 0;
        model.rightPants.visible = (layers & PlayerModelPart.RIGHT_PANTS_LEG.getMask()) != 0;

        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        var skin = RenderType.entityTranslucent(texture);
        pose.pushPose();
        try {
            pose.translate(pos.getX() + .5 - camera.x, floor + .15 - camera.y, pos.getZ() + .5 - camera.z);
            // Vanilla saves no yaw. Pick a stable heading, never the live camera's rotation.
            pose.mulPose(Axis.YP.rotationDegrees(Math.floorMod(Long.hashCode(pos.asLong()), 360)));
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pose.scale(PLAYER_SCALE, PLAYER_SCALE, PLAYER_SCALE);
            pose.translate(0, -.5, 0); // centre the -8..24 pixel model over the death block
            model.renderToBuffer(pose, buffers.getBuffer(skin), LevelRenderer.getLightColor(level, pos),
                    OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
            buffers.endBatch(skin);
        } finally {
            pose.popPose();
        }
    }

    // Bake both meshes with the other renderers, not on the first frame after death.
    @Mod.EventBusSubscriber(modid = RevivalMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Models {
        @SubscribeEvent
        public static void reload(EntityRenderersEvent.AddLayers event) {
            var models = event.getEntityModels();
            wide = new PlayerModel<>(models.bakeLayer(ModelLayers.PLAYER), false);
            slim = new PlayerModel<>(models.bakeLayer(ModelLayers.PLAYER_SLIM), true);
            widePose = slimPose = null;
        }
    }

    static double supportHeight(VoxelShape shape, double x, double z) {
        double[] top = {0};
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            if (x >= minX && x <= maxX && z >= minZ && z <= maxZ) top[0] = Math.max(top[0], maxY);
        });
        return top[0];
    }

    record PoseAngles(float head, float rightArm, float leftArm, float rightLeg, float leftLeg) {
        static PoseAngles fromSeed(long seed) {
            var random = new SplittableRandom(seed);
            return new PoseAngles(random.nextFloat(-.24f, .24f), random.nextFloat(.12f, .62f), -random.nextFloat(.12f, .62f),
                    random.nextFloat(.04f, .23f), -random.nextFloat(.04f, .23f));
        }
    }

    record Site(ResourceLocation dimension, BlockPos pos) {
        static Site from(GlobalPos p) { return new Site(p.dimension().location(), p.pos()); }
    }

    static final class SitePoses {
        private final java.util.Map<Site, PoseAngles> cache = new HashMap<>();
        private Set<Site> remote = Set.of();
        private Site local;
        void remote(Set<Site> sites) { remote = Set.copyOf(sites); prune(); }
        void local(Site site) { if (!Objects.equals(local, site)) { local = site; prune(); } }
        PoseAngles angles(Site site) {
            return cache.computeIfAbsent(site, pos -> PoseAngles.fromSeed(pos.pos().asLong() ^ pos.dimension().hashCode()));
        }
        private void prune() { cache.keySet().removeIf(pos -> !pos.equals(local) && !remote.contains(pos)); }
    }

    // A separate, unanimated model: no live-player pose, equipment, nameplate or render layers.
    static void poseBody(PlayerModel<?> body, long seed) { applyPose(body, PoseAngles.fromSeed(seed)); }
    private static void applyPose(PlayerModel<?> body, PoseAngles angles) {
        body.young = false; // No LivingEntityRenderer to override EntityModel's child default.
        body.head.z = -3;
        body.head.yRot = angles.head();
        body.rightArm.zRot = angles.rightArm();
        body.leftArm.zRot = angles.leftArm();
        body.rightLeg.zRot = angles.rightLeg();
        body.leftLeg.zRot = angles.leftLeg();
        body.hat.copyFrom(body.head);
        body.jacket.copyFrom(body.body);
        body.rightSleeve.copyFrom(body.rightArm);
        body.leftSleeve.copyFrom(body.leftArm);
        body.rightPants.copyFrom(body.rightLeg);
        body.leftPants.copyFrom(body.leftLeg);
    }
}
