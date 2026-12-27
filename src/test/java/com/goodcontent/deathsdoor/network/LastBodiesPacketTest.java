package com.goodcontent.deathsdoor.network;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LastBodiesPacketTest {
    private static final ResourceLocation OVERWORLD = ResourceLocation.parse("minecraft:overworld");
    private static final ResourceLocation NETHER = ResourceLocation.parse("minecraft:the_nether");
    private final UUID viewer = UUID.randomUUID(), owner = UUID.randomUUID();
    private final Vec3 eye = new Vec3(.5, 64.5, .5);

    private LastBodiesPacket.Body body(UUID id, int x) {
        return new LastBodiesPacket.Body(id, OVERWORLD, new BlockPos(x, 64, 0), 93);
    }

    @Test void excludesSelfDistantSitesAndOtherDimensions() {
        var edge = body(owner, 64);
        var online = List.of(body(viewer, 1), edge, body(UUID.randomUUID(), -65));
        assertEquals(List.of(edge), LastBodiesPacket.nearby(online, viewer, OVERWORLD, eye).bodies());
        assertTrue(LastBodiesPacket.nearby(online, viewer, NETHER, eye).bodies().isEmpty());
    }

    @Test void rejectsCountsBeforeReadingBodyData() {
        for (int count : new int[]{-1, 1, LastBodiesPacket.MAX_BODIES + 1}) {
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                buf.writeVarInt(count);
                assertThrows(io.netty.handler.codec.DecoderException.class, () -> LastBodiesPacket.decode(buf));
                assertFalse(buf.isReadable());
            } finally { buf.release(); }
        }
    }

    @Test void maximumSnapshotRetainsClosestAndRoundTrips() {
        var sites = new java.util.ArrayList<LastBodiesPacket.Body>();
        var distant = body(owner, 30);
        sites.add(distant);
        for (int i = 0; i < LastBodiesPacket.MAX_BODIES; i++) sites.add(body(new UUID(10, i), 1));
        var packet = LastBodiesPacket.nearby(sites, viewer, OVERWORLD, eye);
        assertEquals(LastBodiesPacket.MAX_BODIES, packet.bodies().size());
        assertFalse(packet.bodies().contains(distant));
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LastBodiesPacket.encode(packet, buf);
            assertEquals(packet, LastBodiesPacket.decode(buf));
            assertFalse(buf.isReadable());
        } finally { buf.release(); }
    }

    @Test void snapshotsRoundTripReplacementAndRemoval() {
        var first = body(owner, -10);
        var next = body(owner, 20);
        var other = body(UUID.randomUUID(), 15);
        for (var sites : List.of(List.of(first, other), List.of(next, other), List.of(other), List.<LastBodiesPacket.Body>of())) {
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                LastBodiesPacket.encode(LastBodiesPacket.nearby(sites, viewer, OVERWORLD, eye), buf);
                assertEquals(sites, LastBodiesPacket.decode(buf).bodies());
                assertFalse(buf.isReadable());
            } finally {
                buf.release();
            }
        }
    }
}
