package com.tozyx.skybloom.compat.mixin;

import com.tozyx.skybloom.compat.sodium.SodiumSettings;
import net.caffeinemc.mods.sodium.client.config.structure.StatefulOption;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.config.structure.StatefulOption", remap = false)
abstract class SodiumOptionMixin {
    @Inject(method = "modifyValue(Ljava/lang/Object;)V", at = @At("RETURN"), require = 0)
    private void skybloom$syncPreset(Object value, CallbackInfo ci) {
        if (((StatefulOption<?>)(Object)this).getStorage() instanceof SodiumSettings settings)
            settings.optionChanged(value);
    }
}
