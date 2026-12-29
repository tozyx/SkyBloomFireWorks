package com.tozyx.skybloom.fabric.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyMapping.class)
abstract class GuideKeyMixin {
    @Shadow @Final private static Map<String,KeyMapping> ALL;
    @Shadow @Final private static Map<InputConstants.Key,KeyMapping> MAP;

    // Vanilla dispatches a key to one mapping. The screen-only lookup never needs that slot.
    @Inject(method="resetMapping",at=@At("RETURN"))
    private static void skybloom$preserveGameplayKeys(CallbackInfo ci) {
        var guide=ALL.get("key.skybloom.guide");
        if (guide==null || guide.isUnbound()) return;
        var key=InputConstants.getKey(guide.saveString());
        if (MAP.get(key)!=guide) return;
        MAP.remove(key);
        for (var other:ALL.values()) {
            if (other!=guide && other.same(guide)) MAP.put(key,other);
        }
    }
}
