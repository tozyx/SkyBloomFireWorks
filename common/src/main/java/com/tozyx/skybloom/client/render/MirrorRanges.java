package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.EffectBatch;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/** Contiguous instance ranges in the shared VBO. Only collect bounds for Photon HDR draws. */
final class MirrorRanges {
    static final class Bounds {
        int start, end;
        float x0,y0,z0,x1,y1,z1,radius;
        void add(float x,float y,float z,float ex,float ey,float ez,float radius) {
            x0 = Math.min(x0, Math.min(x,ex));
            y0 = Math.min(y0, Math.min(y,ey));
            z0 = Math.min(z0, Math.min(z,ez));
            x1 = Math.max(x1, Math.max(x,ex));
            y1 = Math.max(y1, Math.max(y,ey));
            z1 = Math.max(z1, Math.max(z,ez));
            this.radius = Math.max(this.radius,radius);
            end++;
        }
        void reset(int first) {
            start = end = first;
            x0 = y0 = z0 = Float.POSITIVE_INFINITY;
            x1 = y1 = z1 = Float.NEGATIVE_INFINITY;
            radius = 0;
        }
    }

    private final Bounds[] shells = new Bounds[EffectBatch.SHELL_LIMIT];
    private final FrustumIntersection volume = new FrustumIntersection();
    private final Matrix4f clip = new Matrix4f();
    private int size;
    int ranges, visible, total;
    final int[] start = new int[shells.length], count = new int[shells.length];

    void clear() { size = total = ranges = visible = 0; }

    Bounds begin(int first) {
        if (shells[size] == null) shells[size] = new Bounds();
        Bounds b = shells[size++];
        b.reset(first);
        return b;
    }

    void add(float x,float y,float z,float ex,float ey,float ez,float radius) {
        shells[size-1].add(x,y,z,ex,ey,ez,radius);
        total++;
    }

    int select(Matrix4f model, Matrix4f projection, int height) {
        volume.set(clip.set(projection).mul(model));
        ranges = visible = 0;
        for (int i=0; i<size; i++) {
            var b = shells[i];
            if (b.start == b.end) continue;
            // Include billboard corners and the shader's minimum screen-space ribbon width.
            float depth = Math.abs(model.m32()) + Math.abs(model.m02()) * Math.max(Math.abs(b.x0),Math.abs(b.x1))
                + Math.abs(model.m12()) * Math.max(Math.abs(b.y0),Math.abs(b.y1))
                + Math.abs(model.m22()) * Math.max(Math.abs(b.z0),Math.abs(b.z1));
            float pad = 2 * Math.max(b.radius, 1.18f * depth / (height * Math.abs(projection.m11()))) + .01f;
            if (!volume.testAab(b.x0-pad,b.y0-pad,b.z0-pad,b.x1+pad,b.y1+pad,b.z1+pad)) continue;
            int n = b.end - b.start;
            visible += n;
            if (ranges > 0 && start[ranges-1]+count[ranges-1] == b.start) count[ranges-1] += n;
            else {
                start[ranges] = b.start;
                count[ranges++] = n;
            }
        }
        return visible;
    }
}
