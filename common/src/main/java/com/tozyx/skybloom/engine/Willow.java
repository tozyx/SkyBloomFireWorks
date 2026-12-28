package com.tozyx.skybloom.engine;

import java.util.Random;

/** A ballistic canopy with fading, persistent trails. All coordinates are shell-local. */
public final class Willow implements Effect {
    private static final int COUNT = 216, TRAIL = 39, RING = TRAIL + 2;
    private static final float DRAG = .944f, GRAVITY = .046f;
    private final float[] x = new float[COUNT * RING], y = new float[x.length], z = new float[x.length];
    private final float[] vx = new float[COUNT], vy = new float[COUNT], vz = new float[COUNT];
    private final float[] life = new float[COUNT], width = new float[COUNT];
    private final Palette palette;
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

    public Willow(long seed, Palette palette) {
        this.palette = palette;
        Random rng = new Random(seed);
        for (int i = 0; i < COUNT; i++) {
            double a = i * 2.39996323 + rng.nextDouble() * .12;
            double up = rng.nextDouble(-.38, 1);
            double speed = rng.nextDouble(1.65, 2.42) * (i % 5 == 0 ? .62 : 1);
            double radial = speed * Math.sqrt(1 - up * up);
            vx[i] = (float) (Math.cos(a) * radial);
            vz[i] = (float) (Math.sin(a) * radial);
            vy[i] = (float) (up * speed + .64);
            life[i] = (float) (rng.nextDouble(62, 91) + 26 * up);
            width[i] = rng.nextFloat(.14f, .27f);
        }
    }

    @Override public int capacity() { return COUNT * (1 + 2 * TRAIL); }
    @Override public boolean alive() { return age < 117 + TRAIL; }

    @Override public void tick(ParticleWorkers workers) {
        if (!alive()) return;
        int src = age % RING * COUNT;
        int dst = (age + 1) % RING * COUNT;
        for (int i = 0; i < COUNT; i++) {
            x[dst+i] = x[src+i] + vx[i];
            y[dst+i] = y[src+i] + vy[i];
            z[dst+i] = z[src+i] + vz[i];
            vx[i] *= DRAG;
            vy[i] = vy[i] * DRAG - GRAVITY;
            vz[i] *= DRAG;
        }
        age++;
    }

    @Override public void emit(float partial, Sink sink) {
        if (!alive()) return;
        float t = Math.clamp(partial, 0f, 1f);
        float[] flickers = FLICKER.get().at(age + t);
        int step = sink.detail().trailStep();
        int density = sink.detail().embers();
        int last = Math.min(TRAIL-1,age);
        int head = age % RING * COUNT;
        for (int i = 0; i < COUNT; i++) {
            float px = x[head+i] + t * vx[i];
            float py = y[head+i] + t * vy[i];
            float pz = z[head+i] + t * vz[i];
            float burn = (age + t) / life[i];
            if (burn < 1) {
                sink.point(px, py, pz, width[i] * 1.32f, palette.at(.62f * burn),
                    Math.min(1, (1 - burn) * 5));
            }
            for (int j = 0; j < TRAIL && j <= age; j++) {
                int tick = age - j;
                // Connect the retained endpoints rather than dropping disconnected segments.
                if (step>1 && j!=last && j%step!=0 && tick<life[i]) continue;
                int k = tick % RING * COUNT + i;
                float tail = (j + t) / TRAIL;
                float fuel = Math.clamp((life[i] - tick) / 16, 0f, 1f);
                if (fuel > 0 && (j != 0 || t > 0)) {
                    float fade = (1 - tail) * fuel;
                    int color = palette.at(.44f * tick / life[i] + .62f * tail);
                    float size = width[i] * (1 - .7f * tail);
                    sink.draw(px, py, pz, x[k], y[k], z[k], size * .32f, color, fade * .42f);
                    // Independent square sparks hang briefly behind the falling stars.
                    int hash = (i * 733 + tick * 1999) * 0x45d9f3b;
                    if ((hash & 3) != 0 && (density==100 || (hash >>> 16)%100<density)) {
                        float flicker = flickers[hash & 255];
                        float jitter = (((hash >>> 8) & 255) / 255f - .5f) * tail;
                        sink.point(x[k] + jitter, y[k] - tail * tail * 2, z[k],
                            size * (.72f + (hash >>> 30) * .16f), color, fade * flicker);
                    }
                }
                px = x[k]; py = y[k]; pz = z[k];
            }
        }
    }
}
