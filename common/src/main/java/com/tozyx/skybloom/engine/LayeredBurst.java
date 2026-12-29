package com.tozyx.skybloom.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Seeded trajectory compilation allows deterministic random-access editor previews. */
public final class LayeredBurst implements Effect {
    private final List<Group> groups = new ArrayList<>();
    private final Random random;
    private final long launchSeed;
    private final double cosYaw, sinYaw, spherePhase;
    private int age, capacity, reserved, duration;

    public LayeredBurst(ShellDesign design, float yawDegrees) {
        this(design, yawDegrees, design.seed());
    }

    public LayeredBurst(ShellDesign design, float yawDegrees, long seed) {
        launchSeed=seed;
        random = new Random(seed);
        // Preserve the authored orientation for editor/fixed playback, rings and crosses.
        spherePhase = seed == design.seed() ? 0 : random.nextDouble() * Math.TAU;
        cosYaw = Math.cos(Math.toRadians(yawDegrees));
        sinYaw = Math.sin(Math.toRadians(yawDegrees));
        compile(design.layers(), 0, 0, 0, 0, 0);
    }

    private void compile(List<ShellDesign.Layer> layers, int start, float x, float y, float z, float rotation) {
        for (var layer : layers) {
            Group g = new Group(layer, start + layer.delay(), x, y, z, rotation);
            groups.add(g);
            reserved += layer.instances();
            if (!layer.hidden()) capacity += layer.instances();
            duration = Math.max(duration, g.start + layer.life() + layer.trail());
            var child = layer.child();
            if (child == null) continue;
            int t = child.at();
            for (int i = 0; i < layer.count(); i += child.every()) {
                boolean bee=layer.star()==ShellDesign.Star.bees;
                compile(child.layers(), g.start + t,
                    x + g.dx(i,t)*g.travel[t]+(bee?layer.beeRange()*StarMotion.bee(g.phases[i],t,0,0):0),
                    y + g.dy(i,t)*g.travel[t]-g.drop[t]+(bee?layer.beeRange()*StarMotion.bee(g.phases[i],t,0,1):0),
                    z + g.dz(i,t)*g.travel[t]+(bee?layer.beeRange()*StarMotion.bee(g.phases[i],t,0,2):0),
                    rotation + (i / child.every()) * child.spinStep());
            }
        }
    }

    private final class Group {
        final ShellDesign.Layer layer;
        final Willow willow;
        final int[] phases;
        final int[] colorTable;
        final int start;
        final float x,y,z;
        final float[] travel, drop, vx, vy, vz, tailEnergy;
        final Palette palette;
        final int[] tailColors, tailTicks;
        final float[] rotationX,rotationY;
        final double cos,sin;

