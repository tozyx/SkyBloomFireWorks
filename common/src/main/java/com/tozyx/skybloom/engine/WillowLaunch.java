package com.tozyx.skybloom.engine;

/** Local origin is the break point. The last lift embers outlive the break. */
public final class WillowLaunch implements Effect {
    public static final int FLIGHT = 48;
    public static final float HEIGHT = 68;
    private static final int TAIL = 22;
    private final Effect payload;
    private final SmokeTrail smoke;
    private final LiftPath path;
    private final ShellDesign.Flash light;
    private final int tint;
    private final ShellDesign.Launch launch;
    private final int trailColor;
    private int flight,tailEnd;
    private float shiftX,shiftY,shiftZ,cut=Float.POSITIVE_INFINITY;

    /** Immutable correction shared by the live and producer-owned simulations. */
    public record Impact(int tick,float time,float x,float y,float z) {}

    public void impact(Impact hit) {
        if (cut!=Float.POSITIVE_INFINITY) return;
        cut=hit.time;
        shiftX=hit.x; shiftY=hit.y; shiftZ=hit.z;
        int earlier=flight-hit.tick;
        flight=hit.tick;
        tailEnd-=earlier;
        smoke.impact(cut,earlier,shiftX,shiftY,shiftZ);
        if (muzzle!=null) muzzle.shift(shiftX,shiftY,shiftZ);
    }
    private int age;
    private Muzzle muzzle;

    /** Configure before admission so the batch and its async replay reserve identical budgets. */
    public void enableMuzzle(long seed) {
        muzzle=new Muzzle(seed,-travelX(),-height(),-travelZ(),slopeX,slopeZ);
    }
    private float slopeX, slopeZ;

    public void aim(float yaw,int tilt) {
        if (tilt<0 || tilt>45 || !Float.isFinite(yaw)) throw new IllegalArgumentException();
        double slope = Math.tan(Math.toRadians(tilt));
        slopeX = (float)(-Math.sin(Math.toRadians(yaw))*slope);
        slopeZ = (float)(Math.cos(Math.toRadians(yaw))*slope);
    }

    public float travelX() { return height()*slopeX; }
    public float travelZ() { return height()*slopeZ; }

    public WillowLaunch(long seed) {
        this(seed,new Willow(seed,Palette.GOLD));
    }

    public WillowLaunch(long seed, Effect payload) {
        this(seed,payload,ShellDesign.Flash.DEFAULT,0xffaa4a);
    }

    public WillowLaunch(long seed, Effect payload, ShellDesign.Flash light, int tint) {
        this(seed,payload,light,tint,ShellDesign.Launch.DEFAULT,ShellDesign.Smoke.LIFT,ShellDesign.Smoke.BURST);
    }

    public WillowLaunch(ShellDesign design, LayeredBurst burst) {
        this(design, burst, design.seed());
    }

    public WillowLaunch(ShellDesign design, LayeredBurst burst, long seed) {
        this(seed,burst,design.flash(),design.flashRgb(),design.launch(),design.launchSmoke(),design.burstSmoke());
    }

    private WillowLaunch(long seed,Effect payload,ShellDesign.Flash light,int tint,
                         ShellDesign.Launch launch,ShellDesign.Smoke lift,ShellDesign.Smoke burst) {
        this.light=light;
        this.tint=tint;
        this.launch=launch;
        this.payload=payload;
        flight=launch.ticks();
        trailColor=launch.trailColor().equals("auto")?-1:Integer.parseInt(launch.trailColor().substring(1),16);
        path=new LiftPath(launch,seed);
        smoke=new SmokeTrail(seed,launch,lift,burst,path,payload);
        tailEnd=flight+Math.max(Math.max(lift.duration(),smoke.burstDuration()),Math.max(TAIL,light.duration()));
    }

    private int liftCapacity() {
        return launch.strands()*(launch.trailBrightness()==0 ? 1 : 2+(TAIL+1)*5);
    }

    public float height() { return launch.height(); }
    public int forecast(int ahead, Effect.Detail detail) {
        int t=age+ahead-flight;
        if (t<0) return liftCapacity()
            +(muzzle!=null && age+ahead<12?Muzzle.POINTS:0);
        if (payload instanceof LayeredBurst layers) return layers.forecast(t,detail);
        if (payload instanceof Willow willow) return willow.forecast(t,detail);
        return payload.alive() ? payload.capacity() : 0;
    }

