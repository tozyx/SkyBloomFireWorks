package com.tozyx.skybloom.engine;

/** Samples only recent emission ticks, independently of total burn time. Units are blocks and ticks. */
public final class ContinuousSpray implements Effect {
    public record Profile(String id,int duration,int rate,int lifetime,float speed,float spread,
                          float gravity,float width,float nozzle,int hot,int cool) {
        public Profile {
            if (duration<1 || rate<1 || lifetime<1 || gravity<0 || spread<0 || width<0)
                throw new IllegalArgumentException("Invalid spray profile");
        }
    }

    public static final Profile VOLCANO=new Profile("volcano_fountain",160,16,42,.64f,.142f,.030f,
        1f/16,8f/16,0xfff5cb,0xff9228);
    public static final Profile WATERFALL=new Profile("firework_waterfall",200,9,36,-.135f,.022f,.013f,
        1f/16,5f/16,0xfff8db,0xffbb50);

    // Bore centers relative to the block center, along the pipe axis.
    private static final float[] JETS={-5.5f/16,-2.5f/16,2.5f/16,5.5f/16};

    // Random access rather than mutable particle lists. All fountains share the same sample bank.
    private static final int MASK=4095;
    private static final float[] noise=new float[MASK+1];
    static {
        var random=new java.util.Random(0x51b100L);
        for (int i=0;i<noise.length;i++) noise[i]=random.nextFloat();
    }

    public static int jets() { return JETS.length; }
    public static float jet(int index) { return JETS[index]; }

    // Immutable and shared by both simulations. Only actual changes allocate history.
    // Traversal stops at the particle birth tick, independent of total burn duration.
    private static final class Bounds {
        final int since;
        final float[] floors;
        final float ceiling;
        final Bounds previous;

        Bounds(int since,float[] floors,float ceiling,Bounds previous) {
            this.since=since;
            this.floors=floors.clone();
            this.ceiling=ceiling;
            this.previous=previous;
        }

        Bounds at(int tick) {
            Bounds b=this;
            while (b.since>tick && b.previous!=null) b=b.previous;
            return b;
        }

        boolean blocked(int jet,float born,float t,float vy,float gravity,float y) {
            Bounds b=this;
            while (true) {
                if (y<b.floors[jet] || y>b.ceiling ||
                    (vy>0 && t*gravity>vy && vy*vy>2*gravity*b.ceiling)) return true;
                if (born>=b.since || b.previous==null) return false;
                t=Math.min(t,b.since-born);
                y=t*(vy-.5f*gravity*t);
                b=b.previous;
            }
        }
    }

    /** One producer and its async replay share the cutoff, never a world or renderer. */
    public static final class Source {
        private final Profile profile;
        private final int seed;
        private final boolean alongX;
        private volatile Bounds bounds;
        private volatile int stop;

        public Source(Profile profile,long seed,boolean alongX,float bottom,float top) {
            this.profile=profile;
            this.seed=Long.hashCode(seed);
            this.alongX=alongX;
            float[] floors=new float[profile==VOLCANO?1:JETS.length];
            java.util.Arrays.fill(floors,bottom);
            bounds=new Bounds(0,floors,top,null);
            stop=profile.duration;
        }

        public void update(int tick,float[] floors,float ceiling) {
            var old=bounds;
            if (old.ceiling==ceiling && java.util.Arrays.equals(old.floors,floors)) return;
            if (floors.length!=old.floors.length || tick<old.since) throw new IllegalArgumentException();
            bounds=new Bounds(tick,floors,ceiling,tick==old.since?old.previous:old);
        }
    }

    private static final int SMOKE_INTERVAL=4, SMOKE_LIFE=34;
    private static final int FRAGMENTS=6;
    private final Source source;
    private final Profile p;
    private final boolean volcano;
    private int age;

    public ContinuousSpray(Source source) {
        this.source=source;
        p=source.profile;
        volcano=p==VOLCANO;
    }

    public void stop() { source.stop=Math.min(age,source.stop); }
    public boolean emitting() { return age<source.stop; }

    public float soundVolume() {
        return volcano ? .13f*Math.min(1,strength(age)) : .13f;
    }

    public float light(float partial) {
        if (!emitting()) return 0;
        float power=strength(age);
        return (p.speed<0 ? .054f : .10f)*(power+(strength(age+1)-power)*partial);
    }
    @Override public boolean alive() { return age<source.stop+Math.max(p.lifetime,SMOKE_LIFE); }
    @Override public void tick(ParticleWorkers workers) { age++; }
    @Override public int capacity() {
        // Split at 8..13 ticks plus sub-tick jitter, then fade for 7 ticks.
        // At most seven even birth ticks fit in that active window.
        return (volcano ? 2 : 2*JETS.length)+p.rate*p.lifetime*2+(volcano ? 7*(FRAGMENTS+1) : 0);
    }
    @Override public int smokeCapacity() { return (SMOKE_LIFE+SMOKE_INTERVAL-1)/SMOKE_INTERVAL; }

