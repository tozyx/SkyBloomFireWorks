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
        Vec3 offset = box ? new Vec3(hole(index%FiringOrder.SIDE),0,hole(index/FiringOrder.SIDE)) : Vec3.ZERO;
        return new LaunchCue(delayTicks,offset,yaw,tilt,design);
    }

    // Central four holes on each axis of the 8 x 8 texture.
    public static double hole(int cell) { return (cell-(FiringOrder.SIDE-1)*.5)/8; }

    public void fire(ServerLevel level,Vec3 origin) {
        BloomItem.broadcast.accept(level,new BloomItem.Launch("custom",origin.add(offset),yaw,
            level.random.nextLong(),tilt,design));
    }
}
