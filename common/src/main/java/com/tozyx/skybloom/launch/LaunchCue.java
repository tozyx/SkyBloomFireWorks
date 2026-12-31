package com.tozyx.skybloom.launch;

import com.tozyx.skybloom.item.BloomItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** One relative show event. The caller owns scheduling and ammunition. */
public record LaunchCue(int delayTicks, Vec3 offset, float yaw, int tilt, String design) {
    public LaunchCue {
        if (delayTicks<0 || tilt<0 || tilt>45 || !Float.isFinite(yaw)) throw new IllegalArgumentException();
    }

    public static LaunchCue slot(boolean box,int index,float yaw,int tilt,String design) {
        return slot(box,index,yaw,tilt,design,index*FiringOrder.DEFAULT_INTERVAL);
    }

    public static LaunchCue slot(boolean box,int index,float yaw,int tilt,String design,int delayTicks) {
        if (index<0 || index>=(box?FiringOrder.SLOTS:1)) throw new IllegalArgumentException();
        return new LaunchCue(delayTicks,box ? boxOffset(index) : Vec3.ZERO,yaw,tilt,design);
    }

    // Top UV covers 32 x 32 pixels. The first active hole is centered at (11,9).
    private static final Vec3[] BOX_OFFSETS=new Vec3[FiringOrder.SLOTS];
    static {
        for (int i=0;i<BOX_OFFSETS.length;i++) {
            int u=11+4*(i%FiringOrder.SIDE);
            int v=9+4*(i/FiringOrder.SIDE);
            BOX_OFFSETS[i]=new Vec3((u-16)/32.0,0,(v-16)/32.0);
        }
    }

    public static Vec3 boxOffset(int slot) { return BOX_OFFSETS[slot]; }

    public void fire(ServerLevel level,Vec3 origin,net.minecraft.core.BlockPos launcher) {
        ShellFlights.launch(level,new BloomItem.Launch("custom",origin.add(offset),yaw,
            level.random.nextLong(),tilt,design),launcher);
    }
}
