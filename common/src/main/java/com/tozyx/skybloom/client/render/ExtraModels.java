package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.SkyBloom;
import java.util.function.Function;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;

public final class ExtraModels {
    private ExtraModels() {}
    public static final ResourceLocation CRACKER=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"block/firecracker_loose");
    private static Function<ResourceLocation,BakedModel> lookup;

    public static void models(Function<ResourceLocation,BakedModel> resolver) { lookup=resolver; }
    static BakedModel get(ResourceLocation id) { return lookup==null ? null : lookup.apply(id); }
}
