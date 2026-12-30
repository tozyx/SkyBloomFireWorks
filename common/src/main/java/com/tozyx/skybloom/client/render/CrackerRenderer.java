package com.tozyx.skybloom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tozyx.skybloom.engine.CrackerChain;
import com.tozyx.skybloom.engine.EffectBatch;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** World-lit geometry only. Fuse tips and bursts stay in the emissive pass. */
final class CrackerRenderer implements CrackerChain.SolidSink {
    private static final RenderType PAPER=RenderType.entityTranslucent(
        ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));
    private final Minecraft mc=Minecraft.getInstance();
    private final PoseStack pose=new PoseStack();
    private final Quaternionf rotation=new Quaternionf();
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    // Render-thread scratch only. No world, entry or baked model survives the pass.
    private static final Long2IntOpenHashMap LIGHTS=new Long2IntOpenHashMap();
    static { LIGHTS.defaultReturnValue(-1); }
    private final BakedModel model=ExtraModels.get(ExtraModels.CRACKER);
    private final Vec3 eye;
    private final CrackerLights flashes;
    private Preview entry;
    private VertexConsumer vertices;

    private CrackerRenderer(Vec3 eye,CrackerLights flashes) {
        this.flashes=flashes;
        this.eye=eye;
        LIGHTS.clear();
    }

    static void draw(EffectBatch<Preview> batch,Vec3 eye,float partial,CrackerLights flashes) {
        for (var entry:batch.entries()) {
            if (entry.effect() instanceof CrackerChain && eye.distanceToSqr(entry.x(),entry.y(),entry.z())<64*64) {
                var pass=new CrackerRenderer(eye,flashes);
                pass.render(batch,partial,false);
                pass.render(batch,partial,true);
                return;
            }
        }
    }

    private void render(EffectBatch<Preview> batch,float partial,boolean paper) {
        if (!paper && (model==null || model==mc.getModelManager().getMissingModel())) return;
        var buffers=mc.renderBuffers().bufferSource();
        var type=paper ? PAPER : Sheets.cutoutBlockSheet();
        vertices=null;
        for (var item:batch.entries()) {
            if (!(item.effect() instanceof CrackerChain chain)) continue;
            double distance=eye.distanceToSqr(item.x(),item.y(),item.z());
            if (distance>(paper ? 32*32 : 64*64)) continue;
            entry=item;
            chain.solids(partial,this,paper,distance>16*16 ? 30 : batch.detail().embers());
        }
        if (vertices!=null) buffers.endBatch(type);
    }

    private int light(float x,float y,float z) {
        pos.set(entry.x()+x,entry.y()+y,entry.z()+z);
        long key=pos.asLong();
        int value=LIGHTS.get(key);
        if (value<0) {
            value=LevelRenderer.getLightColor(mc.level,pos);
            LIGHTS.put(key,value);
        }
        return flashes.illuminate(value,(float)(entry.x()-eye.x+x),(float)(entry.y()-eye.y+y),
            (float)(entry.z()-eye.z+z));
    }

    @Override public void body(float x,float y,float z,float dx,float dy,float dz) {
        if (vertices==null) vertices=mc.renderBuffers().bufferSource().getBuffer(Sheets.cutoutBlockSheet());
        pose.pushPose();
        pose.translate(entry.x()-eye.x+x,entry.y()-eye.y+y,entry.z()-eye.z+z);
        pose.mulPose(rotation.rotationTo(0,1,0,dx,dy,dz));
        pose.translate(-.5,-.5,-.5);
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(),vertices,Blocks.AIR.defaultBlockState(),
            model,1,1,1,light(x,y,z),OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override public void paper(int id,float x,float y,float z,float dx,float dy,float dz,float tilt,int rgb,float alpha) {
        if (vertices==null) vertices=mc.renderBuffers().bufferSource().getBuffer(PAPER);
        int light=light(x,y,z);
        int color=rgb | (int)(255*alpha)<<24;
        x+=(float)(entry.x()-eye.x);
        y+=(float)(entry.y()-eye.y);
        z+=(float)(entry.z()-eye.z);
        float w=.021f-.20f*Math.abs(dy);
        float wy=(id%2==0 ? .011f : -.011f)*tilt;
        vertex(x-dx,y-dy-wy,z-dz-w,0,0,color,light);
        vertex(x-dx,y-dy+wy,z-dz+w,0,1,color,light);
        vertex(x+dx,y+dy+wy,z+dz+w,1,1,color,light);
        vertex(x+dx,y+dy-wy,z+dz-w,1,0,color,light);
    }

    private void vertex(float x,float y,float z,float u,float v,int color,int light) {
        vertices.addVertex(x,y,z).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(light).setNormal(0,1,0);
    }
}
