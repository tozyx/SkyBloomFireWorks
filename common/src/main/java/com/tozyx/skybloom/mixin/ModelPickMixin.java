package com.tozyx.skybloom.mixin;

import com.tozyx.skybloom.client.selection.ModelSelection;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(GameRenderer.class)
abstract class ModelPickMixin {
    // Keep vanilla entity priority, interaction distance checks and spectator handling.
    @Redirect(method="pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
        at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
    private HitResult skybloom$pick(Entity entity,double reach,float partial,boolean fluids) {
        return ModelSelection.pick(entity,reach,partial,fluids);
    }
}
