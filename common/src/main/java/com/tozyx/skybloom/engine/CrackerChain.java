package com.tozyx.skybloom.engine;

import java.util.Random;

/** One replayable effect for the entire string, bottom to top. */
public final class CrackerChain implements Effect {
    private static final float[] CENTERS={
        0.0913f,0.1561f,0.0485f,
        0.0681f,0.1742f,-0.1068f,
        -0.1191f,0.1742f,0.0433f,
        0.0242f,0.2751f,0.1531f,
        -0.0935f,0.2888f,-0.0655f,
        0.0854f,0.4035f,-0.0509f,
        -0.0691f,0.4089f,0.0824f,
        0.0569f,0.4687f,0.0866f,
        0.0f,0.5493f,-0.1267f,
        0.0f,0.5493f,0.1267f,
        -0.0938f,0.5876f,0.0f,
        0.0913f,0.6561f,0.0485f,
        -0.0548f,0.7186f,-0.0876f,
        -0.0462f,0.7856f,0.0998f
    };
    public static final int COUNT=CENTERS.length/3;
    private static final int PER=7;
    private final float[] velocity=new float[COUNT*PER*3];
    private int age;

    public CrackerChain(long seed) {
        var random=new Random(seed);
        for (int i=0;i<velocity.length;i+=3) {
            velocity[i]=random.nextFloat(-.15f,.15f);
            velocity[i+1]=random.nextFloat(-.06f,.19f);
            velocity[i+2]=random.nextFloat(-.15f,.15f);
        }
    }
    public static int gap(int step) { return step%4==0?4:step%3==0?1:2; }
    private static final int END=48+java.util.stream.IntStream.range(1,COUNT).map(CrackerChain::gap).sum();
    public boolean alive() { return age<END; }
    public void tick(ParticleWorkers workers) { age++; }
    public int capacity() { return COUNT*(PER+1); }
    public int smokeCapacity() { return COUNT; }
    public void emit(float partial,Sink sink) { sample(age+partial,sink,false); }
    public void emitSmoke(float partial,Sink sink) { sample(age+partial,sink,true); }

    private void sample(float t,Sink sink,boolean smoke) {
        for (int i=0;i<COUNT && t>=0;i++) {
            if (i>0) t-=gap(i);
            if (t<0) break;
            int k=i*3;
            float x=CENTERS[k],y=CENTERS[k+1],z=CENTERS[k+2];
            if (smoke) {
                if (t>=48 || (i*73+17)%100>=sink.detail().smoke()) continue;
                float fade=1-t/48;
                sink.point(x+.011f*t,y+.018f*t,z+velocity[k]*t*.08f,.08f+.065f*(float)Math.sqrt(t),
                    0xaaa39c,.32f*Math.min(1,t/3)*fade*fade);
            } else if (t<7) {
                if (t<2) sink.point(x,y,z,.21f,0xffebac,1.7f*(1-t/2));
                float fade=1-t/7;
                for (int j=0;j<PER*sink.detail().embers()/100;j++) {
                    int v=(i*PER+j)*3;
                    sink.point(x+t*velocity[v],y+t*velocity[v+1]-.012f*t*t,z+t*velocity[v+2],
                        .035f*fade+.014f,j%3==0?0xff4119:0xffbe52,fade*fade);
                }
            }
        }
    }
}
