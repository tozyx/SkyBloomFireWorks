package com.tozyx.skybloom.client.selection;

import com.mojang.blaze3d.vertex.*;
import com.tozyx.skybloom.client.launch.BoxCaps;
import com.tozyx.skybloom.crafting.FireworkTable;
import com.tozyx.skybloom.launch.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

public final class ModelSelection {
    private record Key(BlockState state,BakedModel base,BakedModel barrel,BakedModel emptyBarrel,
                       int yaw,int tilt,int mask) {}
    private record Geometry(SelectionMesh mesh,List<SelectionMesh.Edge> lines) {}
    private static final Map<Key,Geometry> CACHE=new LinkedHashMap<>(32,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key,Geometry> entry) { return size()>64; }
    };
    private static BakedModel missing;

    private static boolean supported(BlockState state) {
        var b=state.getBlock();
        return b instanceof LauncherBlock || b instanceof FireworkTable || b instanceof FirecrackerBlock
            || b instanceof SprayBlock;
    }

    private static SelectionMesh decode(BakedModel model,BlockState state) {
        var result=new SelectionMesh();
        var random=RandomSource.create(42);
        for (int i=0;i<=6;i++) {
            random.setSeed(42);
            for (var quad:model.getQuads(state,i==6?null:Direction.values()[i],random)) {
                int[] data=quad.getVertices();
                int stride=data.length/4;
                if (stride<3 || result.faces.size()>=4096) return new SelectionMesh();
                Vec3[] v=new Vec3[4];
                for (int k=0;k<4;k++) {
                    int j=k*stride;
                    v[k]=new Vec3(Float.intBitsToFloat(data[j]),Float.intBitsToFloat(data[j+1]),
                        Float.intBitsToFloat(data[j+2]));
                }
                result.quad(v[0],v[1],v[2],v[3]);
            }
        }
        return result;
    }

    private static Geometry bake(Key key) {
        var mesh=decode(key.base,key.state);
        String id=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(key.state.getBlock()).getPath();
        var property=key.state.getBlock().getStateDefinition().getProperty("loaded");
        boolean loaded=property instanceof net.minecraft.world.level.block.state.properties.BooleanProperty flag
            && key.state.getValue(flag);
        var outline=OutlineModel.find(key.barrel!=null?"tube_base":id,loaded && key.barrel==null);
        if (outline==null && loaded && (id.equals("launch_tube") || id.equals("creative_launch_tube"))) {
            var empty=key.state.setValue((net.minecraft.world.level.block.state.properties.BooleanProperty)property,false);
            var model=Minecraft.getInstance().getBlockRenderer().getBlockModel(empty);
            if (model!=missing) outline=decode(model,empty);
        }
        // Copy before adding a moving barrel or pick-only caps. Resource meshes are shared.
        var visual=new SelectionMesh();
        visual.append(outline==null || outline.faces.isEmpty()?mesh:outline,p->p);
        if (key.barrel!=null) {
            var pivot=new Vec3(.5,LauncherEntity.PIVOT,.5);
            var barrel=decode(key.barrel,key.state);
            var shell=OutlineModel.find("tube_barrel",loaded);
            if (shell==null && loaded && key.emptyBarrel!=null && key.emptyBarrel!=missing)
                shell=decode(key.emptyBarrel,key.state);
            mesh.append(barrel,p->SelectionMesh.rotate(p,pivot,key.yaw,key.tilt));
            visual.append(shell==null || shell.faces.isEmpty()?barrel:shell,
                p->SelectionMesh.rotate(p,pivot,key.yaw,key.tilt));
        }
        if (key.mask!=0) {
            var state=Blocks.YELLOW_CONCRETE.defaultBlockState();
            var cap=decode(Minecraft.getInstance().getBlockRenderer().getBlockModel(state),state);
            for (int m=key.mask;m!=0;m&=m-1) {
                Vec3 off=LaunchCue.boxOffset(Integer.numberOfTrailingZeros(m));
                mesh.append(cap,p->p.multiply(.0625,.016,.0625).add(.5+off.x-1./32,.746,.5+off.z-1./32));
            }
        }
        return new Geometry(mesh,OutlineModel.filtered(visual));
    }

    private static Geometry geometry(BlockState state,BlockPos pos) {
        if (!supported(state)) return null;
        var mc=Minecraft.getInstance();
        if (mc.level==null) return null;
        var sentinel=mc.getModelManager().getMissingModel();
        if (missing!=sentinel) { CACHE.clear(); OutlineModel.clear(); missing=sentinel; }
        var base=mc.getBlockRenderer().getBlockModel(state);
        if (base==missing) return null;
        BakedModel barrel=null,emptyBarrel=null;
        int yaw=0,tilt=0,mask=0;
        if (state.getBlock() instanceof LauncherBlock && mc.level.getBlockEntity(pos) instanceof LauncherEntity e) {
            if (e.isAdjustable()) {
                if (!(mc.getBlockEntityRenderDispatcher().getRenderer(e) instanceof BoxCaps caps)) return null;
                barrel=caps.barrelModel(e,e.loaded());
                emptyBarrel=e.loaded()?caps.barrelModel(e,false):barrel;
                if (barrel==null || barrel==missing) return null;
                yaw=e.yaw(); tilt=e.tilt();
            } else mask=e.cappedHoles();
        }
        var geo=CACHE.computeIfAbsent(new Key(state,base,barrel,emptyBarrel,yaw,tilt,mask),ModelSelection::bake);
        return geo.mesh.faces.isEmpty()?null:geo;
    }

    public static HitResult pick(Entity camera,double reach,float partial,boolean fluids) {
        var original=camera.pick(reach,partial,fluids);
        var world=camera.level();
        if (fluids || reach>16 || reach<=0 || world!=Minecraft.getInstance().level) return original;
        Vec3 from=camera.getEyePosition(partial), delta=camera.getViewVector(partial).scale(reach);
        Vec3 end=from.add(delta);
        HitResult obstacle=original;
        if (original instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && geometry(world.getBlockState(hit.getBlockPos()),hit.getBlockPos())!=null) {
            // A miss through a hollow model must reveal the vanilla target behind it.
            obstacle=world.clip(new ClipContext(from,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,camera) {
                @Override public VoxelShape getBlockShape(BlockState state,BlockGetter level,BlockPos pos) {
                    return geometry(state,pos)!=null?Shapes.empty():super.getBlockShape(state,level,pos);
                }
            });
        }
        double distance=obstacle.getType()==HitResult.Type.MISS?reach+1e-6:from.distanceTo(obstacle.getLocation());
        HitResult result=obstacle;
        // Include adjacent cells for paper flaps, tall tables and tilted barrels.
        Vec3 limit=from.add(delta.scale(Math.min(distance/reach,1)));
        for (var pos:BlockPos.betweenClosed(BlockPos.containing(Math.min(from.x,limit.x)-1,
                Math.min(from.y,limit.y)-1,Math.min(from.z,limit.z)-1),
                BlockPos.containing(Math.max(from.x,limit.x)+1,Math.max(from.y,limit.y)+1,Math.max(from.z,limit.z)+1))) {
            var state=world.getBlockState(pos);
            if (!supported(state)) continue;
            Vec3 local=from.subtract(Vec3.atLowerCornerOf(pos));
            if (new AABB(-1,-1,-1,2,2,2).clip(local,local.add(delta)).isEmpty()
                    && !new AABB(-1,-1,-1,2,2,2).contains(local)) continue;
            var geo=geometry(state,pos);
            if (geo==null) continue;
            var hit=geo.mesh.cast(local,delta);
            if (hit==null || hit.fraction()*reach>=distance) continue;
            distance=hit.fraction()*reach;
            result=new BlockHitResult(from.add(delta.scale(hit.fraction())),hit.side(),pos.immutable(),false);
        }
        return result;
    }

    public static boolean draw(PoseStack pose,VertexConsumer out,double x,double y,double z,
                               BlockPos pos,BlockState state) {
        var geo=geometry(state,pos);
        if (geo==null) return false;
        pose.pushPose();
        try {
            pose.translate(pos.getX()-x,pos.getY()-y,pos.getZ()-z);
            for (var line:geo.lines) {
                Vec3 n=line.b().subtract(line.a()).normalize();
                vertex(pose.last(),out,line.a(),n);
                vertex(pose.last(),out,line.b(),n);
            }
        } finally { pose.popPose(); }
        return true;
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,Vec3 p,Vec3 n) {
        out.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(0,0,0,102)
            .setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
    }
}
