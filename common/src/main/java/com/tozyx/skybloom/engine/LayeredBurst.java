package com.tozyx.skybloom.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Seeded trajectory compilation allows deterministic random-access editor previews. */
public final class LayeredBurst implements Effect {
    private final List<Group> groups = new ArrayList<>();
    private final Random random;
    private final double cosYaw, sinYaw, spherePhase;
    private int age, capacity, duration;

    public LayeredBurst(ShellDesign design, float yawDegrees) {
        this(design, yawDegrees, design.seed());
    }

    public LayeredBurst(ShellDesign design, float yawDegrees, long seed) {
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
            capacity += layer.count() * (1 + layer.trail());
            duration = Math.max(duration, g.start + layer.life() + layer.trail());
            var child = layer.child();
            if (child == null) continue;
            int t = child.at();
            for (int i = 0; i < layer.count(); i += child.every()) {
                compile(child.layers(), g.start + t, x + g.vx[i] * g.travel[t],
                    y + g.vy[i] * g.travel[t] - g.drop[t], z + g.vz[i] * g.travel[t],
                    rotation + (i / child.every()) * child.spinStep());
            }
        }
    }

    private final class Group {
        final ShellDesign.Layer layer;
        final int start;
        final float x,y,z;
        final float[] travel, drop, vx, vy, vz, tailEnergy;
        final Palette palette;
        final int[] tailColors;

        Group(ShellDesign.Layer l, int start, float x, float y, float z, float rotation) {
            this.layer = l;
            this.start = start;
            this.x = x;
            this.y = y;
            this.z = z;
            palette = new Palette(l.colors().stream().mapToInt(c -> Integer.parseInt(c.substring(1),16)).toArray());
            tailColors = new int[l.trail()];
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
            int n = l.count();
            vx = new float[n]; vy = new float[n]; vz = new float[n];
            double tilt = Math.toRadians(l.tilt()), roll = Math.toRadians(l.roll() + rotation);
            for (int i = 0; i < n; i++) {
                double angle = i * Math.TAU / n;
                double a = Math.cos(angle), b = Math.sin(angle), c = 0;
                switch (l.shape()) {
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
                    case ring -> { }
                }
                double up = b * Math.cos(tilt) - c * Math.sin(tilt);
                double forward = b * Math.sin(tilt) + c * Math.cos(tilt);
                double side = a * Math.cos(roll) - up * Math.sin(roll);
                double speed = l.speed() * (1 + (random.nextDouble()*2-1) * l.jitter());
                vx[i] = (float)((side*cosYaw - forward*sinYaw) * speed);
                vy[i] = (float)((a*Math.sin(roll) + up*Math.cos(roll)) * speed);
                vz[i] = (float)((side*sinYaw + forward*cosYaw) * speed);
            }
        }

        void emit(float time, Sink sink) {
            float t = time - start;
            int life = layer.life(), trail = layer.trail();
            if (t < 0 || t >= life + trail) return;
            int tick = Math.min((int)t, life - 1);
            float f = Math.min(t - tick, 1);
            float dist = travel[tick] + (travel[tick+1]-travel[tick])*f;
            float fall = drop[tick] + (drop[tick+1]-drop[tick])*f;
            int step = sink.detail().trailStep();
            int head = palette.at(t/life);
            float brightness = layer.glowIntensity() * Math.min(1, (life-t)/6);
            // All stars in this group have the same age. Evaluate the curve once per segment.
            int end = layer.trailBrightness() == 0 ? tick : Math.max(-1, (int)Math.floor(t-trail));
            for (int j = tick; j > end; j--) {
                float u = Math.max(0, 1 - (t-j)/trail);
                float decay = layer.afterglowDecay() == 1 ? u : (float)Math.pow(u, layer.afterglowDecay());
                tailColors[tick-j] = palette.at((float)j/life);
                tailEnergy[tick-j] = decay * .74f * Math.min(1,(life-j)/6f) * layer.trailBrightness();
            }
            for (int i = 0; i < vx.length; i++) {
                float px = x + vx[i]*dist, py = y + vy[i]*dist - fall, pz = z + vz[i]*dist;
                if (t < life && brightness > 0) sink.point(px,py,pz,layer.size(),head,brightness);
                for (int j = tick; j > end; j--) {
                    if (step>1 && j!=end+1 && (tick-j)%step!=0) continue;
                    float qx = x + vx[i]*travel[j], qy = y + vy[i]*travel[j]-drop[j], qz = z + vz[i]*travel[j];
                    float fade = 1 - (t-j)/trail;
                    if (j < t) sink.draw(px,py,pz,qx,qy,qz,layer.size()*.49f*fade,
                        tailColors[tick-j], tailEnergy[tick-j]);
                    px = qx; py = qy; pz = qz;
                }
            }
        }
    }

    public int duration() { return duration; }
    public int capacity() { return capacity; }
    public boolean alive() { return age < duration; }
    public void tick(ParticleWorkers workers) { if (alive()) age++; }
    public void emit(float partial, Sink sink) { sampleAt(age + Math.clamp(partial,0f,1f), sink); }
    public void sampleAt(float tick, Sink sink) {
        for (var group : groups) group.emit(tick, sink);
    }
}

