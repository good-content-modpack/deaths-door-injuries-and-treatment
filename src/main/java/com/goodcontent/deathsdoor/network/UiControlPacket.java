package com.goodcontent.deathsdoor.network;

import com.goodcontent.deathsdoor.client.ClientRevivalState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record UiControlPacket(String operation, String text, float progress, int delay) {
    public static final String REVIEW_OPT_IN = "deathsdoor.client.allowReviewControls";

    public static void encode(UiControlPacket p, FriendlyByteBuf b) {
        b.writeUtf(p.operation, 32); b.writeUtf(p.text, 512); b.writeFloat(p.progress); b.writeVarInt(p.delay);
    }

    public static UiControlPacket decode(FriendlyByteBuf b) {
        return new UiControlPacket(b.readUtf(32), b.readUtf(512), b.readFloat(), b.readVarInt());
    }

    public static void handle(UiControlPacket p, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        if (allowDispatch(p.operation, () -> System.getProperty(REVIEW_OPT_IN))) {
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientRevivalState.control(p)));
        }
        context.setPacketHandled(true);
    }

    static boolean allowDispatch(String operation, Supplier<String> localSetting) {
        if (!"capture".equals(operation) && !"presentation".equals(operation)) return true;
        try { return "true".equalsIgnoreCase(localSetting.get()); }
        catch (SecurityException unavailable) { return false; }
    }
}