        Group(ShellDesign.Layer l, int start, float x, float y, float z, float rotation) {
            this.layer = l;
            this.start = start;
            this.x = x;
            cos=cosYaw;
            sin=sinYaw;
            this.y = y;
            this.z = z;
            palette = Palette.from(l.colors());
            tailColors = new int[l.trail()];
            tailTicks = new int[l.trail()];
            // Drag and gravity are shared by the whole layer, so only two scalar tables are needed.
            travel = new float[l.life()+1];
            drop = new float[travel.length];
            tailEnergy = new float[l.trail()];
            float step = 1, gravityStep = 0;
            for (int t = 1; t < travel.length; t++) {
                travel[t] = travel[t-1] + step;
                drop[t] = drop[t-1] + gravityStep;
                step *= l.drag();
                gravityStep = gravityStep * l.drag() + l.gravity();
            }
            if (l.shape()==ShellDesign.Shape.pinwheel) {
                rotationX=new float[travel.length];
                rotationY=new float[travel.length];
                for (int i=0;i<travel.length;i++) {
                    double angle=Math.PI*1.5*i/l.life();
                    rotationX[i]=(float)Math.cos(angle);
                    rotationY[i]=(float)Math.sin(angle);
                }
            } else rotationX=rotationY=null;
            int n = l.count();
            vx = new float[n]; vy = new float[n]; vz = new float[n];
            boolean hanging=!l.hidden() && l.star()==ShellDesign.Star.willow;
            float[] lives=hanging?new float[n]:null, widths=hanging?new float[n]:null;
            long groupSeed=launchSeed+groups.size()*0x9E3779B97F4A7C15L;
            var branches=l.shape()==ShellDesign.Shape.canopy?new Random(groupSeed):null;
            phases=l.star()==ShellDesign.Star.bees || l.star()==ShellDesign.Star.crackle?new int[n]:null;
            colorTable=l.star()==ShellDesign.Star.colorShift?new int[l.life()+1]:null;
            if (colorTable!=null) for (int k=0;k<colorTable.length;k++) {
                float stage=(float)k/l.life()*l.colors().size();
                int stop=(int)stage;
                float blend=l.blendTime()==0?0:Math.clamp((stage-stop-(1-l.blendTime()))/l.blendTime(),0f,1f);
                colorTable[k]=palette.at((stop+blend)/(l.colors().size()-1));
            }
            double tilt = Math.toRadians(l.tilt()), roll = Math.toRadians(l.roll() + rotation);
            for (int i = 0; i < n; i++) {
                if (phases!=null) phases[i]=(int)((groupSeed+i*0x9E3779B97F4A7C15L)>>>32);
                if (hanging) { lives[i]=l.life(); widths[i]=l.size()/1.32f; }
                double angle = i * Math.TAU / n;
                double a = Math.cos(angle), b = Math.sin(angle), c = 0;
                switch (l.shape()) {
                    case fan -> {
                        double ray=(i/(double)Math.max(1,n-1)-.5)*Math.PI*.8;
                        a=Math.sin(ray); b=Math.cos(ray);
                    }
                    case cluster -> {
                        int groups=Math.clamp((int)Math.sqrt(n),3,12);
                        double center=(i%groups)*Math.TAU/groups;
                        double spread=i*2.39996323;
                        a=.8*Math.cos(center)+.16*Math.cos(spread);
                        b=.8*Math.sin(center)+.16*Math.sin(spread);
                        c=.16*Math.cos(spread*1.6);
                    }
                    case fountain -> {
                        double spread=.08+.32*random.nextDouble();
                        a=spread*Math.cos(angle); c=spread*Math.sin(angle);
                        b=.45+.55*random.nextDouble();
                    }
                    case canopy -> {
                        var branch=Willow.branch(branches,i);
                        double scale=l.speed()/2.0;
                        if (l.jitter()!=.04f) scale*=1+(l.jitter()-.04f)*Math.sin(i*7.31);
                        a=branch.x()*scale; b=branch.y()*scale; c=branch.z()*scale;
                        if (hanging) {
                            lives[i]=branch.life()*(l.life()/117f);
                            widths[i]=branch.width()*(l.size()/.2f);
                        }
                    }
                    case sphere -> {
                        b = 1 - (2.0 * i + 1) / n;
                        double r = Math.sqrt(1 - b*b);
                        double azimuth = i * 2.39996323 + (l.jitter() > 0 ? spherePhase : 0);
                        a = r * Math.cos(azimuth);
                        c = r * Math.sin(azimuth);
                    }
                    case palm -> { b = .72 + random.nextDouble() * .24; c = Math.sin(angle); }
                    case cross -> {
                        double arm = (i % 4) * Math.PI / 2;
                        double r = 1 - .8 * (i / 4) / Math.ceil(n / 4.0);
                        a = r * Math.cos(arm);
                        b = r * Math.sin(arm);
                    }
                    case ring,pinwheel -> { }
                }
                if (branches!=null && tilt==0 && roll==0) {
                    // A free-standing canopy uses world axes, like the original willow.
                    vx[i]=(float)a; vy[i]=(float)b; vz[i]=(float)c;
                    continue;
                }
                double up = b * Math.cos(tilt) - c * Math.sin(tilt);
                double forward = b * Math.sin(tilt) + c * Math.cos(tilt);
                double side = a * Math.cos(roll) - up * Math.sin(roll);
                double speed = branches!=null ? 1 : l.speed() * (1 + (random.nextDouble()*2-1) * l.jitter());
                vx[i] = (float)((side*cosYaw - forward*sinYaw) * speed);
                vy[i] = (float)((a*Math.sin(roll) + up*Math.cos(roll)) * speed);
                vz[i] = (float)((side*sinYaw + forward*cosYaw) * speed);
            }
            willow=hanging ? new Willow(palette,l,vx,vy,vz,lives,widths,x,y,z,
                rotationX==null?null:this::rotateAt) : null;
        }

        private void rotateAt(int time,int base,float[] px,float[] py,float[] pz) {
            int t=Math.min(layer.life(),time);
            for (int i=0;i<vx.length;i++) {
                px[base+i]=dx(i,t)*travel[t];
                py[base+i]=dy(i,t)*travel[t]-drop[t];
                pz[base+i]=dz(i,t)*travel[t];
            }
        }

        // Rotate in the authored facing plane. Splits and trails sample the same curve.
        private float shift(int i,int t) {
            return (float)((vx[i]*cos+vz[i]*sin)*(rotationX[t]-1)-vy[i]*rotationY[t]);
        }
        private float dx(int i,int t) { return rotationX==null?vx[i]:vx[i]+(float)(shift(i,t)*cos); }
        private float dz(int i,int t) { return rotationX==null?vz[i]:vz[i]+(float)(shift(i,t)*sin); }
        private float dy(int i,int t) {
            return rotationX==null?vy[i]:(float)((vx[i]*cos+vz[i]*sin)*rotationY[t]+vy[i]*rotationX[t]);
        }

