package com.tozyx.skybloom.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.compat.iris.ShaderPack;
import com.tozyx.skybloom.engine.SparklerSpray;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

public final class SparklerRenderer {
    private SparklerRenderer() {}
    public static final ResourceLocation ICON=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"item/sparkler_icon");

    public static BakedModel inventoryIcon(BakedModel fallback) {
        var icon=ExtraModels.get(ICON);
        return icon==null || icon==Minecraft.getInstance().getModelManager().getMissingModel()?fallback:icon;
    }

    public static final ResourceLocation WIRE=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"item/sparkler_wire");
    public static final ResourceLocation COATING=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"item/sparkler_coating");
    private static final SparklerTrail[] trails=new SparklerTrail[32];
    private static int clock;
    private static final ResourceLocation WHITE=ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final long[] reportedStart={Long.MIN_VALUE,Long.MIN_VALUE};

    private static final SparklerBatch hands=new SparklerBatch(2,true);
    private static final SparklerBatch world=new SparklerBatch(trails.length-2,false);
    private static final SparkRenderer renderer=new SparkRenderer(false);
    private static boolean collecting,fallback,reportedDraw;

    public static void beginFrame() {
        hands.clear();
        world.clear();
        collecting=true;
    }

    public static void finishWorld() {
        flush(world);
    }

    public static void finishHands() {
        collecting=false;
        flush(hands);
    }

    private static void flush(SparklerBatch batch) {
        if (!batch.alive()) return;
        try {
            if (fallback) return;
            var caps=org.lwjgl.opengl.GL.getCapabilities();
            if (!caps.OpenGL33 && !caps.GL_ARB_instanced_arrays)
                throw new IllegalStateException("Instanced arrays unavailable");
            batch.draw(renderer);
            if (batch==hands && !reportedDraw && hands.steady() && Preview.settings().diagnostics()) {
                reportedDraw=true;
                com.mojang.logging.LogUtils.getLogger().info("Sparkler hand batch submitted: {} instances",renderer.frameSparks());
            }
        } catch (RuntimeException failure) {
            fallback=true;
            renderer.close();
            com.mojang.logging.LogUtils.getLogger().warn("Switching sparkler effects to emissive quads",failure);
        } finally {
            batch.clear();
        }
    }

    static void clear() {
        collecting=fallback=reportedDraw=false;
        hands.clear();
        world.clear();
        renderer.close();
        Arrays.fill(trails,null);
        Arrays.fill(reportedStart,Long.MIN_VALUE);
    }

    static void tick(ClientLevel level) {
        clock++;
        for (int i=0;i<trails.length;i++) {
            var trail=trails[i];
            if (trail!=null && (clock-trail.seen>2 || trail.stack.get()==null ||
                level.getGameTime()-trail.start>=SparklerSpray.BURN)) trails[i]=null;
        }
    }

    private static SparklerTrail trail(ItemStack stack,ItemDisplayContext context,long start) {
        // Reserve both first-person hands even when many players are in view.
        if (context.firstPerson()) {
            int hand=context==ItemDisplayContext.FIRST_PERSON_LEFT_HAND?0:1;
            var current=trails[hand];
            if (current==null || current.start!=start || current.stack.get()!=stack)
                trails[hand]=new SparklerTrail(stack,context,start);
            return trails[hand];
        }
        int free=-1;
        for (int i=2;i<trails.length;i++) {
            var current=trails[i];
            if (current==null) {
                if (free<0) free=i;
            } else if (current.context==context && current.stack.get()==stack) {
                if (current.start==start) return current;
                free=i;
                break;
            }
        }
        return free<0?null:(trails[free]=new SparklerTrail(stack,context,start));
    }

    public static boolean render(ItemStack stack,ItemDisplayContext context,boolean left,PoseStack pose,
            MultiBufferSource buffers,int light,int overlay,BakedModel model,long start,float age) {
        var mc=Minecraft.getInstance();
        var wire=ExtraModels.get(WIRE);
        var coating=ExtraModels.get(COATING);
        var missing=mc.getModelManager().getMissingModel();
        boolean split=wire!=null && coating!=null && wire!=missing && coating!=missing;
        var renderer=mc.getBlockRenderer().getModelRenderer();
        var air=Blocks.AIR.defaultBlockState();
        pose.pushPose();
        try {
            // Lift the grip slightly so the last part of the burn stays in frame.
            if (context.firstPerson()) pose.translate(0,.10,0);
            model.getTransforms().getTransform(context).apply(left,pose);
            pose.translate(-.5,-.5,-.5);
            var solid=buffers.getBuffer(Sheets.cutoutBlockSheet());
            renderer.renderModel(pose.last(),solid,air,split?wire:model,1,1,1,light,overlay);
            // The wire spans y=3..15. Only the coating above y=6 contracts.
            float length=SparklerSpray.length(age);
            pose.translate(0,6/16f,0);
            if (split && length>.001f) {
                pose.pushPose();
                try {
                    pose.scale(1,length,1);
                    pose.translate(0,-6/16f,0);
                    renderer.renderModel(pose.last(),solid,air,coating,1,1,1,light,overlay);
                } finally {
                    pose.popPose();
                }
            }
            if (ShaderPack.shadow()) return true;
            pose.translate(.5,9/16f*length,.5);
            var matrix=pose.last().pose();
            float distanceSq=matrix.m30()*matrix.m30()+matrix.m31()*matrix.m31()+matrix.m32()*matrix.m32();
            if (!context.firstPerson() && distanceSq>48*48) return true;
            var trail=trail(stack,context,start);
            if (trail!=null) {
                trail.seen=clock;
                int count=context.firstPerson()?56:distanceSq<100?32:distanceSq<400?16:6;
                if (collecting && !fallback) {
                    (context.firstPerson()?hands:world).add(trail,matrix,age,count);
                } else {
                    // Inventory entity previews and unsupported GL drivers have no world pass.
                    trail.transform.set(matrix);
                    trail.age=age;
                    trail.count=count;
                    var sparks=buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE,false));
                    trail.emit(mc.gameRenderer.getMainCamera(),null,sparks);
                }
                int hand=left?0:1;
                if (context.firstPerson() && reportedStart[hand]!=start && Preview.settings().diagnostics()) {
                    reportedStart[hand]=start;
                    reportedDraw=false;
                    com.mojang.logging.LogUtils.getLogger().info(
                        "Sparkler hand={} splitModels={} age={} tip=({}, {}, {}) sparks={}",
                        context,split,age,matrix.m30(),matrix.m31(),matrix.m32(),count);
                }
            }
            return true;
        } finally {
            pose.popPose();
        }
    }
}
