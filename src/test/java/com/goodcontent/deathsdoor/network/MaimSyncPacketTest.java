package com.goodcontent.deathsdoor.network;

import java.util.UUID;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import com.goodcontent.deathsdoor.client.ClientRevivalState;
import com.goodcontent.deathsdoor.state.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MaimSyncPacketTest {
    @Test void countsAreFixedAndDefensivelyCopiedAtBothBoundaries() {
        var id = UUID.randomUUID();
        int length = Region.values().length * MaimType.values().length;
        assertThrows(IllegalArgumentException.class, () -> new MaimSyncPacket(id, new int[length - 1]));
        assertThrows(IllegalArgumentException.class, () -> new MaimSyncPacket(id, new int[length + 1]));
        var counts = new int[length];
        counts[0] = -1;
        assertThrows(IllegalArgumentException.class, () -> new MaimSyncPacket(id, counts));
        counts[0] = 1_000_001;
        assertThrows(IllegalArgumentException.class, () -> new MaimSyncPacket(id, counts));
        counts[0] = 3;
        var packet = new MaimSyncPacket(id, counts);
        counts[0] = 9;
        packet.counts()[0] = 77;
        assertEquals(3, packet.counts()[0]);
    }

    @Test void freshTrackAndRecoveryUseAuthoritativeArmFactorWithoutInspection() {
        var id = UUID.randomUUID();
        var state = new BodyState();
        state.addMaim(Region.LEFT_ARM, MaimType.CRACKED, 0);
        var snapshot = BodySnapshot.of(id, 20, 20, state, 0);
        var packet = MaimSyncPacket.from(snapshot);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            MaimSyncPacket.encode(packet, buf);
            var decoded = MaimSyncPacket.decode(buf);
            assertTrue(decoded.sameVisuals(packet));
            assertEquals(1 - snapshot.regionalReduction(Region.LEFT_ARM), decoded.armFactor());
            ClientRevivalState.acceptMaims(decoded);
            assertTrue(ClientRevivalState.get(id).isEmpty()); // no inspection view needed
            assertTrue(ClientRevivalState.trackedArmFactor(id) < 1);
            var empty = MaimSyncPacket.empty(id);
            assertFalse(empty.sameVisuals(packet));
            ClientRevivalState.acceptMaims(empty);
            assertEquals(1, ClientRevivalState.trackedArmFactor(id));
            assertEquals(0, ClientRevivalState.count(id, Region.LEFT_ARM, MaimType.CRACKED));
            assertThrows(IllegalArgumentException.class, () -> new MaimSyncPacket(id, packet.counts(), Double.NaN));
        } finally {
            ClientRevivalState.acceptMaims(MaimSyncPacket.empty(id));
            buf.release();
        }
    }
}
