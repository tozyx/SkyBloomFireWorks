package com.tozyx.skybloom.engine;

import java.util.Random;

/** Seeded particles for both real-time playback and seeking to an arbitrary tick. */
final class SmokeTrail {
    private final float[] birth,dx,dy,dz,radius,life;
    private final ShellDesign.Smoke lift, burst;
    private final float[] pathX,pathZ;
    private final int liftColor,burstColor;

    private static int color(String hex) {
        return hex.equals("auto") ? -1 : Integer.parseInt(hex.substring(1),16);
    }

    SmokeTrail(long seed, ShellDesign.Launch launch, ShellDesign.Smoke lift, ShellDesign.Smoke burst) {
        this.lift=lift;
        this.burst=burst;
        liftColor=color(lift.color());
        burstColor=color(burst.color());
        int total=lift.count()+burst.count();
        pathX=new float[lift.count()];
        pathZ=new float[lift.count()];
        birth=new float[total];
        dx=new float[total]; dy=new float[total]; dz=new float[total];
        radius=new float[total]; life=new float[total];
        // Separate streams keep the burst independent of launch smoke density.
        Random liftRandom=new Random(seed);
        Random burstRandom=new Random(seed ^ 0x5DEECE66DL);
        for (int i=0;i<total;i++) {
            boolean up=i<lift.count();
            var smoke=up?lift:burst;
            birth[i]=up ? i*(float)launch.ticks()/lift.count() : launch.ticks();
            if (up) {
                int sign=i%launch.strands()==0?1:-1;
                pathX[i]=sign*launch.offset(birth[i],false);
                pathZ[i]=sign*launch.offset(birth[i],true);
            }
            Random random=up?liftRandom:burstRandom;
            double angle=random.nextDouble()*Math.TAU;
            float speed=(up?random.nextFloat(.3f,1.8f):random.nextFloat(3,25))*smoke.spread();
            dx[i]=(float)Math.cos(angle)*speed;
            dz[i]=(float)Math.sin(angle)*speed;
            dy[i]=up?launch.position(birth[i]):random.nextFloat(-.65f,.85f)*speed;
            radius[i]=(up?random.nextFloat(.8f,1.7f):random.nextFloat(1.4f,4.4f))*smoke.size();
            life[i]=(up?random.nextFloat(40,78)/78f:random.nextFloat(115,155)/155f)*smoke.lifetime();
        }
    }

    int capacity() { return birth.length; }

    void emit(float time, float flash, Effect.Sink sink) {
        emit(time,flash,sink,0,0);
    }

    void emit(float time,float flash,Effect.Sink sink,float slopeX,float slopeZ) {
        int density = sink.detail().smoke();
        for (int i=0;i<birth.length;i++) {
            // Stable selection by puff identity, never re-roll per frame.
            if (density<100 && (i*73+37)%100>=density) continue;
            boolean up=i<lift.count();
            var smoke=up?lift:burst;
            float age=time-birth[i];
            float t=age/life[i];
            if (t<=0 || t>=1 || smoke.opacity()==0) continue;
            float spread=up?t:1-(float)Math.exp(-age*.049f);
            float x=dx[i]*spread+age*smoke.drift();
            float y=(up?dy[i]:dy[i]*spread)+age*smoke.rise();
            float z=dz[i]*spread;
            if (up) { x+=dy[i]*slopeX+pathX[i]; z+=dy[i]*slopeZ+pathZ[i]; }
            float size=radius[i]*(.38f+1.15f*(float)Math.sqrt(t));
            float opacity=smoke.opacity()*Math.min(1,age/Math.min(6,life[i]*.25f))*(1-t)*(1-.48f*t);
            int rgb=up?liftColor:burstColor;
            if (rgb<0) rgb=ASH.at(flash*(up?.45f:1)+(up?.18f:.43f)*Math.max(0,1-age/35));
            if ((up?liftColor:burstColor)<0) sink.point(x,y,z,size,rgb,opacity);
            else sink.tintedSmoke(x,y,z,size,rgb,opacity);
        }
    }

    private static final Palette ASH = new Palette(0x777783,0xb2926e,0xffd991);
}

