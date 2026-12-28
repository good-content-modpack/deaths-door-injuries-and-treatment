package com.goodcontent.deathsdoor.network;

import com.goodcontent.deathsdoor.state.Region;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

final class BodyViewCodecTest {
    private static List<BodyView.RegionView> rows() {
        return Arrays.stream(Region.values()).map(r -> new BodyView.RegionView(r, Map.of(), 0, Map.of())).toList();
    }
    private static BodyView view(List<BodyView.RegionView> rows) {
        return new BodyView(new UUID(0, 4), "Subject", 8, 20, false, 0, 0, 0, 0, 1, 2, rows, false, 0);
    }

    @Test void fixedWireRegionsMustBeCompleteAndInOrdinalOrder() {
        var rows = new ArrayList<>(rows());
        assertThrows(IllegalArgumentException.class, () -> view(rows.subList(1, rows.size())));
        Collections.swap(rows, 0, 1);
        assertThrows(IllegalArgumentException.class, () -> view(rows));
        rows.set(0, rows.get(1));
        assertThrows(IllegalArgumentException.class, () -> view(rows));
        assertEquals(Region.HEAD, view(rows()).region(Region.HEAD).region());
    }

    @Test void malformedModeIsRejectedBeforeOptionalPayloadReadOrDispatch() {
        var body = view(rows());
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int mode : new int[]{-1, 4, 257}) {
                assertThrows(IllegalArgumentException.class, () -> new StateSyncPacket(body, mode));
                buf.clear();
                BodyView.write(body, buf);
                buf.writeVarInt(mode); // Deliberately no trailing summaries.
                assertThrows(IllegalArgumentException.class, () -> StateSyncPacket.decode(buf));
            }
            for (int mode = 0; mode <= 3; mode++) {
                buf.clear();
                StateSyncPacket.encode(new StateSyncPacket(body, mode), buf);
                var packet = StateSyncPacket.decode(buf);
                assertEquals(mode, packet.mode());
                assertEquals(body.playerId(), packet.view().playerId());
                assertEquals(0, buf.readableBytes());
            }
        } finally { buf.release(); }
    }
}
