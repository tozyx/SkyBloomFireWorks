package com.tozyx.skybloom.engine;

import java.util.Random;

/** A ballistic canopy with fading, persistent trails. All coordinates are shell-local. */
public final class Willow implements Effect {
    private final int count,trail,ring,duration,densityLimit;
    private final float drag,gravity,glow,tailBrightness,decay;
    private final float[] x,y,z,vx,vy,vz,life,width;
    private final float[] initialX,initialY,initialZ,tailFade,tailFraction;
    private final int[] tailRow, retained;
    private final float ox,oy,oz;
    private final Curve curve;
    interface Curve { void write(int t,int index,float[] x,float[] y,float[] z); }
    private final Palette palette;
    private final SparkAccents accents;
    private final ShellDesign.Curves curves;
    // The hash has only 256 possible phases. Shells with the same age share the table per worker.
    private static final ThreadLocal<Flicker> FLICKER = ThreadLocal.withInitial(Flicker::new);
    private static final class Flicker {
        float time = Float.NaN;
        final float[] values = new float[256];
        float[] at(float now) {
            if (time != now) {
                time = now;
                for (int i = 0; i < 256; i++)
                    values[i] = .74f + .26f * (float)Math.sin(i + now * .6);
            }
            return values;
        }
    }
    private int age;

    // Preserve the seeded distribution and float rounding of the gold canopy.
    record Branch(float x,float y,float z,float life,float width) {}
    static Branch branch(Random rng,int i) {
        double a = i * 2.39996323 + rng.nextDouble() * .12;
        double up = rng.nextDouble(-.38, 1);
        double speed = rng.nextDouble(1.65, 2.42) * (i % 5 == 0 ? .62 : 1);
        double radial = speed * Math.sqrt(1 - up * up);
        return new Branch((float)(Math.cos(a)*radial),(float)(up*speed+.64),
            (float)(Math.sin(a)*radial),(float)(rng.nextDouble(62,91)+26*up),rng.nextFloat(.14f,.27f));
    }

    public Willow(long seed, Palette palette) {
        this(palette,null,new float[216],new float[216],new float[216],
            new float[216],new float[216],0,0,0,null,null);
        Random rng=new Random(seed);
        for (int i=0;i<count;i++) {
            Branch b=branch(rng,i);
            vx[i]=b.x; vy[i]=b.y; vz[i]=b.z;
            life[i]=b.life; width[i]=b.width;
        }
    }

    Willow(Palette palette,ShellDesign.Layer layer,float[] sx,float[] sy,float[] sz,
           float[] life,float[] width,float ox,float oy,float oz,Curve curve,SparkAccents accents) {
        this.accents=accents;
        this.palette=palette;
        curves=layer==null?ShellDesign.Curves.EMPTY:layer.curves();
        this.life=life; this.width=width;
        this.ox=ox; this.oy=oy; this.oz=oz;
        this.curve=curve;
        count=sx.length;
        trail=layer==null?39:layer.visibleTrail();
        ring=trail+2;
        tailFade=new float[trail];
        tailFraction=new float[trail];
        tailRow=new int[trail];
        retained=new int[trail];
        duration=(layer==null?117:layer.life())+trail;
        densityLimit=layer==null?100:layer.embers();
        drag=layer==null?.944f:layer.drag();
        gravity=layer==null?.046f:layer.gravity();
        glow=layer==null?1:layer.glowIntensity();
        tailBrightness=layer==null?1:layer.trailBrightness();
        decay=layer==null?1:layer.afterglowDecay();
        x=new float[count*ring]; y=new float[x.length]; z=new float[x.length];
        initialX=sx; initialY=sy; initialZ=sz;
        vx=layer==null?sx:sx.clone();
        vy=layer==null?sy:sy.clone();
        vz=layer==null?sz:sz.clone();
    }

    void directSmoke(SmokeTrail smoke,int puffs,Random rng) {
        for (int j=0;j<puffs;j++) {
            int i=rng.nextInt(count);
            smoke.direct(j,0,ox,oy,oz,initialX[i],Math.abs(initialY[i]),initialZ[i]);
        }
    }

    // Monotonic playback advances only missing ticks. Rewind restores immutable initial velocities.
    void sampleAt(float time,Sink sink) {
        if (time<0 || time>=duration) return;
        int tick=(int)time;
        if (tick<age) {
            age=0;
            System.arraycopy(initialX,0,vx,0,count);
            System.arraycopy(initialY,0,vy,0,count);
            System.arraycopy(initialZ,0,vz,0,count);
            java.util.Arrays.fill(x,0,count,0);
            java.util.Arrays.fill(y,0,count,0);
            java.util.Arrays.fill(z,0,count,0);
        }
        while (age<tick) tick(null);
        emit(time-tick,sink);
    }

    int forecast(int time, Effect.Detail detail) {
        // Integer tick distribution, including the tail left by extinguished branches.
        int heads=0, segments=0;
        for (float duration : life) {
            if (time<duration) heads++;
            int liveEnd=Math.min(time+1,(int)Math.ceil(duration));
            int live=Math.max(0,liveEnd-Math.max(0,time+1-trail));
            segments+=Math.ceilDiv(live,detail.trailStep());
        }
        return heads+segments+(int)(segments*(.0075*densityLimit)*detail.embers()/100);
    }

    @Override public int capacity() { return count * (1 + 2 * trail); }
    @Override public boolean alive() { return age < duration; }