    private static float smooth(float t) {
        t=Math.clamp(t,0f,1f);
        return t*t*(3-2*t);
    }

    private float strength(int tick) {
        if (volcano) {
            // A soft start, uneven surges, one final crest, then a low sputter.
            int k=source.seed+tick/8;
            float a=noise[k&MASK], b=noise[(k+1)&MASK];
            float pulse=a+(b-a)*smooth((tick%8)/8f);
            float pressure=.74f+.26f*pulse;
            pressure+=(1.08f-pressure)*smooth((tick-87)/15f);
            pressure+=(.15f-pressure)*smooth((tick-105)/38f);
            return pressure*smooth((tick+1)/17f)*(1-smooth((tick-151)/9f));
        }
        float ramp=Math.min(1,Math.min((tick+1)/17f,(p.duration-tick)/24f));
        return ramp*(.88f+.12f*noise[(source.seed+tick/3)&MASK]);
    }

    @Override public void emit(float partial,Sink sink) {
        float now=age+partial;
        Bounds bounds=source.bounds.at(age);
        int stop=source.stop;
        if (age<stop) {
            float power=strength(age);
            float scale=volcano ? .22f+.78f*power : 1;
            if (volcano) {
                sink.point(0,0,0,.21f*scale,p.cool,.50f*power);
                sink.point(0,0,0,.085f*scale,p.hot,1.65f*power);
            } else for (float jet:JETS) {
                float x=source.alongX ? jet : 0, z=source.alongX ? 0 : jet;
                sink.point(x,0,z,.095f,p.cool,.50f*power);
                sink.point(x,0,z,.042f,p.hot,1.65f*power);
            }
        }
        int rate=Math.max(1,p.rate*sink.detail().embers()/100);
        int step=sink.detail().trailStep();
        for (int tick=Math.max(0,age-p.lifetime+1);tick<=age && tick<stop;tick++) {
            float power=strength(tick);
            int count=Math.min(p.rate,Math.max(volcano && power<.06f ? 0 : 1,Math.round(rate*power)));
            if (count==0) continue;
            float speed=volcano ? .045f+.955f*power : .45f+.55f*power;
            float scale=volcano ? .26f+.74f*power : 1;
            float spread=p.spread*(volcano ? power*(.76f+.40f*noise[(source.seed+tick/5)&MASK]) : 1);
            int hot=p.hot,cool=p.cool;
            if (volcano) {
                float pearl=smooth((tick-34)/16f)*(1-smooth((tick-73)/17f));
                hot=mix(p.hot,0xe2f6ff,pearl);
                cool=mix(mix(p.cool,0x94ccff,pearl),0xff581b,smooth((tick-112)/33f));
            }
            for (int j=0;j<count;j++) {
                int k=source.seed+(tick*p.rate+j)*73;
                float t=now-tick-noise[k&MASK];
                if (t<0) continue;
                float life=p.lifetime*(.67f+.33f*noise[(k+1)&MASK]);
                if (volcano) {
                    // Fade the tall cohort before the low final spray takes over.
                    float limit=Math.max(10,p.duration-16-tick);
                    life=Math.min(life*scale,Math.min(limit,p.duration-tick-1));
                }
                if (t>=life) continue;
                float offset=(noise[(k+2)&MASK]-.5f)*p.width*scale;
                int jet=volcano?0:(tick+j)%JETS.length;
                if (!volcano) offset+=JETS[jet];
                float x0=source.alongX ? offset : 0, z0=source.alongX ? 0 : offset;
                float vx=(2*noise[(k+3)&MASK]-1)*spread;
                float vz=(2*noise[(k+4)&MASK]-1)*spread;
                float vy=p.speed*(.53f+.47f*noise[(k+5)&MASK])*speed;
                if (volcano && j==0 && tick%2==0 && tick>=35 && tick<112
                        && noise[(k+7)&MASK]<(tick>=84 ? .95f : .52f)) {
                    float split=8+5*noise[(k+8)&MASK];
                    if (t>=split) {
                        splinter(sink,k,x0,z0,vx,vy,vz,split,t-split,hot,cool,bounds,now-t);
                        continue;
                    }
                }
                float y=t*(vy-.5f*p.gravity*t);
                if (bounds.blocked(jet,now-t,t,vy,p.gravity,y)) continue;
                float reach=t/(1+.019f*t);
                float x=x0+vx*reach,z=z0+vz*reach;
                float prev=Math.max(0,t-(p.speed<0 ? 1.9f : .94f));
                float tail=prev/(1+.019f*prev);
                float ty=prev*(vy-.5f*p.gravity*prev);
                float fade=Math.min(1,(life-t)*.16f);
                float glow=fade*(.55f+.45f*noise[(k+6)&MASK])*scale;
                boolean silver=(k&15)==0;
                int color=silver ? 0xfffaff : volcano ? mix(hot,cool,smooth(t/life*2.4f))
                    : t<life*.32f ? hot : cool;
                fade*=scale;
                sink.draw(x0+vx*tail,ty,z0+vz*tail,x,y,z,.012f*fade,color,.84f*glow);
                if (j%step==0)
                    sink.point(x,y,z,.026f*fade,color,1.45f*glow);
            }
        }
    }

