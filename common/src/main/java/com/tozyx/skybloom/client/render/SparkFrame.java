package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.EffectBatch;
import com.tozyx.skybloom.engine.ParticleWorkers;
import java.nio.FloatBuffer;

/**
 * Backend-independent instance layout: start.xyz, radius, end.xyz, energy, RGB24 as float.
 * Smoke occupies the prefix. Only the explicit ranges following it contain live sparks.
 * The caller owns the writable memory and must keep it alive through the last draw.
 */
final class SparkFrame implements Effect.Sink {
    static final int STRIDE = 9;
    static final int BYTES = STRIDE * Float.BYTES;
    final MirrorRanges mirror = new MirrorRanges();
    final int[] first = new int[EffectBatch.SHELL_LIMIT], count = new int[first.length];
    private final SparkPacker packer = new SparkPacker();
    private FloatBuffer target;
    private boolean bounds;
    int ranges, smoke, sparks;
    boolean parallel;
    ParticleWorkers.Timing timing;

    void range(int start, int n) {
        if (n == 0) return;
        sparks += n;
        if (ranges > 0 && first[ranges-1]+count[ranges-1] == start) {
            count[ranges-1] += n;
        } else {
            first[ranges] = start;
            count[ranges++] = n;
        }
    }

    void build(Effect effect, float partial, FloatBuffer memory, boolean reflect,
               boolean direct, ParticleWorkers workers) {
        parallel = workers != null && sparks >= 24000 && effect instanceof EffectBatch<?> batch
            && batch.entries().size() >= 2;
        timing = null;
        ranges = sparks = 0;
        mirror.clear();
        target = memory.clear();
        try {
            effect.emitSmoke(partial,this);
            smoke = memory.position()/STRIDE;
            if (parallel) {
                timing = packer.pack((EffectBatch<?>)effect,partial,memory,reflect ? mirror : null,workers,direct ? this : null);
                if (!direct) range(smoke,memory.position()/STRIDE-smoke);
            } else {
                bounds = reflect;
                if (reflect && !(effect instanceof EffectBatch<?>)) beginShell();
                effect.emit(partial,this);
                range(smoke,memory.position()/STRIDE-smoke);
            }
            memory.flip();
        } finally {
            target = null;
            bounds = false;
        }
    }

    @Override public void beginShell() {
        if (bounds) mirror.begin(target.position()/STRIDE);
    }

    @Override public void tintedSmoke(float x,float y,float z,float size,int rgb,float opacity) {
        // Negative values distinguish authored smoke from auto-lit ash.
        draw(x,y,z,x,y,z,size,-1-rgb,opacity);
    }

    @Override public void draw(float x,float y,float z,float ex,float ey,float ez,
                               float radius,int rgb,float energy) {
        if (bounds) mirror.add(x,y,z,ex,ey,ez,radius);
        target.put(x).put(y).put(z).put(radius).put(ex).put(ey).put(ez).put(energy).put(rgb);
    }
}
