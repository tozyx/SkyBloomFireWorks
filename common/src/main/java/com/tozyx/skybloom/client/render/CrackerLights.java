package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.CrackerChain;
import com.tozyx.skybloom.engine.ContinuousSpray;
import com.tozyx.skybloom.engine.EffectBatch;
import net.minecraft.world.phys.Vec3;
import static org.lwjgl.opengl.GL32C.*;

/** Camera-relative point lights packed into one depth pass. No world references. */
public final class CrackerLights implements CrackerChain.FlashSink {
    static final int TINT=0xffbf79;
    private final float[] points=new float[4*4];
    private float ox,oy,oz,radius;
    private int count;

    public float radius() { return radius; }
    int size() { return count; }

    void collect(EffectBatch<Preview> batch,Vec3 eye,float partial,float range) {
        count=0;
        radius=Math.min(3.5f,range);
        if (radius<=0) return;
        for (var entry:batch.entries()) {
            var effect=entry.effect();
            if (!(effect instanceof CrackerChain) && !(effect instanceof ContinuousSpray)) continue;
            ox=(float)(entry.x()-eye.x);
            oy=(float)(entry.y()-eye.y);
            oz=(float)(entry.z()-eye.z);
            if (ox*ox+oy*oy+oz*oz>=32*32) continue;
            if (effect instanceof CrackerChain chain) chain.flashes(partial,this);
            else if (effect instanceof ContinuousSpray spray) flash(0,0,0,spray.light(partial));
        }
    }

    @Override public void flash(float x,float y,float z,float energy) {
        x+=ox; y+=oy; z+=oz;
        float d2=x*x+y*y+z*z;
        if (d2>=24*24) return;
        energy*=Math.min(1,(24*24-d2)/(24*24-21*21f));
        if (energy<.003f) return;
        int slot=count*4, weakest=0;
        for (int i=0;i<count*4;i+=4) {
            float dx=x-points[i],dy=y-points[i+1],dz=z-points[i+2];
            if (dx*dx+dy*dy+dz*dz<1.25f*1.25f) {
                if (energy<=points[i+3]) return;
                slot=i;
                break;
            }
            if (points[i+3]<points[weakest+3]) weakest=i;
        }
        if (slot==points.length) {
            if (energy<=points[weakest+3]) return;
            slot=weakest;
        } else if (slot==count*4) count++;
        points[slot]=x; points[slot+1]=y; points[slot+2]=z; points[slot+3]=energy;
    }

    int illuminate(int packed,float x,float y,float z) {
        float peak=0;
        for (int i=0;i<count*4;i+=4) {
            float dx=x-points[i],dy=y-points[i+1],dz=z-points[i+2];
            float t=Math.max(0,1-(dx*dx+dy*dy+dz*dz)/(radius*radius));
            peak=Math.max(peak,points[i+3]*t*t);
        }
        return Math.max(packed,(packed & 0xffff0000) | (Math.round(peak*56)<<4));
    }

    public static void upload(int program,CrackerLights local) {
        glUniform1i(glGetUniformLocation(program,"crackerCount"),local==null ? 0 : local.count);
        if (local!=null) glUniform4fv(glGetUniformLocation(program,"crackers[0]"),local.points);
    }
}
