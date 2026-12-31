package com.tozyx.skybloom.mixin;

import com.tozyx.skybloom.gameplay.Progress;
import java.util.Collection;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.AdvancementCommands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AdvancementCommands.class)
abstract class AdvancementCommandsMixin {
    // The root may never have been earned. Detect the whole selection before vanilla
    // skips unearned criteria, including players with only partial counters.
    @Inject(method = "perform", at = @At("HEAD"))
    private static void skybloom$reset(CommandSourceStack source, Collection<ServerPlayer> players,
            @Coerce Object action, Collection<AdvancementHolder> targets, CallbackInfoReturnable<Integer> ci) {
        if (action instanceof Enum<?> mode && mode.name().equals("REVOKE")
                && targets.size()==source.getServer().getAdvancements().getAllAdvancements().size()) {
            players.forEach(Progress::resetStatistics);
        }
    }
}
