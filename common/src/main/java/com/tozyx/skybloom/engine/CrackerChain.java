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
    private static final float[] JOINED_Y={-1.9f,-.65f,.55f,1.8f,3.1f,4.4f,5.7f,7};
    private static final int FUSE=14, STRIDE=(FUSE+1)*3, SPARKS=12, PAPER=7, SMOKE=48;
    private static final int AIR_LIMIT=120, FADE=24;
    public interface Ground { float height(int x,int z); }

    public static int gap(int step) { return step%4==0?4:step%3==0?1:2; }

    /** Shared read-only after construction. Positions are relative to the segment base. */
    public static final class Plan {
        private final int[] release=new int[COUNT], pop=new int[COUNT];
        private final float[] path=new float[COUNT*STRIDE], spray=new float[COUNT*SPARKS*3];
        private final float floor;
        private final float[] landed=new float[COUNT*PAPER], surface=new float[COUNT*PAPER];
        private final int[] expires=new int[COUNT*PAPER];
        private int last, end;

        public Plan(long seed,boolean joined,Ground ground) {
            floor=ground.height(0,0);
            Random random=new Random(seed);
            float[] velocity=new float[COUNT*3];
            for (int i=0;i<COUNT;i++) {
                int k=i*3, b=i*STRIDE;
                if (i>0) release[i]=release[i-1]+gap(i);
                pop[i]=release[i]+random.nextInt(10,FUSE+1);
                last=Math.max(last,pop[i]);
                path[b]=CENTERS[k];
                path[b+1]=joined && i<JOINED_Y.length ? JOINED_Y[i]/16 : CENTERS[k+1];
                path[b+2]=CENTERS[k+2];
                velocity[k]=path[b]*.36f+random.nextFloat(-.02f,.02f);
                velocity[k+1]=-.015f;
                velocity[k+2]=path[b+2]*.36f+random.nextFloat(-.02f,.02f);
            }
            for (int t=1;t<=last;t++) {
                for (int i=0;i<COUNT && release[i]<t;i++) {
                    if (t>pop[i]) continue;
                    int b=index(i,t), k=i*3;
                    path[b]=path[b-3]+(velocity[k]*=.96f);
                    path[b+1]=path[b-2]+(velocity[k+1]-=.038f);
                    path[b+2]=path[b-1]+(velocity[k+2]*=.96f);
                    if (path[b+1]<floor+.08f) {
                        path[b+1]=floor+.08f;
                        velocity[k+1]*=-.32f;
                        velocity[k]*=.72f;
                        velocity[k+2]*=.72f;
                    }
                }
                for (int i=0;i<COUNT;i++) if (pop[i]==t) kick(i,t,velocity);
            }
            for (int j=0;j<spray.length;j+=3) {
                double angle=random.nextDouble()*Math.PI*2;
                float y=random.nextFloat(-1,1), speed=random.nextFloat(.13f,.34f);
                float horizontal=speed*(float)Math.sqrt(1-y*y);
                spray[j]=(float)Math.cos(angle)*horizontal;
                spray[j+1]=y*speed;
                spray[j+2]=(float)Math.sin(angle)*horizontal;
            }
            end=last+SMOKE;
            for (int i=0;i<COUNT;i++) {
                int b=index(i,pop[i]);
                for (int j=0;j<PAPER;j++) {
                    int n=i*PAPER+j, k=(i*SPARKS+j)*3;
                    float previous=path[b+1];
                    landed[n]=Float.POSITIVE_INFINITY;
                    expires[n]=AIR_LIMIT;
                    for (int t=1;t<=AIR_LIMIT;t++) {
                        float reach=travel(t,spray[k+1]);
                        int x=(int)Math.floor(.5f+path[b]+spray[k]*reach);
                        int z=(int)Math.floor(.5f+path[b+2]+spray[k+2]*reach);
                        float h=path[b+1]+height(t,spray[k+1]);
                        float top=ground.height(x,z)+.016f;
                        if (h<=top && previous>=top && h<previous) {
                            landed[n]=t-1+(previous-top)/(previous-h);
                            surface[n]=top;
                            expires[n]=t+random.nextInt(40,81)+FADE;
                            break;
                        }
                        previous=h;
                    }
                    end=Math.max(end,pop[i]+expires[n]);
                }
            }
        }

        private int index(int i,int tick) { return i*STRIDE+(tick-release[i])*3; }

        private void kick(int source,int tick,float[] velocity) {
            int b=index(source,tick);
            for (int i=0;i<COUNT && release[i]<=tick;i++) {
                if (pop[i]<=tick) continue;
                int a=index(i,tick), k=i*3;
                float x=path[a]-path[b], y=path[a+1]-path[b+1], z=path[a+2]-path[b+2];
                float distance=(float)Math.sqrt(x*x+y*y+z*z);
                if (distance>=1.1f) continue;
                float power=.17f*(1-distance/1.1f);
                float scale=power/Math.max(.06f,distance);
                velocity[k]+=x*scale;
                velocity[k+1]+=y*scale+.36f*power;
                velocity[k+2]+=z*scale;
            }
        }
    }

    private final Plan plan;
    private int age;
    public CrackerChain(Plan plan) { this.plan=plan; }
    public boolean alive() { return age<plan.end; }
    public void tick(ParticleWorkers workers) { age++; }
    public int capacity() { return COUNT*(SPARKS+2); }
    public int smokeCapacity() { return COUNT*2; }
    public void emit(float partial,Sink sink) { sample(age+partial,sink,null,false,0); }
    public void emitSmoke(float partial,Sink sink) { sample(age+partial,sink,null,true,0); }

    public interface FlashSink { void flash(float x,float y,float z,float energy); }

    public void flashes(float partial,FlashSink sink) {
        float time=age+partial;
        if (time>=plan.last+3) return;
        for (int i=0;i<COUNT;i++) {
            float t=time-plan.pop[i];
            if (t<0 || t>=3) continue;
            int b=plan.index(i,plan.pop[i]);
            float fade=1-t/3;
            sink.flash(plan.path[b],plan.path[b+1],plan.path[b+2],.25f*fade*fade);
        }
    }

    public interface PopSound { void play(float x,float y,float z,float pitch); }
    public void playPops(PopSound sound) {
        for (int i=0;i<COUNT;i++) if (age==plan.pop[i]) {
            int b=plan.index(i,age);
            sound.play(plan.path[b],plan.path[b+1],plan.path[b+2],1.75f+plan.spray[i]*.72f);
        }
    }

    public interface SolidSink {
        void body(float x,float y,float z,float dx,float dy,float dz);
        void paper(int id,float x,float y,float z,float dx,float dy,float dz,float tilt,int rgb,float alpha);
    }

    public void solids(float partial,SolidSink out,boolean paper,int detail) {
        if (!paper && age>plan.last) return;
        sample(age+partial,null,out,paper,detail);
    }

    private void sample(float time,Sink sink,SolidSink out,boolean alpha,int detail) {
        // Smoke and paper start at detonation. Only the spark pass spans both phases.
        int duration=alpha ? SMOKE : 7;
        if (out!=null) duration=alpha ? AIR_LIMIT+80+FADE : 0;
        for (int i=0;i<COUNT && time>=plan.release[i];i++) {
            float t=time-plan.pop[i];
            if (t>=duration || (alpha && t<0)) continue;
            int b=plan.index(i,Math.min((int)time,plan.pop[i]));
            float[] path=plan.path;
            float x=path[b], y=path[b+1], z=path[b+2];
            if (t<0) {
                float f=time-(int)time;
                x+=(path[b+3]-x)*f;
                y+=(path[b+4]-y)*f;
                z+=(path[b+5]-z)*f;
                casing(sink,out,i,time-plan.release[i],x,y,z);
            } else if (out!=null) paper(out,detail,i,t,x,y,z);
            else if (alpha) smoke(sink,i,t,x,y,z);
            else flash(sink,i,t,x,y,z);
        }
    }

    private void casing(Sink sink,SolidSink out,int i,float t,float x,float y,float z) {
        float angle=.52f+t*(.44f+plan.spray[i]);
        float lean=-(float)Math.sin(angle);
        float scale=lean/(float)Math.hypot(CENTERS[i*3],CENTERS[i*3+2]);
        float dx=CENTERS[i*3]*scale, dy=(float)Math.cos(angle), dz=CENTERS[i*3+2]*scale;
        if (out!=null) out.body(x,y,z,dx,dy,dz);
        else sink.point(x+.203f*dx,y+.203f*dy,z+.203f*dz,.042f,0xffb43a,1.4f);
    }

    private void flash(Sink sink,int i,float t,float x,float y,float z) {
        if (t<1.6f) {
            float heat=1-t/1.6f;
            sink.point(x,y,z,.48f,0xff8031,.56f*heat);
            sink.point(x,y,z,.20f,0xfff5cd,3.6f*heat);
        }
        float fade=1-t/7, reach=t/(1+.16f*t), tail=Math.max(0,reach-.68f*fade);
        int count=Math.max(3,SPARKS*sink.detail().embers()/100);
        for (int j=0;j<count;j++) {
            int k=(i*SPARKS+j)*3;
            float vx=plan.spray[k],vy=plan.spray[k+1],vz=plan.spray[k+2];
            float h=y-.009f*t*t;
            sink.draw(x+tail*vx,Math.max(plan.floor+.015f,h+tail*vy),z+tail*vz,
                x+reach*vx,Math.max(plan.floor+.015f,h+reach*vy),z+reach*vz,
                .016f*fade,j%3==0?0xff7624:0xffd372,1.8f*fade*fade);
        }
    }

    private static float travel(float t,float vy) {
        return .84f*t/(1+.14f*t)+.36f*(float)Math.sin(t*(.36f+vy*.4f));
    }

    // Drag limits the descent speed after the initial upward burst.
    private static float height(float t,float vy) {
        return (.29f+vy*.48f)*t/(1+.105f*t)-.125f*t;
    }

    private void smoke(Sink sink,int i,float t,float x,float y,float z) {
        float fade=1-t/SMOKE;
        for (int j=0;t<SMOKE && j<2;j++) {
            if ((i*73+j*47)%100>=sink.detail().smoke()) continue;
            int k=(i*SPARKS+j)*3;
            float drift=t/(1+.12f*t);
            sink.tintedSmoke(x+.009f*t+plan.spray[k]*drift*.35f,y+.017f*t+j*.07f,
                z+plan.spray[k+2]*drift*.35f,.085f+.058f*(float)Math.sqrt(t),
                j==0?0xaaa39c:0x827e79,.30f*Math.min(1,t/3)*fade*fade);
        }
    }

    private void paper(SolidSink out,int detail,int i,float t,float x,float y,float z) {
        int count=Math.max(2,PAPER*detail/100);
        for (int j=0;j<count;j++) {
            int n=i*PAPER+j, k=(i*SPARKS+j)*3;
            float left=plan.expires[n]-t;
            if (left<=0) continue;
            float flight=Math.min(t,plan.landed[n]);
            float reach=travel(flight,plan.spray[k+1]);
            float vx=plan.spray[k],vy=plan.spray[k+1],vz=plan.spray[k+2];
            float px=x+vx*reach,pz=z+vz*reach;
            float h=flight<t ? plan.surface[n] : y+height(flight,vy);
            float tilt=Math.min(1,(plan.landed[n]-flight)/3);
            float spin=k+flight*(.63f+vx);
            float dy=tilt==0 ? 0 : .042f*(float)Math.sin(spin)*tilt;
            float dx=tilt==0 ? .045f : .045f*((1-tilt)+tilt*(float)Math.cos(spin));
            float dz=vz*.12f;
            out.paper(n,px,h,pz,dx,dy,dz,tilt,
                j%2==0?0xec291a:0xb20e0b,Math.min(1,left/FADE));
        }
    }
}
