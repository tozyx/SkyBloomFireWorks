package com.tozyx.skybloom.engine;

/** Both strands and their smoke follow one gently displaced centerline. */
public final class LiftPath {
    private final ShellDesign.Launch launch;
    private final float[] x,z;

    public LiftPath(ShellDesign.Launch launch,long seed) {
        this.launch=launch;
        int n=launch.ticks();
        x=new float[n+1];
        z=new float[n+1];
        float amplitude=Math.min(.62f,launch.height()*.008f);
        int key=Long.hashCode(seed);
        for (int i=1;i<n;i++) {
            float u=(float)i/n;
            float envelope=16*u*u*(1-u)*(1-u)*amplitude;
            x[i]=envelope*noise(key,i);
            z[i]=envelope*noise(key^0x673a1d3b,i);
        }
    }

    private static float noise(int key,int tick) {
        int knot=tick/7;
        float f=tick%7/7f;
        float a=SparkAccents.unit(key+knot),b=SparkAccents.unit(key+knot+1);
        return 2*(a+(b-a)*f*f*(3-2*f))-1;
    }

    public float offset(float time,boolean depth,int strand) {
        float[] table=depth ? z : x;
        if (time<=0 || time>=table.length-1) return 0;
        int t=(int)time;
        return strand*launch.offset(time,depth)+table[t]+(table[t+1]-table[t])*(time-t);
    }
}
