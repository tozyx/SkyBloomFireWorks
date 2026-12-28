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
        return slot(box,index,yaw,tilt,design,index*8);
    }

    public static LaunchCue slot(boolean box,int index,float yaw,int tilt,String design,int delayTicks) {
        if (index<0 || index>=(box?9:1)) throw new IllegalArgumentException();
        Vec3 offset = box ? new Vec3((index%3-1)*.28,0,(index/3-1)*.28) : Vec3.ZERO;
        return new LaunchCue(delayTicks,offset,yaw,tilt,design);
    }

    public void fire(ServerLevel level,Vec3 origin) {
        BloomItem.broadcast.accept(level,new BloomItem.Launch("custom",origin.add(offset),yaw,
            level.random.nextLong(),tilt,design));
    }
}
