package com.goodcontent.deathsdoor.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** A complete replacement, including an empty list when the last nearby body disappears. */
public record LastBodiesPacket(List<Body> bodies) {
    public static final int RANGE = 64;
    static final int MAX_BODIES = 1024;
    private static final int MIN_BODY_BYTES = 16 + 1 + 8 + 1; // UUID, string length prefix, BlockPos, layers
    public LastBodiesPacket {
        if (bodies.size() > MAX_BODIES) throw new IllegalArgumentException("Too many last bodies");
        bodies = List.copyOf(bodies);
    }
    public record Body(UUID owner, ResourceLocation dimension, BlockPos pos, int layers) {}

    public static int layers(Player player) {
        int mask = 0;
        for (var part : PlayerModelPart.values())
            if (player.isModelPartShown(part)) mask |= part.getMask();
        return mask;
    }

    static LastBodiesPacket nearby(List<Body> online, UUID viewer, ResourceLocation dimension, Vec3 eye) {
        var nearby = online.stream().filter(body -> !body.owner.equals(viewer)
                && body.dimension.equals(dimension)
                && body.pos.distToCenterSqr(eye) <= RANGE * RANGE).toList();
        if (nearby.size() > MAX_BODIES) nearby = nearby.stream()
                .sorted(Comparator.comparingDouble(body -> body.pos.distToCenterSqr(eye)))
                .limit(MAX_BODIES).toList();
        return new LastBodiesPacket(nearby);
    }

    static void encode(LastBodiesPacket packet, FriendlyByteBuf buf) {
        buf.writeCollection(packet.bodies, (out, body) -> {
            out.writeUUID(body.owner);
            out.writeResourceLocation(body.dimension);
            out.writeBlockPos(body.pos);
            out.writeByte(body.layers);
        });
    }

    static LastBodiesPacket decode(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_BODIES || count > buf.readableBytes() / MIN_BODY_BYTES)
            throw new DecoderException("Invalid last-bodies count");
        var bodies = new ArrayList<Body>(count);
        for (int i = 0; i < count; i++)
            bodies.add(new Body(buf.readUUID(), buf.readResourceLocation(), buf.readBlockPos(), buf.readUnsignedByte()));
        return new LastBodiesPacket(bodies);
    }

    static void handle(LastBodiesPacket packet, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> com.goodcontent.deathsdoor.client.LastBodyRenderer.accept(packet));
        context.get().setPacketHandled(true);
    }
}
