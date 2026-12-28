package com.tozyx.skybloom.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Client-thread collection. Reserve peak capacity, including trails and smoke, at admission. */
public final class EffectBatch<T extends EffectBatch.Entry> implements Effect, Effect.Sink {
    public interface Entry {
        Effect effect();
        double x();
        double y();
        double z();
        default void afterTick() {}
    }

    public static final int MAX_SHELLS = 64;
    public static final int MAX_INSTANCES = 524288;
    private final ArrayList<T> entries = new ArrayList<>();
    private final List<T> view = Collections.unmodifiableList(entries);
    public static final int SHELL_LIMIT = 128, INSTANCE_LIMIT = 1048576;
    private int shellLimit = MAX_SHELLS, instanceLimit = MAX_INSTANCES;
    private Detail detail = Detail.FULL;
    private int sparks, smoke, rejected;

    public void limits(int shells, int instances) {
        if (shells<1 || shells>SHELL_LIMIT || instances<1 || instances>INSTANCE_LIMIT)
            throw new IllegalArgumentException("Invalid firework budget");
        shellLimit = shells;
        instanceLimit = instances;
    }

    public void detail(Detail value) { detail = value; }
    @Override public Detail detail() { return detail; }
    private double eyeX, eyeY, eyeZ;
    private float dx, dy, dz;
    private Sink output;
    private boolean samplingSmoke;

    public float relativeX(Entry e) { return (float)(e.x() - eyeX); }
    public float relativeY(Entry e) { return (float)(e.y() - eyeY); }
    public float relativeZ(Entry e) { return (float)(e.z() - eyeZ); }
    public void recordDisplayed(int sparks,int smoke) { drawn=sparks; clouds=smoke; }
    public void recordPackedSparks(int count) { drawn = count; }
    private int drawn, clouds;

    public List<T> entries() { return view; }
    public int rejected() { return rejected; }
    public int drawn() { return drawn; }
    public int clouds() { return clouds; }
    public boolean alive() { return !entries.isEmpty(); }
    public int capacity() { return sparks; }
    public int smokeCapacity() { return smoke; }

    public boolean add(T entry) {
        Effect e = entry.effect();
        if (entries.size() >= shellLimit ||
            (long)sparks + smoke + e.capacity() + e.smokeCapacity() > instanceLimit) {
            rejected++;
            return false;
        }
        sparks += e.capacity();
        smoke += e.smokeCapacity();
        entries.add(entry);
        return true;
    }

    public void clear() {
        entries.clear();
        sparks = smoke = rejected = drawn = clouds = 0;
    }

    public void tick(ParticleWorkers workers) {
        entries.removeIf(entry -> {
            Effect e = entry.effect();
            e.tick(workers);
            entry.afterTick();
            if (e.alive()) return false;
            sparks -= e.capacity();
            smoke -= e.smokeCapacity();
            return true;
        });
        if (!alive()) drawn = clouds = 0;
    }

    public void camera(double x, double y, double z) {
        eyeX = x;
        eyeY = y;
        eyeZ = z;
        drawn = clouds = 0;
    }

    public void emit(float partial, Sink sink) { sample(partial, sink, false); }
    public void emitSmoke(float partial, Sink sink) { sample(partial, sink, true); }

    private void sample(float partial, Sink sink, boolean smokePass) {
        output = sink;
        samplingSmoke = smokePass;
        try {
            for (Entry entry : entries) {
                // Subtract in double precision before converting world coordinates to floats.
                dx = relativeX(entry);
                dy = relativeY(entry);
                dz = relativeZ(entry);
                if (smokePass) entry.effect().emitSmoke(partial, this);
                else {
                    sink.beginShell();
                    entry.effect().emit(partial, this);
                }
            }
        } finally {
            output = null;
        }
    }

    public void draw(float x, float y, float z, float ex, float ey, float ez,
                     float radius, int rgb, float energy) {
        if (samplingSmoke) clouds++;
        else drawn++;
        output.draw(x+dx, y+dy, z+dz, ex+dx, ey+dy, ez+dz, radius, rgb, energy);
    }

    public void tintedSmoke(float x, float y, float z, float size, int rgb, float opacity) {
        clouds++;
        output.tintedSmoke(x+dx, y+dy, z+dz, size, rgb, opacity);
    }
}
