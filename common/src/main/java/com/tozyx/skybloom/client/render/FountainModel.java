package com.tozyx.skybloom.client.render;

import com.google.gson.Gson;
import com.tozyx.skybloom.SkyBloom;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** Bake the Blockbench mesh into ordinary block and inventory quads on atlas reload. */
public final class FountainModel {
    private static final ResourceLocation ID=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"volcano_fountain");
    private static final float[][][] FACES=load();

    private static float[][][] load() {
        var input=FountainModel.class.getResourceAsStream("/assets/skybloom/fountain_quads.json");
        try (var reader=new InputStreamReader(Objects.requireNonNull(input),StandardCharsets.UTF_8)) {
            return new Gson().fromJson(reader,float[][][].class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static BakedModel bake(ModelResourceLocation key,BakedModel base) {
        if (key==null || !ID.equals(key.id()) || base==null) return base;
        var sprite=base.getParticleIcon();
        var faces=new ArrayList<BakedQuad>(FACES.length);
        for (var face:FACES) faces.add(quad(face,sprite));
        var sides=new EnumMap<Direction,List<BakedQuad>>(Direction.class);
        for (var side:Direction.values()) sides.put(side,List.of());
        return new SimpleBakedModel(faces,sides,false,true,true,sprite,base.getTransforms(),base.getOverrides());
    }

    private static BakedQuad quad(float[][] face,TextureAtlasSprite sprite) {
        var start=new Vector3f(face[0]);
        var normal=new Vector3f(face[1]).sub(start).cross(new Vector3f(face[2]).sub(start)).normalize();
        int packed=(Math.round(normal.x*127)&255) | (Math.round(normal.y*127)&255)<<8
            | (Math.round(normal.z*127)&255)<<16;
        int[] data=new int[32];
        for (int i=0;i<4;i++) {
            float[] v=face[i];
            int offset=8*i;
            // Free-format coordinates are centered on the base, UVs span 0..16.
            data[offset]=Float.floatToRawIntBits(.5f+v[0]/16);
            data[offset+1]=Float.floatToRawIntBits(v[1]/16);
            data[offset+2]=Float.floatToRawIntBits(.5f+v[2]/16);
            data[offset+3]=-1;
            data[offset+4]=Float.floatToRawIntBits(sprite.getU(v[3]/16));
            data[offset+5]=Float.floatToRawIntBits(sprite.getV(v[4]/16));
            data[offset+7]=packed;
        }
        return new BakedQuad(data,-1,Direction.getNearest(normal.x,normal.y,normal.z),sprite,true);
    }
}
