package com.tozyx.skybloom.engine;

/** Deterministic emission cycles. Each spark keeps the same seed from birth to extinction. */
public final class SparklerSpray {
    private SparklerSpray() {}
    public static final int BURN=15*20;
    // Two trail segments, a hot tip, a flash and up to seven secondary rays with tips.
    public static final int MAX_PER_SPARK=18;

    public interface Sink {
        void streak(float age,float x,float y,float z,float dx,float dy,float width,int color,float alpha);
    }

    public static float length(float ticks) {
        return Math.clamp(1-ticks/BURN,0f,1f);
    }

    public static float intensity(float t) {
        return Math.clamp(Math.min((t+1)/5,(BURN-t)/12),0f,1f);
    }

    public static void sample(float t,int seed,int count,Sink sink) {
        float fade=intensity(t);
        if (fade==0) return;
        for (int i=0;i<count;i++) {
            boolean ember=i%12==11;
            int period=ember?9:6;
            float clock=t-(i*.618034f%period);
            if (clock<0) continue;
            int cycle=(int)(clock/period);
            float age=clock-cycle*period;
            int hash=(cycle*73471+i*3779+seed)*0x9e3779b9;
            hash^=hash>>>16;
            hash*=0x7feb352d;
            hash^=hash>>>15;
            float life=(ember?6:3.4f)+(hash&7)*(ember?.38f:.35f);
            if (age>=life) continue;
            float u=age/life;
            double angle=(hash>>>8)*(Math.PI*2/16777216);
            float ax=(float)Math.cos(angle),ay=(float)Math.sin(angle);
            float depth=((hash>>>16&31)-16)*.021f;
            if (ember) {
                // Only the slow cooling grains visibly drop during their short lifetime.
                float d=age*(.009f+(hash>>>5&7)*.0016f);
                sink.streak(age,ax*d,ay*d-.0016f*age*age,d*depth,0,0,.0036f,0xff933d,fade*(1-u));
                continue;
            }

            // A dense cloud of short needles with a few fast, long-reaching sparks.
            float speed=(hash>>>3&255)/255f;
            float reach=.073f+.31f*speed*speed;
            boolean branches=count>=10 && speed>.28f && (hash>>>26&7)<3;
            float split=branches?.55f+.025f*(hash>>>11&7):1f;
            // Once the star opens, keep the hot end attached to its center.
            float head=Math.min(u,split);
            float d=reach*travel(head);
            float x=ax*d,y=ay*d,z=d*depth;
            float energy=fade*(1-u*u)*(.72f+.28f*((hash>>>12)&15)/15f);
            float width=.0016f+.0012f*speed;
            float exposure=2f+(hash>>>22&7)*.27f;
            // Retract the dim end slowly while the spokes expand.
            float tailTime=head+.25f*(u-head)-exposure/life;
            float tail=d-reach*travel(Math.max(0,tailTime));
            float bright=tail*.42f;
            if (tail>0) {
                sink.streak(age,x-ax*bright,y-ay*bright,z,ax*(tail-bright),ay*(tail-bright),
                    width*.62f,0xffad64,energy*.52f);
                sink.streak(age,x,y,z,ax*bright,ay*bright,width,u<.6f?0xfff4d8:0xffc386,energy);
            }
            sink.streak(age,x,y,z,0,0,.0046f-.0015f*u,0xfffce6,energy);

            if (branches && u>=split)
                burst(sink,hash,age,(u-split)/(1-split),x,y,z,fade,count);
        }
    }

    private static float travel(float t) {
        return t*(1.36f-.36f*t);
    }

    private static void burst(Sink sink,int hash,float age,float phase,float x,float y,float z,float fade,int count) {
        // Hold the explosion center at the split position. Short radial spokes form a star.
        if (phase<.48f) sink.streak(age,x,y,z,0,0,.014f,0xfff8d0,fade*(1-phase/.48f));
        int rays=count<20?3:5+(hash>>>24&255)%3;
        double rotation=(hash&255)*Math.PI/128;
        for (int i=0;i<rays;i++) {
            int bits=Integer.rotateLeft(hash,i*5);
            float u=phase/(.72f+(bits&7)*.04f);
            if (u>=1) continue;
            double angle=rotation+i*(Math.PI*2/rays)+((bits>>>8&15)-7)*.026;
            float extent=.018f+(bits>>>12&15)*.0023f;
            float length=extent*travel(u);
            float dx=(float)Math.cos(angle)*length,dy=(float)Math.sin(angle)*length;
            float pz=z+length*((bits>>>17&15)-7)*.04f;
            float energy=fade*(1-u*u);
            float tail=Math.min(1,1.65f*(1-u));
            if (length>.001f) sink.streak(age,x+dx,y+dy,pz,dx*tail,dy*tail,
                .0019f,u<.54f?0xfff4db:0xffad62,energy*.92f);
            sink.streak(age,x+dx,y+dy,pz,0,0,.004f-.0018f*u,0xffedbc,energy);
        }
    }
}
