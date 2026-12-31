package com.tozyx.skybloom.engine;

import java.util.Random;

/** Short, seeded launch effects in the same break-relative coordinates as the lift. */
final class Muzzle {
    private static final int SPARKS=8;
    static final int POINTS=SPARKS+1, PUFFS=3, DURATION=76;
    private float x,y,z;
    private final float ax,ay,az;

    void shift(float dx,float dy,float dz) { x+=dx; y+=dy; z+=dz; }
    private final float[] vx=new float[SPARKS],vy=new float[SPARKS],vz=new float[SPARKS],life=new float[SPARKS];

    Muzzle(long seed,float x,float y,float z,float slopeX,float slopeZ) {
        this.x=x;
        this.y=y;
        this.z=z;
        ay=(float)(1/Math.sqrt(1+slopeX*slopeX+slopeZ*slopeZ));
        ax=slopeX*ay;
        az=slopeZ*ay;
        var rng=new Random(seed^0x6d757a7a6c65L);
        for (int i=0;i<SPARKS;i++) {
            float speed=rng.nextFloat(.12f,.32f);
            vx[i]=ax*speed+rng.nextFloat(-.09f,.09f);
            vy[i]=ay*speed+rng.nextFloat(-.04f,.04f);
            vz[i]=az*speed+rng.nextFloat(-.09f,.09f);
            life[i]=rng.nextFloat(5,12);
        }
    }

    void sparks(float age,Effect.Sink sink) {
        if (age<0 || age>=12) return;
        if (age<2.5f) {
            float fade=1-age/2.5f;
            sink.point(x+ax*.09f,y+ay*.09f,z+az*.09f,.19f,0xffdf94,1.5f*fade*fade);
        }
        int count=(SPARKS*sink.detail().embers()+50)/100;
        float travel=age/(1+.065f*age);
        for (int i=0;i<count;i++) {
            float fade=1-age/life[i];
            if (fade<=0) continue;
            sink.point(x+vx[i]*travel,y+vy[i]*travel-.008f*age*age,z+vz[i]*travel,
                .035f+.02f*fade,Palette.GOLD.at(1-fade),.9f*fade*fade);
        }
    }

    void smoke(float age,Effect.Sink sink) {
        if (age<0 || age>=DURATION) return;
        int count=(PUFFS*sink.detail().smoke()+50)/100;
        for (int i=0;i<count;i++) {
            float elapsed=age-i*1.5f;
            float t=elapsed/(DURATION-16-i*6+life[i]);
            if (t<=0 || t>=1) continue;
            float push=elapsed/(5+elapsed)*(.38f+.19f*i);
            float spread=elapsed/(1+.035f*elapsed);
            float fade=Math.min(1,elapsed/5);
            float opacity=.24f*fade*fade*(3-2*fade)*(1-t)*(1-t);
            float radius=.085f+(.65f+.09f*i)*(float)Math.sqrt(t);
            sink.point(x+ax*push+(vx[i]-ax*.22f)*spread*.32f+.009f*elapsed,
                y+ay*push+elapsed*(.014f+.003f*i),
                z+az*push+(vz[i]-az*.22f)*spread*.32f,radius,0x999798,opacity);
        }
    }
}
