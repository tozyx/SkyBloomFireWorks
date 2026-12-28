package com.tozyx.skybloom.client.render;

import static com.tozyx.skybloom.client.config.PerformanceConfig.Warmup;

/** Render-thread scheduler. All intervals use monotonic time, never game ticks. */
final class WarmupPlan {
    enum Action { NONE, SPARK_PROGRAM, ENVIRONMENT_PROGRAM, CPU }

    private long earliest, last, next, window, baseline;
    private int frames, idle, stage;
    private boolean stable;
    private String status = "pending";

    String status() { return status; }

    void enter(long now, Warmup mode) {
        earliest = now + mode.delay;
        stage = idle = 0;
        baseline = 0;
        resetWindow(now);
        next = earliest;
        status = mode == Warmup.OFF ? "off" : "delayed";
    }

    private void resetWindow(long now) {
        last = window = now;
        frames = 0;
        stable = false;
    }

    Action step(long now,Warmup mode,boolean available,boolean shaderChanged,boolean busy) {
        if (mode == Warmup.OFF) return Action.NONE;
        if (shaderChanged || !available) {
            resetWindow(now);
            idle = 0;
            next = Math.max(next,now+(shaderChanged ? 3_000_000_000L : 500_000_000L));
            baseline = 0;
            status = "paused";
            return Action.NONE;
        }
        long dt = now-last;
        last = now;
        idle++;
        if (mode != Warmup.FULL) {
            // Learn the local frame time so a stable 30 FPS cap is also eligible.
            if (dt>50_000_000L || (baseline>0 && dt>Math.max(20_000_000L,baseline*2))) {
                resetWindow(now);
                baseline = 0;
                next = Math.max(next,now+750_000_000L);
            } else if (++frames>=10 && now-window>=500_000_000L) {
                long mean = (now-window)/frames;
                stable = mean<=40_000_000L && (baseline==0 || mean<=baseline*1.25);
                baseline = mean;
                frames = 0;
                window = now;
            }
            if (now<earliest || !stable) {
                status = now<earliest ? "delayed" : "unstable";
                return Action.NONE;
            }
        } else if (idle<10) return Action.NONE;
        status = "queued";
        if (busy || now<next) return Action.NONE;
        next = now+mode.interval;
        if (stage==0) { stage++; return Action.SPARK_PROGRAM; }
        if (stage==1) { stage++; return Action.ENVIRONMENT_PROGRAM; }
        return Action.CPU;
    }
}
