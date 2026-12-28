package com.goodcontent.deathsdoor.review;

import com.goodcontent.deathsdoor.heartreview.LocalReviewPublisher;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.network.ServerConnectionListener;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.IOException;
import java.net.InetAddress;

@Mixin(IntegratedServer.class)
abstract class LocalReviewPublisherMixin implements LocalReviewPublisher {
    @Unique private static final ThreadLocal<Boolean> deathsdoor$reviewBind = new ThreadLocal<>();

    @Override public boolean deathsdoor$publishReviewOnLoopback(int port) {
        var server = (IntegratedServer) (Object) this;
        deathsdoor$reviewBind.set(true);
        try {
            server.setUsesAuthentication(false);
            boolean published = server.publishServer(GameType.SURVIVAL, false, port);
            if (!published) server.setUsesAuthentication(true);
            return published;
        } finally {
            deathsdoor$reviewBind.remove();
        }
    }

    @Redirect(method = "publishServer", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/server/network/ServerConnectionListener;startTcpServerListener(Ljava/net/InetAddress;I)V"))
    private void deathsdoor$bindReview(ServerConnectionListener listener, InetAddress requested, int port) throws IOException {
        InetAddress address = Boolean.TRUE.equals(deathsdoor$reviewBind.get())
                ? InetAddress.getByAddress(new byte[]{127, 0, 0, 1}) : requested;
        listener.startTcpServerListener(address, port);
    }
}
