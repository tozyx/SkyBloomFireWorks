package com.tozyx.skybloom.engine;

import java.util.Random;

/** One spherical shell. Local coordinates in blocks, velocities per game tick. */
public final class Burst implements Effect {
    public int capacity() { return size(); }
    public void emit(float partial, Effect.Sink sink) {
        sample(partial, (x,y,z,e) -> sink.point(x,y,z,.09f,0xffbd55,e));
    }
    public static final int LIFETIME = 56;
    private final float[] x, y, z, vx, vy, vz;
    private int age;
    public static final int MAX_SPARKS = 131072;
    public int size() { return x.length; }

    public Burst(int count, long seed) {
        if (count < 1 || count > MAX_SPARKS) throw new IllegalArgumentException("Invalid spark count");
        x = new float[count];
        y = new float[count];
        z = new float[count];
        vx = new float[count];
        vy = new float[count];
        vz = new float[count];
        var random = new Random(seed);
        for (int i = 0; i < count; i++) {
            double up = random.nextDouble() * 2 - 1;
            double angle = random.nextDouble() * Math.TAU;
            double speed = 0.64 + random.nextDouble() * 0.16;
            double radius = speed * Math.sqrt(1 - up * up);
            vx[i] = (float) (radius * Math.cos(angle));
            vy[i] = (float) (speed * up);
            vz[i] = (float) (radius * Math.sin(angle));
        }
    }

    public boolean alive() {
        return age < LIFETIME;
    }

    public void tick() {
        tick(null);
    }

    public void tick(ParticleWorkers workers) {
        if (!alive()) return;
        if (workers == null) advance(0, size());
        else workers.run(size(), this::advance);
        age++;
    }

    private void advance(int from, int end) {
        for (int i = from; i < end; i++) {
            x[i] += vx[i];
            y[i] += vy[i];
            z[i] += vz[i];
            vx[i] *= 0.96f;
            vy[i] = vy[i] * 0.96f - 0.018f;
            vz[i] *= 0.96f;
        }
    }

    @FunctionalInterface
    public interface Sink {
        void spark(float x, float y, float z, float intensity);
    }

    /** Interpolate toward the next tick without mutating the simulation. */
    public void sample(float partial, Sink sink) {
        if (!alive()) return;
        float t = Math.clamp(partial, 0f, 1f);
        float intensity = 1 - (age + t) / LIFETIME;
        for (int i = 0; i < x.length; i++) {
            sink.spark(x[i] + vx[i] * t, y[i] + vy[i] * t, z[i] + vz[i] * t, intensity);
        }
    }
}

