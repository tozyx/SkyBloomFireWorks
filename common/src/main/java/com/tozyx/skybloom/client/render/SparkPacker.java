package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.EffectBatch;
import com.tozyx.skybloom.engine.ParticleWorkers;
import java.nio.FloatBuffer;

/** Independent shell writers. Mapped frames can draw disjoint spans without a compaction copy. */
final class SparkPacker {
    private static final int STRIDE = SparkFrame.STRIDE;
    private final Slot[] slots = new Slot[EffectBatch.SHELL_LIMIT];
    private float[] staging = new float[0];

    private final class Slot implements Effect.Sink {
        int first, cursor, limit;
        FloatBuffer mapped;
        Effect.Detail detail;
        @Override public Effect.Detail detail() { return detail; }
        float dx, dy, dz;
        MirrorRanges.Bounds bounds;

        @Override public void draw(float x,float y,float z,float ex,float ey,float ez,
                                   float radius,int rgb,float energy) {
            int i = cursor;
            if (i >= limit) throw new IllegalStateException("Exceeded reserved spark capacity");
            x += dx; y += dy; z += dz;
            ex += dx; ey += dy; ez += dz;
            if (mapped != null) {
                mapped.put(x).put(y).put(z).put(radius).put(ex).put(ey).put(ez).put(energy).put(rgb);
            } else {
                float[] a = staging;
                a[i] = x; a[i+1] = y; a[i+2] = z; a[i+3] = radius;
                a[i+4] = ex; a[i+5] = ey; a[i+6] = ez; a[i+7] = energy; a[i+8] = rgb;
            }
            cursor = i + STRIDE;
            if (bounds != null) bounds.add(x,y,z,ex,ey,ez,radius);
        }
    }

    ParticleWorkers.Timing pack(EffectBatch<?> batch, float partial, FloatBuffer buffer,
              MirrorRanges mirror, ParticleWorkers workers, SparkFrame direct) {
        int required = batch.capacity()*STRIDE;
        if (direct == null && staging.length < required) {
            int grown = Math.min(EffectBatch.INSTANCE_LIMIT*STRIDE, staging.length + staging.length/2);
            staging = new float[Math.max(required, grown)];
        }
        var entries = batch.entries();
        int n = entries.size();
        int offset = 0;
        for (int i=0; i<n; i++) {
            var entry = entries.get(i);
            if (slots[i] == null) slots[i] = new Slot();
            Slot slot = slots[i];
            slot.detail = batch.detail();
            slot.dx = batch.relativeX(entry);
            slot.dy = batch.relativeY(entry);
            slot.dz = batch.relativeZ(entry);
            slot.bounds = mirror == null ? null : mirror.begin(0);
            slot.first = slot.cursor = offset;
            offset += entry.effect().capacity()*STRIDE;
            slot.limit = offset;
        }
        // Each worker uses a private view with an independent position and limit.
        int base = buffer.position();
        ParticleWorkers.Timing timing;
        try {
            if (direct != null) for (int i=0; i<n; i++) {
                Slot slot = slots[i];
                slot.mapped = buffer.slice(base+slot.first,slot.limit-slot.first);
            }
            timing = workers.forShells(n, i -> entries.get(i).effect().emit(partial, slots[i]));
        } finally {
            for (int i=0; i<n; i++) slots[i].mapped = null;
        }
        int count = 0;
        for (int i=0; i<n; i++) {
            Slot slot = slots[i];
            int start = direct == null ? buffer.position() : base + slot.first;
            int length = slot.cursor-slot.first;
            count += length/STRIDE;
            if (mirror != null) {
                slot.bounds.start = start/STRIDE;
                slot.bounds.end += slot.bounds.start;
            }
            if (direct == null) buffer.put(staging, slot.first, length);
            else if (length > 0) {
                direct.range(start/STRIDE,length/STRIDE);
                buffer.position(start+length);
            }
        }
        if (mirror != null) mirror.total = count;
        batch.recordPackedSparks(count);
        return timing;
    }
}
