package com.tozyx.skybloom.engine;

/** Deterministic effects shared by world playback, trail samples and the editor's seek bar. */
final class StarMotion {
    private static final float[] WAVE=new float[1024];
    static {
        for (int i=0;i<WAVE.length;i++) WAVE[i]=(float)Math.sin(i*Math.TAU/WAVE.length);
    }

    private StarMotion() {}

    static float bee(int phase,int tick,float partial,int axis) {
        int p=Integer.rotateLeft(phase,axis*10);
        float start=buzz(p,tick);
        return partial==0?start:start+(buzz(p,tick+1)-start)*partial;
    }

    private static float buzz(int phase,int t) {
        // Two rates per axis keep neighboring stars from following the same loop.
        int a=(phase+t*(23+((phase>>>11)&31)))&1023;
        int b=((phase>>>16)+t*(63+((phase>>>6)&31)))&1023;
        return Math.min(1f,t/15f)*(WAVE[a]*2.6f+WAVE[b]*.75f);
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
