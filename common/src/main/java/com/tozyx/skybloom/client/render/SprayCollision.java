package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.ContinuousSpray;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Client tick only. All bores are inside one column, so read each block just once. */
final class SprayCollision {
    private final BlockPos origin;
    private final ContinuousSpray.Source source;
    private final Vec3[] start,end;
    private final float[] floors;
    private final int phase;

    SprayCollision(BlockPos origin,Vec3 nozzle,ContinuousSpray.Source source,boolean volcano,boolean alongX) {
        this.origin=origin;
        this.source=source;
        phase=(int)(net.minecraft.util.Mth.getSeed(origin)&3);
        floors=new float[volcano?1:ContinuousSpray.jets()];
        start=new Vec3[floors.length];
        end=new Vec3[floors.length];
        for (int i=0;i<floors.length;i++) {
            double offset=volcano?0:ContinuousSpray.jet(i);
            start[i]=nozzle.add(alongX?offset:0,0,alongX?0:offset);
            end[i]=start[i].add(0,-17,0);
        }
    }

    void refresh(ClientLevel level,int age) {
        if (age!=0 && ((age+phase)&3)!=0) return;
        Arrays.fill(floors,-20);
        float ceiling=20;
        var pos=new BlockPos.MutableBlockPos();
        int remaining=floors.length;
        double y=start[0].y;
        for (int d=1;d<=16 && remaining>0;d++) {
            pos.set(origin.getX(),origin.getY()-d,origin.getZ());
            var state=level.getBlockState(pos);
            if (state.isAir()) continue;
            var shape=state.getCollisionShape(level,pos);
            var fluid=state.getFluidState();
            if (shape.isEmpty() && fluid.isEmpty()) continue;
            float water=fluid.isEmpty()?-20:(float)(pos.getY()+fluid.getHeight(level,pos)-y);
            for (int j=0;j<floors.length;j++) {
                if (floors[j]>-20) continue;
                var hit=shape.clip(start[j],end[j],pos);
                floors[j]=hit==null?water:Math.max(water,(float)(hit.getLocation().y-y));
                if (floors[j]>-20) remaining--;
            }
        }
        if (floors.length==1) {
            var up=start[0].add(0,11,0);
            for (int d=1;d<=10;d++) {
                pos.set(origin.getX(),origin.getY()+d,origin.getZ());
                var state=level.getBlockState(pos);
                if (state.isAir()) continue;
                if (!state.getFluidState().isEmpty()) { ceiling=(float)(pos.getY()-y); break; }
                var hit=state.getCollisionShape(level,pos).clip(start[0],up,pos);
                if (hit!=null) { ceiling=(float)(hit.getLocation().y-y); break; }
            }
        }
        source.update(age,floors,ceiling);
    }
}
