package com.tozyx.skybloom.engine;

/** Stateless sampling: seek, replay and asynchronous packing use the same per-star keys. */
final class SparkAccents {
    private static final float[] PULSE=new float[512];
    static {
        for (int i=0;i<PULSE.length;i++) {
            double wave=.5+.5*Math.cos(i*Math.TAU/PULSE.length);
            PULSE[i]=(float)(1-wave*wave);
        }
    }
    final ShellDesign.Accents fx;
    final int seed;
    final boolean head,tail;
    private final ShellDesign.Curve depth;
    private final float[] offsets;

    SparkAccents(ShellDesign.Layer layer,long seed) {
        this.seed=(int)(seed^(seed>>>32));
        fx=layer.effects();
        depth=layer.curves().twinkle();
        head=fx.flicker()==ShellDesign.Flicker.head || fx.flicker()==ShellDesign.Flicker.both;
        tail=fx.flicker()==ShellDesign.Flicker.trail || fx.flicker()==ShellDesign.Flicker.both;
        offsets=head || tail?new float[layer.count()]:null;
        if (offsets!=null) for (int i=0;i<offsets.length;i++) {
            int key=this.seed+i;
            offsets[i]=unit(key)<fx.coverage()?unit(key^0x5a7b9)*fx.phase():-1;
        }
    }

    static float unit(int x) {
        x^=x>>>16;
        x*=0x7feb352d;
        x^=x>>>15;
        x*=0x846ca68b;
        return ((x^(x>>>16))>>>8)*0x1.0p-24f;
    }

    float pulse(int i,float t,float life) {
        if (offsets==null || offsets[i]<0) return 1;
        float elapsed=t-life*fx.flickerStart();
        if (elapsed<=0) return 1;
        int phase=(int)((elapsed*(fx.frequency()/20)+offsets[i])*512);
        return Math.max(0,1-fx.depth()*ShellDesign.Curves.sample(depth,t/life)*Math.min(1,elapsed)*PULSE[phase&511]);
    }

    // One square per retained segment at most. Short segments have proportionally
    // fewer grains; hash thinning retains the same subset when detail drops.
    void grain(Effect.Sink sink,int star,int tick,float x,float y,float z,float ex,float ey,float ez,
               float radius,int rgb,float energy) {
        int key=seed+star*0x9e3779b9+tick*0x632be5ab;
        if (unit(key)*100>=sink.detail().embers()) return;
        float dx=ex-x,dy=ey-y,dz=ez-z;
        float threshold=fx.spacing()*unit(key^0x4719);
        if (dx*dx+dy*dy+dz*dz<=threshold*threshold) return;
        float f=.1f+.8f*unit(key^0x61ab);
        sink.point(x+dx*f,y+dy*f,z+dz*f,radius*fx.grainSize()*(.7f+.6f*unit(key^0xf2da)),
            rgb,energy*fx.grainLight());
    }
}
