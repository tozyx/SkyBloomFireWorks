package com.tozyx.skybloom.engine;

/** Analytic hand-local effect. No world coordinates or per-spark objects. */
public final class SparklerSpray {
    private SparklerSpray() {}

    // The source animation has keys at 0, 3.52 and 5.04 seconds.
    public static float length(float ticks) {
        return ticks<=70.4f?1-.5587f*ticks/70.4f:.4413f-.2413f*Math.min(1,(ticks-70.4f)/30.4f);
    }

    public static void sample(float t,int seed,int count,Effect.Sink sink) {
        float fade=Math.clamp((101-t)/5,0f,1f);
        sink.point(0,0,0,.025f,0xffbc38,.85f*fade);
        sink.point(0,0,0,.012f,0xfffce1,fade);
        for (int i=0;i<count;i++) {
            float birth=(float)Math.floor(t-i*.39f);
            if (birth<0) continue;
            int hash=((int)birth*73471+i*3779+seed)*0x9e3779b9;
            hash^=hash>>>16;
            float age=t-birth;
            float life=3+(hash&7)*.49f;
            if (age>=life) continue;
            float u=age/life;
            double angle=(hash>>>8)*3.74507e-7;
            float distance=age*(.022f+((hash>>>4)&15)*.002f);
            float x=(float)Math.cos(angle)*distance;
            float y=(float)Math.sin(angle)*distance-.0035f*age*age;
            float z=distance*((hash>>>16&31)-16)*.04f;
            sink.point(x,y,z,.0085f-.004f*u,u<.25f?0xfffce0:u<.7f?0xffcf56:0xff7723,fade*(1-u));
        }
    }
}