        void emit(float time, Sink sink) {
            float t = time - start;
            int life = layer.life(), trail = layer.trail();
            if (layer.hidden() || t < 0 || t >= life + trail) return;
            if (willow!=null) { willow.sampleAt(t,sink); return; }
            int tick = Math.min((int)t, life - 1);
            float f = Math.min(t - tick, 1);
            float dist = travel[tick] + (travel[tick+1]-travel[tick])*f;
            float fall = drop[tick] + (drop[tick+1]-drop[tick])*f;
            int step = sink.detail().trailStep();
            int head = colorTable==null?palette.at(t/life):colorTable[tick];
            float brightness = layer.glowIntensity() * Math.min(1, (life-t)/6);
            // All stars in this group have the same age. Evaluate the curve once per segment.
            int end = layer.trailBrightness() == 0 ? tick : Math.max(-1, (int)Math.floor(t-trail));
            int samples = 0;
            for (int j = tick; j > end; j--) {
                if (j != end+1 && (tick-j)%step != 0) continue;
                tailTicks[samples++] = j;
                float u = Math.max(0, 1 - (t-j)/trail);
                float decay = layer.afterglowDecay() == 1 ? u : (float)Math.pow(u, layer.afterglowDecay());
                tailColors[tick-j] = colorTable==null?palette.at((float)j/life):colorTable[j];
                tailEnergy[tick-j] = decay * .74f * Math.min(1,(life-j)/6f) * layer.trailBrightness();
            }
            for (int i = 0; i < vx.length; i++) {
                float px = x + vx[i]*dist, py = y + vy[i]*dist - fall, pz = z + vz[i]*dist;
                if (rotationX!=null) {
                    px=x+dist*(dx(i,tick)*(1-f)+dx(i,tick+1)*f);
                    py=y+dist*(dy(i,tick)*(1-f)+dy(i,tick+1)*f)-fall;
                    pz=z+dist*(dz(i,tick)*(1-f)+dz(i,tick+1)*f);
                }
                if (layer.star()==ShellDesign.Star.bees) {
                    px+=layer.beeRange()*StarMotion.bee(phases[i],tick,f,0);
                    py+=layer.beeRange()*StarMotion.bee(phases[i],tick,f,1);
                    pz+=layer.beeRange()*StarMotion.bee(phases[i],tick,f,2);
                }
                if (layer.star()==ShellDesign.Star.crackle && t<life)
                    StarMotion.crackle(sink,phases[i],t,life,px,py,pz,layer.size(),head,brightness,layer.crackleRange());
                float pulse=1;
                if (layer.star()==ShellDesign.Star.twinkle) {
                    double wave=.5+.5*Math.sin(t*.82*layer.twinkleRate()+i*2.4);
                    pulse=(float)(.12+.88*wave*wave*wave);
                }
                if (t < life && brightness > 0) sink.point(px,py,pz,layer.size(),head,brightness*pulse);
                for (int sample = 0; sample < samples; sample++) {
                    int j = tailTicks[sample];
                    float qx = x + dx(i,j)*travel[j], qy = y + dy(i,j)*travel[j]-drop[j], qz = z + dz(i,j)*travel[j];
                    if (layer.star()==ShellDesign.Star.bees) {
                        qx+=layer.beeRange()*StarMotion.bee(phases[i],j,0,0);
                        qy+=layer.beeRange()*StarMotion.bee(phases[i],j,0,1);
                        qz+=layer.beeRange()*StarMotion.bee(phases[i],j,0,2);
                    }
                    float fade = 1 - (t-j)/trail;
                    if (j < t) sink.draw(px,py,pz,qx,qy,qz,layer.size()*.49f*fade,
                        tailColors[tick-j], tailEnergy[tick-j]*pulse);
                    px = qx; py = qy; pz = qz;
                }
            }
        }
    }

    // Estimate baseline preset instances at one shared instant. Compiled groups already
    // contain each nested split's absolute delay and multiplicity.
    int forecast(int time, Effect.Detail detail) {
        int total=0;
        for (Group g : groups) {
            var l=g.layer;
            int t=time-g.start;
            if (l.hidden() || t<0 || t>=l.life()+l.trail()) continue;
            int live=t<l.life() ? 1 : 0;
            int segments=l.trailBrightness()==0 ? 0 : Math.min(t+1,l.trail())-Math.max(0,t-l.life()+1);
            segments=Math.ceilDiv(segments,detail.trailStep());
            int n=l.count();
            total+=n*(live+segments);
            if (g.willow!=null) total+=(int)(n*segments*(.0075*l.embers())*detail.embers()/100);
            if (l.star()==ShellDesign.Star.crackle) total+=live*n*4;
        }
        return total;
    }

    public int duration() { return duration; }
    public int capacity() { return capacity; }
    public int reserved() { return reserved; }
    public boolean alive() { return age < duration; }
    public void tick(ParticleWorkers workers) { if (alive()) age++; }
    public void emit(float partial, Sink sink) { sampleAt(age + Math.clamp(partial,0f,1f), sink); }
    public void sampleAt(float tick, Sink sink) {
        for (var group : groups) group.emit(tick, sink);
    }
}

