package com.tozyx.skybloom.client.render;

/** Estimate an idle baseline without feeding firework frame times back into the target. */
final class AutoFrameTarget {
    private static final long SECOND = 1_000_000_000L;
    private long last, elapsed, settleUntil;
    private int frames, cap, mode = -1, width, height;
    private boolean vsync;
    private double previous, baseline;

    void reset(long now) {
        baseline = 0;
        settleUntil = now + SECOND;
        interrupt();
    }

    void interrupt() {
        last = elapsed = frames = 0;
        previous = 0;
    }

    // A zero cap means unlimited. Keep the last good measurement while a menu is open.
    void sample(long now, boolean idle, int limit, boolean sync, int shader, int w, int h) {
        if (limit != cap || sync != vsync || shader != mode || width != w || height != h) {
            cap = limit;
            vsync = sync;
            mode = shader;
            width = w;
            height = h;
            reset(now);
        }
        if (!idle || now < settleUntil) {
            interrupt();
            return;
        }
        long dt = now - last;
        boolean first = last == 0;
        last = now;
        if (first) return;
        if (dt <= 0 || dt > 150_000_000L) {
            interrupt();
            return;
        }
        frames++;
        elapsed += dt;
        if (elapsed < SECOND) return;
        double fps = frames * (double) SECOND / elapsed;
        if (previous > 0 && Math.abs(fps - previous) <= previous * .10) {
            baseline = (previous + fps) * .5;
        }
        previous = fps;
        frames = 0;
        elapsed = 0;
    }

    int fps() {
        double rate = baseline;
        if (cap > 0) rate = Math.min(rate, cap);
        if (baseline == 0) return cap == 0 ? 60 : Math.min(60, withHeadroom(cap));
        return withHeadroom(rate);
    }

    private static int withHeadroom(double rate) {
        return Math.max(1, (int) Math.round(rate * .85));
    }
}