    @Override public void tick(ParticleWorkers workers) {
        if (!alive()) return;
        int src = age % ring * count;
        int dst = (age + 1) % ring * count;
        if (curve!=null) {
            curve.write(age+1,dst,x,y,z);
            age++;
            return;
        }
        for (int i = 0; i < count; i++) {
            x[dst+i] = x[src+i] + vx[i];
            y[dst+i] = y[src+i] + vy[i];
            z[dst+i] = z[src+i] + vz[i];
            vx[i] *= drag;
            vy[i] = vy[i] * drag - gravity;
            vz[i] *= drag;
        }
        age++;
    }

    @Override public void emit(float partial, Sink sink) {
        if (!alive()) return;
        float t = Math.clamp(partial, 0f, 1f);
        float[] flickers = densityLimit==0 || sink.detail().embers()==0 ? null : FLICKER.get().at(age+t);
        int step = sink.detail().trailStep();
        int density = sink.detail().embers()*densityLimit/100;
        boolean grains=accents!=null && accents.fx.grains() && sink.detail().embers()>0;
        if (curve!=null) curve.write(age+1,(age+1)%ring*count,x,y,z);
        int next=(age+1)%ring*count;
        int last = Math.min(trail-1,age);
        int head = age % ring * count;
        // Every branch uses the same circular history. Plan offsets once per shell
        // instead of taking two remainders for every segment of every branch.
        int samples=0;
        for (int j=0;j<=last;j++) {
            tailRow[j]=(age-j)%ring*count;
            if (j!=last && j%step!=0) continue;
            retained[samples++]=j;
            tailFraction[j]=(j+t)/trail;
            float remaining=1-tailFraction[j];
            tailFade[j]=decay==1?remaining:(float)Math.pow(remaining,decay);
        }
        for (int i = 0; i < count; i++) {
            if (age>=life[i]+trail) continue;
            float px = ox+x[head+i] + t * (curve==null ? vx[i] : x[next+i]-x[head+i]);
            float py = oy+y[head+i] + t * (curve==null ? vy[i] : y[next+i]-y[head+i]);
            float pz = oz+z[head+i] + t * (curve==null ? vz[i] : z[next+i]-z[head+i]);
            float burn = (age + t) / life[i];
            float pulse=accents==null?1:accents.pulse(i,age+t,life[i]);
            if (burn < 1) {
                float radius=width[i]*1.32f*ShellDesign.Curves.sample(curves.size(),burn);
                float energy=Math.min(1,(1-burn)*5)*glow*ShellDesign.Curves.sample(curves.glow(),burn)
                    *ShellDesign.Curves.sample(curves.gradient(),burn);
                if (accents!=null && accents.head) energy*=pulse;
                if (radius>0 && energy>0) sink.point(px,py,pz,radius,
                    curves.gradient()==null?palette.at(.62f*burn):palette.at(burn,curves.gradient()),energy);
            }
            if (tailBrightness==0) continue;
            int first=0;
            if (age>=life[i]) {
                // The old loop advanced through all zero-fuel ticks. Keep its final
                // anchor, even if it falls between two retained samples.
                int dead=age-(int)Math.ceil(life[i]);
                if (dead>=last) continue;
                int anchor=tailRow[dead]+i;
                px=ox+x[anchor]; py=oy+y[anchor]; pz=oz+z[anchor];
                first=dead/step+1;
            }
            for (int sample=first; sample<samples; sample++) {
                int j=retained[sample];
                int tick=age-j;
                int k=tailRow[j]+i;
                float tail=tailFraction[j];
                float fuel = Math.clamp((life[i] - tick) / 16, 0f, 1f);
                if (fuel > 0 && (j != 0 || t > 0)) {
                    float fade = tailFade[j] * fuel * tailBrightness;
                    float emitted=tick/life[i];
                    int color = curves.gradient()==null?palette.at(.44f*tick/life[i]+.62f*tail):palette.at(emitted,curves.gradient());
                    fade*=ShellDesign.Curves.sample(curves.gradient(),emitted)*ShellDesign.Curves.sample(curves.trail(),tail);
                    float size = width[i] * (1 - .7f * tail)*ShellDesign.Curves.sample(curves.width(),tail);
                    if (accents!=null && accents.tail) fade*=pulse;
                    if (size>0 && fade>0) {
                        sink.draw(px,py,pz,ox+x[k],oy+y[k],oz+z[k],size*.32f,color,fade*.42f);
                        if (grains)
                            accents.grain(sink,i,tick,px,py,pz,ox+x[k],oy+y[k],oz+z[k],size,color,fade*.42f);
                    }
                    // Independent square sparks hang briefly behind the falling stars.
                    int hash = (i * 733 + tick * 1999) * 0x45d9f3b;
                    if (size>0 && fade>0 && flickers!=null && (hash & 3) != 0 && (hash >>> 16)%100<density) {
                        float flicker = flickers[hash & 255];
                        float jitter = (((hash >>> 8) & 255) / 255f - .5f) * tail;
                        sink.point((ox+x[k]) + jitter, (oy+y[k]) - tail * tail * 2, (oz+z[k]),
                            size * (.72f + (hash >>> 30) * .16f), color, fade * flicker);
                    }
                }
                px = (ox+x[k]); py = (oy+y[k]); pz = (oz+z[k]);
            }
        }
    }
}