    public int flight() { return flight; }
    public int tailEnd() { return muzzle==null?tailEnd:Math.max(tailEnd,Muzzle.DURATION); }
    public float flash(float partial) {
        return age<flight?0:light.energy(age-flight+Math.clamp(partial,0f,1f));
    }

    @Override public int smokeCapacity() { return smoke.capacity()+(muzzle==null?0:Muzzle.PUFFS); }
    @Override public void emitSmoke(float partial, Sink sink) {
        if (alive()) smokeAt(age+Math.clamp(partial,0f,1f),sink);
    }
    public void smokeAt(float time,Sink sink) {
        if (muzzle!=null) muzzle.smoke(time,sink);
        smoke.emit(time,light.energy(time-flight),sink,slopeX,slopeZ);
    }

    public int flashTint() { return tint; }
    public boolean breakingNow() { return age==flight; }
    public boolean alive() { return age<tailEnd() || payload.alive(); }
    public int capacity() { return payload.capacity()+liftCapacity()+(muzzle==null?0:Muzzle.POINTS); }

    public void tick(ParticleWorkers workers) {
        if (!alive()) return;
        if (age>=flight && payload.alive()) payload.tick(workers);
        age++;
    }

    public void emit(float partial,Sink sink) {
        if (!alive()) return;
        float t=Math.clamp(partial,0f,1f);
        if (age>=flight) payload.emit(t,sink);
        emitShell(age+t,sink);
    }

    public void sampleAt(float time,Sink sink) {
        if (!(payload instanceof LayeredBurst layers)) throw new IllegalStateException("Not a layered design");
        if (time>=flight) layers.sampleAt(time-flight,sink);
        emitShell(time,sink);
    }

    private void emitShell(float time,Sink sink) {
        if (time>=flight) {
            float core = 1 - (time - flight) / (light.duration() * (3f/16f));
            if (core > 0 && light.brightness() > 0)
                sink.point(0, 0, 0, 1.15f * core, light.color().equals("auto") ? 0xfff3bb : tint,
                    core * light.brightness());
        }
        if (muzzle!=null) muzzle.sparks(time,sink);
        emitLift(time,sink,1);
        if (launch.strands()==2) emitLift(time,sink,-1);
    }

    private void emitLift(float time,Sink sink,int sign) {
        if (time>=flight+TAIL || (time>=flight && launch.trailBrightness()==0)) return;
        float top=launch.position(time);
        float tx=top*slopeX+path.offset(time,false,sign);
        float tz=top*slopeZ+path.offset(time,true,sign);
        tx+=shiftX; top+=shiftY; tz+=shiftZ;
        if (time>=cut) tx=top=tz=0;
        if (time<flight) sink.point(tx,top,tz,.38f,0xfff6d4,1);
        float strength=launch.trailBrightness();
        if (strength==0) return;
        int last=Float.isFinite(cut)?(int)Math.ceil(cut)-1:flight-1;
        for (int i = Math.min((int)time, last); i >= 0 && time - i < TAIL; i--) {
            float elapsed = time - i;
            float fade = 1 - elapsed / TAIL;
            float bottom = launch.position(i);
            float bx=bottom*slopeX+path.offset(i,false,sign);
            float bz=bottom*slopeZ+path.offset(i,true,sign);
            bx+=shiftX; bottom+=shiftY; bz+=shiftZ;
            int rgb = trailColor>=0 ? trailColor : Palette.GOLD.at(.12f + .86f * (1 - fade));
            if (top > bottom) sink.draw(tx, top, tz, bx, bottom, bz, .125f * fade, rgb, strength * fade * .86f);
            for (int j = 0; j < 4; j++) {
                double angle = (4 * i + j) * 2.399963;
                float spread = elapsed * (.041f + .021f * j);
                float y = bottom - .008f * elapsed * elapsed + .1f * j;
                sink.point(bx+(float)Math.cos(angle) * spread, y, bz+(float)Math.sin(angle) * spread,
                    (.09f + .035f * j) * fade, rgb, strength * fade * fade);
            }
            top = bottom; tx=bx; tz=bz;
        }
    }
}


