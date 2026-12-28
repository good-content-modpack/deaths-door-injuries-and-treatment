package com.goodcontent.deathsdoor.mixin;

import com.goodcontent.deathsdoor.records.LifeMetric;
import com.goodcontent.deathsdoor.records.LifeRecords;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Placed cakes bypass Player.eat(); observe only the actual native bite's food change. */
@Mixin(CakeBlock.class)
abstract class LifeNativeCakeMixin {
    @Inject(method = "eat", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/food/FoodData;eat(IF)V"), require = 1, allow = 1)
    private static void deathsDoor$beforeBite(LevelAccessor level, BlockPos pos, BlockState state, Player player,
            CallbackInfoReturnable<InteractionResult> callback, @Share("lifeHungerBeforeBite") LocalIntRef before) {
        if (player instanceof ServerPlayer) before.set(player.getFoodData().getFoodLevel());
    }

    @Inject(method = "eat", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/food/FoodData;eat(IF)V", shift = At.Shift.AFTER), require = 1, allow = 1)
    private static void deathsDoor$afterBite(LevelAccessor level, BlockPos pos, BlockState state, Player player,
            CallbackInfoReturnable<InteractionResult> callback, @Share("lifeHungerBeforeBite") LocalIntRef before) {
        if (player instanceof ServerPlayer serverPlayer) {
            int restored = player.getFoodData().getFoodLevel() - before.get();
            if (restored > 0) LifeRecords.add(serverPlayer, LifeMetric.HUNGER_RESTORED, restored);
        }
    }
}
