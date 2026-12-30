package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.client.config.PerformanceConfig;
import com.tozyx.skybloom.client.config.PerformanceConfig.Warmup;
import com.tozyx.skybloom.engine.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Warm the real packing jobs using private data only. Never call a graphics API here. */
final class RenderWarmup {
    private record Shell(Effect effect,double x,double y,double z) implements EffectBatch.Entry {}
    final Warmup mode;
    final WarmupPlan plan = new WarmupPlan();
    volatile int completed;
    volatile long workNanos;
    private volatile boolean cancelled, failed;
    private volatile Work work;
    private Thread thread;

    RenderWarmup(Warmup mode) { this.mode = mode; }

    boolean busy() { return thread!=null && thread.isAlive(); }
    boolean finished() { return cancelled || failed || completed>=mode.batches; }

    String state() {
        if (mode==Warmup.OFF) return "off";
        if (failed) return "failed";
        if (completed>=mode.batches) return "ready";
        if (cancelled) return completed==0 ? "skipped" : "partial";
        return busy() ? "running" : plan.status();
    }

    void startBatch(ParticleWorkers workers) {
        if (finished() || busy()) return;
        thread = Thread.ofVirtual().name("SkyBloomFireWorks warmup").start(() -> {
            long start = System.nanoTime();
            try {
                Work current = work;
                if (cancelled) return;
                if (current==null) work = current = new Work();
                if (cancelled) return;
                // Exercise alternate packing paths before the first crowded display.
                // Keep the same number of jobs and the same cancellation policy.
                current.batch.detail(current.details[completed % current.details.length]);
                current.batch.camera(0,0,0);
                current.frame.build(current.batch,(completed%10)*.1f,current.data,true,true,workers);
                completed++;
            } catch (RuntimeException failure) {
                failed = true;
                System.getLogger("SkyBloomFireWorks").log(System.Logger.Level.WARNING,"Warmup failed",failure);
            } finally {
                workNanos += System.nanoTime()-start;
                if (finished()) work = null;
            }
        });
    }

    void cancel() {
        cancelled = true;
        work = null;
    }

    void close() {
        cancel();
        // Keep the shared worker pool alive until the warmup task has stopped using it.
        boolean interrupted=false;
        while (busy()) {
            try { thread.join(); }
            catch (InterruptedException ex) { interrupted=true; }
        }
        thread=null;
        work=null;
        if (interrupted) Thread.currentThread().interrupt();
    }

    private final class Work {
        final EffectBatch<Shell> batch = new EffectBatch<>();
        final SparkFrame frame = new SparkFrame();
        final Effect.Detail[] details = new Effect.Detail[4];
        final java.nio.FloatBuffer data;

        Work() {
            var config = new PerformanceConfig();
            for (int i=0; i<details.length; i++) details[i] = config.detail(i);
            for (int i=0; i<mode.shells && !cancelled; i++) {
                var willow = new WillowLaunch(341+i);
                for (int t=0; t<93; t++) willow.tick(null);
                batch.add(new Shell(willow,i*8,68,-88));
            }
            data = ByteBuffer.allocateDirect((batch.capacity()+batch.smokeCapacity())*SparkFrame.BYTES)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        }
    }
}