    private static int mix(int from,int to,float amount) {
        int a=(int)(amount*256);
        int rb=(((from&0xff00ff)*(256-a)+(to&0xff00ff)*a)>>>8)&0xff00ff;
        int g=(((from&0xff00)*(256-a)+(to&0xff00)*a)>>>8)&0xff00;
        return rb|g;
    }

    private void splinter(Sink sink,int k,float x0,float z0,float vx,float vy,float vz,
                          float split,float t,int hot,int cool,Bounds bounds,float born) {
        if (t>=7) return;
        float reach=split/(1+.019f*split);
        float x=x0+vx*reach,y=split*(vy-.5f*p.gravity*split),z=z0+vz*reach;
        if (bounds.blocked(0,born,split,vy,p.gravity,y)) return;
        if (t<1.5f) sink.point(x,y,z,.068f,hot,1.8f*(1-t/1.5f));
        float fade=1-t/7;
        float head=t/(1+.12f*t), tail=Math.max(0,head-.82f*fade);
        int count=Math.max(2,FRAGMENTS*sink.detail().embers()/100);
        for (int i=0;i<count;i++) {
            int n=k+11+i*3;
            float dx=(noise[n&MASK]-.5f)*.34f+vx*.28f;
            float dy=(noise[(n+1)&MASK]-.43f)*.33f+(vy-p.gravity*split)*.22f;
            float dz=(noise[(n+2)&MASK]-.5f)*.34f+vz*.28f;
            float h=y-.008f*t*t;
            float a=h+tail*dy,b=h+head*dy;
            if (Math.min(a,b)<bounds.floors[0] || Math.max(a,b)>bounds.ceiling) continue;
            if (bounds.previous!=null && fragmentBlocked(bounds,born+split,y,dy)) continue;
            sink.draw(x+tail*dx,a,z+tail*dz,x+head*dx,b,z+head*dz,.013f*fade,
                i%2==0 ? hot : cool,1.55f*fade*fade);
        }
    }

    private static boolean fragmentBlocked(Bounds bounds,float born,float y,float dy) {
        while (bounds.previous!=null && born<bounds.since) {
            float t=bounds.since-born;
            bounds=bounds.previous;
            float h=y-.008f*t*t+dy*t/(1+.12f*t);
            if (h<bounds.floors[0] || h>bounds.ceiling) return true;
        }
        return false;
    }

    @Override public void emitSmoke(float partial,Sink sink) {
        int amount=sink.detail().smoke();
        if (amount==0) return;
        Bounds bounds=source.bounds.at(age);
        int stop=source.stop;
        for (int tick=age-age%SMOKE_INTERVAL;tick>=0 && age-tick<SMOKE_LIFE;tick-=SMOKE_INTERVAL) {
            int k=source.seed+tick*31;
            if (tick>=stop || noise[k&MASK]*100>=amount) continue;
            float t=age+partial-tick;
            float y=t*(p.speed<0 ? -.021f : .064f);
            int index=volcano?0:(tick/SMOKE_INTERVAL)%JETS.length;
            if (bounds.blocked(index,tick,t,p.speed<0?-.021f:.064f,0,y)) continue;
            float fade=1-t/SMOKE_LIFE;
            float jet=volcano ? 0 : JETS[index];
            sink.tintedSmoke(.012f*t+(source.alongX ? jet : 0),y,
                (noise[(k+1)&MASK]-.5f)*.026f*t+(source.alongX ? 0 : jet),
                .12f+.016f*t,0xbbb4a7,(p.speed<0 ? .075f : .18f)*strength(tick)*fade*fade);
        }
    }
}
