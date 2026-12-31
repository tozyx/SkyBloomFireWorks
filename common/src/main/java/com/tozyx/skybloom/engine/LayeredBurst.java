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
            duration = Math.max(duration, g.start + layer.life() + layer.tailDuration());
            var child = layer.child();
            if (child == null) continue;
            int t=child.at(), count=child.pointCount(layer.count());
            Random selection=new Random(launchSeed ^ (groups.size()*0x632BE59BD9B4E019L));
            var origins=g.origins(child,t,count,selection);
            for (int j=0;j<count;j++) {
                var origin=origins[j];
                compile(child.layers(),g.start+t,x+origin.x,y+origin.y,z+origin.z,rotation+j*child.spinStep());
            }
        }
    }

    private record Origin(float x,float y,float z) {
        float distanceSquared(Origin other) {
            float a=x-other.x,b=y-other.y,c=z-other.z;
            return a*a+b*b+c*c;
        }
    }

    // Farthest-point sampling spreads bursts across irregular shapes without assuming
    // that the order of the stars (notably willow branches) is spatially uniform.
    private static Origin[] spread(Origin[] candidates,int count) {
        var result=new Origin[count];
        float[] nearest=new float[candidates.length];
        java.util.Arrays.fill(nearest,Float.POSITIVE_INFINITY);
        int pick=0;
        for (int j=0;j<count;j++) {
            Origin point=result[j]=candidates[pick];
            nearest[pick]=-1;
            float best=-1;
            for (int i=0;i<candidates.length;i++) {
                if (nearest[i]<0) continue;
                nearest[i]=Math.min(nearest[i],point.distanceSquared(candidates[i]));
                if (nearest[i]>best) { best=nearest[i]; pick=i; }
            }
        }
        return result;
    }

    // Allocate the existing puff budget once, in proportion to visible star counts.
    // A crown's small accent layers should not fill the empty space below its canopy.
    void directSmoke(SmokeTrail smoke,int count,Random rng) {
        int stars=0,crowns=0;
        for (Group g:groups) {
            if (g.layer.hidden()) continue;
            stars+=g.vx.length;
            if (g.layer.shape()==ShellDesign.Shape.canopy) crowns+=g.vx.length;
        }
        if (stars==0) { smoke.suppressBurst(); return; }
        boolean crown=crowns*2>=stars;
        int total=crown ? crowns : stars;
        int used=0,puff=0;
        for (Group g:groups) {
            if (g.layer.hidden() || (crown && g.layer.shape()!=ShellDesign.Shape.canopy)) continue;
            used+=g.vx.length;
            int end=(int)Math.round((double)used*count/total);
            boolean upright=g.layer.shape()==ShellDesign.Shape.canopy && g.layer.tilt()==0 && g.layer.roll()==0;
            while (puff<end) {
                int i=rng.nextInt(g.vx.length);
                smoke.direct(puff++,g.start,g.x,g.y,g.z,g.vx[i],upright ? Math.abs(g.vy[i]) : g.vy[i],g.vz[i]);
            }
        }
    }

    private final class Group {
        final ShellDesign.Layer layer;
        final Willow willow;
        final SparkAccents accents;
        final float[] lives;
        final int[] phases;
        final int[] colorTable;
        final int start;
        final float x,y,z;
        final float[] travel, drop, vx, vy, vz, tailEnergy, tailWidth;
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
            tailColors = new int[l.visibleTrail()];
            tailTicks = new int[l.visibleTrail()];
            // Drag and gravity are shared by the whole layer, so only two scalar tables are needed.
            travel = new float[l.life()+1];
            drop = new float[travel.length];
            tailEnergy = new float[l.visibleTrail()];
            tailWidth = new float[l.visibleTrail()];
            float step = 1, gravityStep = 0;
            for (int t = 1; t < travel.length; t++) {
                travel[t] = travel[t-1] + step;
                drop[t] = drop[t-1] + gravityStep;
                step *= l.drag();
                gravityStep = gravityStep * l.drag() + l.gravity();
            }
            long groupSeed=launchSeed+groups.size()*0x9E3779B97F4A7C15L;
            int keyBase=Long.hashCode(groupSeed);
            if (l.shape()==ShellDesign.Shape.pinwheel) {
                rotationX=new float[travel.length];
                rotationY=new float[travel.length];
                double turn=Math.toRadians(3+4*SparkAccents.unit(keyBase^71))
                    *(SparkAccents.unit(keyBase^179)<.5f ? -1 : 1);
                for (int i=0;i<travel.length;i++) {
                    double u=Math.min(1,i/Math.min(14.0,l.life()*.4));
                    double angle=turn*(1-(1-u)*(1-u));
                    rotationX[i]=(float)Math.cos(angle);
                    rotationY[i]=(float)Math.sin(angle);
                }
            } else rotationX=rotationY=null;
            int n = l.count();
            vx = new float[n]; vy = new float[n]; vz = new float[n];
            boolean hanging=!l.hidden() && l.star()==ShellDesign.Star.willow;
            var fx=l.effects();
            lives=hanging || (l.shape()==ShellDesign.Shape.nebula && fx.lifeScatter()>0)?new float[n]:null;
            float[] widths=hanging?new float[n]:null;
            accents=fx.grains() || fx.shedding() || fx.flicker()!=ShellDesign.Flicker.off?new SparkAccents(l,groupSeed):null;
            var branches=l.shape()==ShellDesign.Shape.canopy?new Random(groupSeed):null;
            phases=l.star()==ShellDesign.Star.bees || l.star()==ShellDesign.Star.crackle?new int[n]:null;
            colorTable=l.star()==ShellDesign.Star.colorShift && l.curves().gradient()==null?new int[l.life()+1]:null;
            if (colorTable!=null) for (int k=0;k<colorTable.length;k++) {
                float stage=(float)k/l.life()*l.colors().size();
                int stop=(int)stage;
                float blend=l.blendTime()==0?0:Math.clamp((stage-stop-(1-l.blendTime()))/l.blendTime(),0f,1f);
                colorTable[k]=palette.at((stop+blend)/(l.colors().size()-1));
            }
            double tilt = Math.toRadians(l.tilt()), roll = Math.toRadians(l.roll() + rotation);
            for (int i = 0; i < n; i++) {
                int starKey=keyBase+i*0x9e3779b9;
                if (phases!=null) phases[i]=l.star()==ShellDesign.Star.bees ? starKey^(starKey>>>16)
                    : (int)((groupSeed+i*0x9E3779B97F4A7C15L)>>>32);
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
                    case nebula -> {
                        // Stratified directions with independent radial and lifetime distributions.
                        int key=(int)(groupSeed^(groupSeed>>>32))+i*0x9e3779b9;
                        b=1-(2.0*i+1)/n;
                        double r=Math.sqrt(1-b*b),phi=i*2.39996323+spherePhase;
                        a=r*Math.cos(phi)+fx.noise()*(2*SparkAccents.unit(key^13)-1);
                        b+=fx.noise()*(2*SparkAccents.unit(key^29)-1);
                        c=r*Math.sin(phi)+fx.noise()*(2*SparkAccents.unit(key^53)-1);
                        double radius=fx.hollow()+(1-fx.hollow())*Math.pow(SparkAccents.unit(key^83),1.0/fx.density());
                        double scale=radius/Math.sqrt(a*a+b*b+c*c);
                        a*=scale; b*=scale; c*=scale;
                        if (lives!=null) lives[i]=Math.max(l.child()==null?2:l.child().at(),
                            Math.round(l.life()*(1-fx.lifeScatter()*SparkAccents.unit(key^137))));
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
                    case pinwheel -> {
                        double theta=angle+(SparkAccents.unit(starKey^11)-.5)*Math.min(.23,2.4/n);
                        double r=.94+.12*SparkAccents.unit(starKey^23);
                        a=r*Math.cos(theta); b=r*Math.sin(theta);
                        c=.09*(SparkAccents.unit(starKey^37)-.5);
                    }
                    case ring -> { }
                }
                if (l.star()==ShellDesign.Star.bees) {
                    a+=.32*(SparkAccents.unit(starKey^131)-.5);
                    b+=.32*(SparkAccents.unit(starKey^157)-.5);
                    c+=.32*(SparkAccents.unit(starKey^191)-.5);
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
                rotationX==null?null:this::rotateAt,accents) : null;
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
        private Origin starOrigin(int i,int t) {
            float a=dx(i,t)*travel[t], b=dy(i,t)*travel[t]-drop[t], c=dz(i,t)*travel[t];
            if (layer.star()==ShellDesign.Star.bees) {
                a+=layer.beeRange()*StarMotion.bee(phases[i],t,0,0);
                b+=layer.beeRange()*StarMotion.bee(phases[i],t,0,1);
                c+=layer.beeRange()*StarMotion.bee(phases[i],t,0,2);
            }
            return new Origin(a,b,c);
        }

        private Origin[] origins(ShellDesign.Split split,int t,int count,Random rng) {
            int n=layer.count();
            var result=new Origin[count];
            if (split.every()!=null) {
                for (int j=0;j<count;j++) result[j]=starOrigin(j*split.every(),t);
                return result;
            }
            boolean randomize=split.distribution()==ShellDesign.Distribution.random;
            if (split.placement()==ShellDesign.Placement.sphere) {
                float radius=layer.speed()*travel[t];
                for (int j=0;j<count;j++) {
                    double up=1-2*(randomize?rng.nextDouble():(j+.5)/count);
                    double angle=(randomize?rng.nextDouble()*Math.TAU:j*2.39996323)+Math.atan2(sin,cos);
                    double r=radius*Math.sqrt(1-up*up);
                    result[j]=new Origin((float)(r*Math.cos(angle)),(float)(radius*up)-drop[t],(float)(r*Math.sin(angle)));
                }
            } else if (randomize) {
                int[] indices=new int[n];
                for (int i=0;i<n;i++) indices[i]=i;
                for (int j=0;j<count;j++) {
                    int k=j+rng.nextInt(n-j);
                    result[j]=starOrigin(indices[k],t);
                    indices[k]=indices[j];
                }
            } else if (count==n || layer.shape()==ShellDesign.Shape.ring || layer.shape()==ShellDesign.Shape.fan) {
                for (int j=0;j<count;j++) {
                    int i=layer.shape()==ShellDesign.Shape.fan
                        ? (count==1?n/2:Math.round(j*(n-1f)/(count-1))) : j*n/count;
                    result[j]=starOrigin(i,t);
                }
            } else {
                var candidates=new Origin[n];
                for (int i=0;i<n;i++) candidates[i]=starOrigin(i,t);
                return spread(candidates,count);
            }
            return result;
        }

        private float dx(int i,int t) { return rotationX==null?vx[i]:vx[i]+(float)(shift(i,t)*cos); }
        private float dz(int i,int t) { return rotationX==null?vz[i]:vz[i]+(float)(shift(i,t)*sin); }
        private float dy(int i,int t) {
            return rotationX==null?vy[i]:(float)((vx[i]*cos+vz[i]*sin)*rotationY[t]+vy[i]*rotationX[t]);
        }

        // Reconstruct only releases that are still visible. A star owns one tick
        // residue, so even at full detail it never exceeds ceil(shedLife/interval).
        private void shed(float t,Sink sink) {
            var fx=accents.fx;
            int detail=sink.detail().embers();
            if (detail==0 || layer.glowIntensity()==0) return;
            int interval=fx.interval(), life=layer.life();
            int last=Math.min((int)t,life-1);
            boolean bee=layer.star()==ShellDesign.Star.bees;
            for (int j=Math.max(0,(int)t-fx.shedLife()+1);j<=last;j++) {
                float age=t-j, remain=1-age/fx.shedLife();
                float power=remain*remain*layer.glowIntensity()*fx.shedLight()
                    *ShellDesign.Curves.sample(layer.curves().glow(),(float)j/life)
                    *ShellDesign.Curves.sample(layer.curves().gradient(),(float)j/life);
                if (power<=0) continue;
                int rgb=colorTable==null?palette.at((float)j/life,layer.curves().gradient()):colorTable[j];
                float scale=layer.size()*fx.shedSize()*(.4f+.6f*remain);
                for (int i=Math.floorMod(j+accents.seed%interval,interval);i<vx.length;i+=interval) {
                    if (lives!=null && j>=lives[i]) continue;
                    int key=accents.seed+i*0x9e3779b9+j*0x632be5ab;
                    if (detail<100 && SparkAccents.unit(key)*100>=detail) continue;
                    float ax=dx(i,j)*travel[j], ay=dy(i,j)*travel[j]-drop[j], az=dz(i,j)*travel[j];
                    float bx=dx(i,j+1)*travel[j+1], by=dy(i,j+1)*travel[j+1]-drop[j+1], bz=dz(i,j+1)*travel[j+1];
                    if (bee) {
                        ax+=layer.beeRange()*StarMotion.bee(phases[i],j,0,0);
                        ay+=layer.beeRange()*StarMotion.bee(phases[i],j,0,1);
                        az+=layer.beeRange()*StarMotion.bee(phases[i],j,0,2);
                        bx+=layer.beeRange()*StarMotion.bee(phases[i],j+1,0,0);
                        by+=layer.beeRange()*StarMotion.bee(phases[i],j+1,0,1);
                        bz+=layer.beeRange()*StarMotion.bee(phases[i],j+1,0,2);
                    }
                    float carry=fx.inherit()*age, drift=fx.scatter()*age;
                    sink.point(x+ax+(bx-ax)*carry+(2*SparkAccents.unit(key^41)-1)*drift,
                        y+ay+(by-ay)*carry+(2*SparkAccents.unit(key^73)-1)*drift-.5f*fx.fall()*age*age,
                        z+az+(bz-az)*carry+(2*SparkAccents.unit(key^117)-1)*drift,
                        scale*(.7f+.6f*SparkAccents.unit(key^307)),rgb,power);
                }
            }
        }

        void emit(float time, Sink sink) {
            float t = time - start;
            int life = layer.life(), trail = layer.visibleTrail();
            if (layer.hidden() || t<0 || t>=life+layer.tailDuration()) return;
            if (accents!=null && accents.fx.shedding()) shed(t,sink);
            if (t>=life+trail) return;
            if (willow!=null) { willow.sampleAt(t,sink); return; }
            int tick = Math.min((int)t, life - 1);
            float f = Math.min(t - tick, 1);
            float dist = travel[tick] + (travel[tick+1]-travel[tick])*f;
            float fall = drop[tick] + (drop[tick+1]-drop[tick])*f;
            int step = sink.detail().trailStep();
            var curves=layer.curves();
            float burn=t/life;
            int head = colorTable==null?palette.at(burn,curves.gradient()):colorTable[tick];
            float size=layer.size()*ShellDesign.Curves.sample(curves.size(),burn);
            boolean legacyPulse=layer.star()==ShellDesign.Star.twinkle && layer.effects().flicker()==ShellDesign.Flicker.off;
            float twinkle=legacyPulse?ShellDesign.Curves.sample(curves.twinkle(),burn):1;
            boolean grains=accents!=null && accents.fx.grains() && sink.detail().embers()>0;
            float brightness = layer.glowIntensity() * Math.min(1, (life-t)/6)
                * ShellDesign.Curves.sample(curves.glow(),burn)*ShellDesign.Curves.sample(curves.gradient(),burn);
            // All stars in this group have the same age. Evaluate the curve once per segment.
            int end = trail==0 ? tick : Math.max(-1, (int)Math.floor(t-trail));
            int samples = 0;
            for (int j = tick; j > end; j--) {
                if (j != end+1 && (tick-j)%step != 0) continue;
                tailTicks[samples++] = j;
                float u = Math.max(0, 1 - (t-j)/trail);
                float decay = layer.afterglowDecay() == 1 ? u : (float)Math.pow(u, layer.afterglowDecay());
                tailColors[tick-j] = colorTable==null?palette.at((float)j/life,curves.gradient()):colorTable[j];
                tailWidth[tick-j]=layer.size()*.49f*u*ShellDesign.Curves.sample(curves.width(),1-u);
                tailEnergy[tick-j] = decay * .74f * Math.min(1,(life-j)/6f) * layer.trailBrightness()
                    * ShellDesign.Curves.sample(curves.trail(),1-u)*ShellDesign.Curves.sample(curves.gradient(),(float)j/life);
            }
            for (int i = 0; i < vx.length; i++) {
                int endLife=lives==null?life:(int)lives[i];
                if (t>=endLife+trail) continue;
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
                if (endLife<life && t>=endLife) {
                    px=x+vx[i]*travel[endLife];
                    py=y+vy[i]*travel[endLife]-drop[endLife];
                    pz=z+vz[i]*travel[endLife];
                    if (layer.star()==ShellDesign.Star.bees) {
                        px+=layer.beeRange()*StarMotion.bee(phases[i],endLife,0,0);
                        py+=layer.beeRange()*StarMotion.bee(phases[i],endLife,0,1);
                        pz+=layer.beeRange()*StarMotion.bee(phases[i],endLife,0,2);
                    }
                }
                float pulse=1;
                if (legacyPulse) {
                    double wave=.5+.5*Math.sin(t*.82*layer.twinkleRate()+i*2.4);
                    pulse=Math.max(0,1+twinkle*((float)(.12+.88*wave*wave*wave)-1));
                }
                float headPower=brightness*pulse;
                if (endLife<life) headPower*=Math.clamp((endLife-t)/5,0f,1f);
                if (accents!=null) {
                    float mod=accents.pulse(i,t,endLife);
                    if (accents.head) headPower*=mod;
                    if (accents.tail) pulse*=mod;
                }
                if (t<endLife && size>0 && headPower>0) {
                    if (layer.star()==ShellDesign.Star.crackle)
                        StarMotion.crackle(sink,phases[i],t,endLife,px,py,pz,size,head,headPower,layer.crackleRange());
                    sink.point(px,py,pz,size,head,headPower);
                }
                for (int sample = 0; sample < samples; sample++) {
                    int j = tailTicks[sample];
                    if (j>=endLife) continue;
                    float qx = x + dx(i,j)*travel[j], qy = y + dy(i,j)*travel[j]-drop[j], qz = z + dz(i,j)*travel[j];
                    if (layer.star()==ShellDesign.Star.bees) {
                        qx+=layer.beeRange()*StarMotion.bee(phases[i],j,0,0);
                        qy+=layer.beeRange()*StarMotion.bee(phases[i],j,0,1);
                        qz+=layer.beeRange()*StarMotion.bee(phases[i],j,0,2);
                    }
                    if (j<t && tailWidth[tick-j]>0 && tailEnergy[tick-j]>0 && pulse>0) {
                        int color=tailColors[tick-j];
                        float energy=tailEnergy[tick-j]*pulse;
                        sink.draw(px,py,pz,qx,qy,qz,tailWidth[tick-j],color,energy);
                        if (grains)
                            accents.grain(sink,i,j,px,py,pz,qx,qy,qz,tailWidth[tick-j]*2,color,energy);
                    }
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
            if (l.hidden() || t<0 || t>=l.life()+l.tailDuration()) continue;
            var fx=l.effects();
            if (fx.shedding()) {
                int releases=Math.min(t+1,l.life())-Math.max(0,t+1-fx.shedLife());
                if (releases>0) total+=(int)((long)l.count()*releases*detail.embers()/(100*fx.interval()));
            }
            if (t>=l.life()+l.visibleTrail()) continue;
            int live=t<l.life() ? 1 : 0;
            int segments=Math.min(t+1,l.visibleTrail())-Math.max(0,t-l.life()+1);
            segments=Math.ceilDiv(segments,detail.trailStep());
            int n=l.count();
            total+=n*(live+segments);
            if (fx.grains()) total+=n*segments*detail.embers()/100;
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

