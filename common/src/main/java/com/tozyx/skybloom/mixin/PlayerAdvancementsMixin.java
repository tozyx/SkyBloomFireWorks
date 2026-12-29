package com.tozyx.skybloom.mixin;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.gameplay.Progress;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerAdvancements.class)
abstract class PlayerAdvancementsMixin {
    @Shadow private ServerPlayer player;

    @Inject(method = {"award","revoke"}, at = @At("RETURN"))
    private void skybloom$changed(AdvancementHolder holder, String criterion, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() || !holder.id().getNamespace().equals(SkyBloom.ID)
                || !holder.id().getPath().startsWith("progression/") || player==null
                || player.server.getPlayerList().getPlayer(player.getUUID())!=player) return;
        var self=(PlayerAdvancements)(Object)this;
        Progress.changed(player,holder.id(),self.getOrStartProgress(holder).isDone());
    }

    @Inject(method = "reload", at = @At("RETURN"))
    private void skybloom$reload(ServerAdvancementManager manager, CallbackInfo ci) {
        if (player!=null && player.server.getPlayerList().getPlayer(player.getUUID())==player)
            Progress.reload(player,manager);
    }
}
