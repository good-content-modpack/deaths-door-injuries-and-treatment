package com.goodcontent.deathsdoor.mixin;

import com.goodcontent.deathsdoor.RevivalManager;
import com.goodcontent.deathsdoor.records.LifeRecords;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.ForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerPlayer.class)
public abstract class ServerDeathMixin {
    @Unique private boolean revival$dispatchingDeath;

    @WrapMethod(method = "die")
    private void revival$onlyOneDeath(DamageSource source, Operation<Void> nativeDeath) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (revival$dispatchingDeath || RevivalManager.isFinalized(player)) return;
        revival$dispatchingDeath = true;
        try {
            LifeRecords.beginDeath(player);
            nativeDeath.call(source);
        } catch (RuntimeException | Error failure) {
            if (!RevivalManager.isFinalized(player)) {
                try { RevivalManager.canceledDeath(player); }
                catch (RuntimeException | Error rollback) { if (rollback != failure) failure.addSuppressed(rollback); }
            }
            throw failure;
        } finally {
            LifeRecords.canceledDeath(player); // also discard an attempt if native code returned before dispatch
            revival$dispatchingDeath = false;
        }
    }

    @Redirect(method = "die", at = @At(value = "INVOKE", target = "Lnet/minecraftforge/common/ForgeHooks;onLivingDeath(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;)Z", remap = false))
    private boolean revival$confirmedDeath(LivingEntity entity, DamageSource source) {
        boolean canceled = ForgeHooks.onLivingDeath(entity, source);
        if (!canceled) RevivalManager.finalDeath((ServerPlayer) entity, source);
        else RevivalManager.canceledDeath((ServerPlayer) entity);
        return canceled;
    }
}
