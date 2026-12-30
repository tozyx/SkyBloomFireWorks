package com.tozyx.skybloom.engine;

/** Deterministic effects shared by world playback, trail samples and the editor's seek bar. */
final class StarMotion {
    private static final float[] WAVE=new float[1024];
    private static final float[] TURNS=new float[4096], REST=new float[4096];
    private static final float[] KICKS={2.35f,2.03f,1.71f};
    static {
        for (int i=0;i<TURNS.length;i++) TURNS[i]=SparkAccents.unit(i^0x2a1cb875)*2-1;
        for (int i=0;i<REST.length;i++)
            for (int j=0;j<KICKS.length;j++) REST[i]+=TURNS[(i+j*733)&4095]*KICKS[j];
        for (int i=0;i<WAVE.length;i++) WAVE[i]=(float)Math.sin(i*Math.TAU/WAVE.length);
    }

    private StarMotion() {}

    static float bee(int phase,int tick,float partial,int axis) {
        // Stagger the first turn and stop steering after three short, unequal kicks.
        int start=3+(phase&7);
        float time=tick+partial-start;
        if (time<=0) return 0;
        int key=(phase^(axis*0x632be5ab))&4095;
        if (time>=21) return REST[key];
        float offset=0;
        for (int i=0;i<KICKS.length;i++) {
            int length=4+((phase>>>(4+i*3))&3);
            float u=Math.min(1,time/length);
            float turn=TURNS[(key+i*733)&4095];
            offset+=turn*KICKS[i]*u*u*(3-2*u);
            time-=length;
            if (time<=0) break;
        }
        return offset;
    }

    static void crackle(Effect.Sink sink,int phase,float t,int life,float x,float y,float z,
                        float size,int color,float brightness,float range) {
        float age=t-life*(.55f+(phase&255)*.0012f);
        if (age<0 || age>=6) return;
        float distance=(.12f+age*.35f)*range;
        for (int i=0;i<4;i++) {
            int a=(phase+i*256)&1023;
            sink.point(x+WAVE[a]*distance,y+WAVE[(a+256)&1023]*distance,
                z+WAVE[(a*3+73)&1023]*distance,size*.68f,color,brightness*(1-age/6));
        }
    }
}
