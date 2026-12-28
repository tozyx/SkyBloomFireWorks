package com.tozyx.skybloom.engine;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.RecursiveAction;

/** Runs disjoint ranges. The caller waits for completion before publishing a new tick. */
public final class ParticleWorkers implements AutoCloseable {
    private static final int GRAIN = 4096;
    private final ForkJoinPool pool;

    public ParticleWorkers(int parallelism) {
        pool = new ForkJoinPool(parallelism);
    }

    @FunctionalInterface
    interface Range {
        void update(int from, int end);
    }

    void run(int count, Range update) {
        int parts = Math.min(count / GRAIN, pool.getParallelism());
        if (parts < 2) {
            update.update(0, count);
            return;
        }
        pool.invoke(new RecursiveAction() {
            protected void compute() {
                ForkJoinTask<?>[] jobs = new ForkJoinTask<?>[parts];
                for (int i = 0; i < parts; i++) {
                    int start = count * i / parts;
                    int end = count * (i + 1) / parts;
                    jobs[i] = ForkJoinTask.adapt(() -> update.update(start, end));
                }
                invokeAll(jobs);
            }
        });
    }

    /** Independent, bounded render jobs. Always join every writer before reusing staging memory. */
    public record Timing(long[] jobs, long joinNanos, long[] cpu) {
        public Timing(long[] jobs,long joinNanos) { this(jobs,joinNanos,null); }
    }

    private volatile java.lang.management.ThreadMXBean clock;

    public void diagnostics(boolean enabled) {
        var bean = enabled ? java.lang.management.ManagementFactory.getThreadMXBean() : null;
        clock = bean!=null && bean.isCurrentThreadCpuTimeSupported() && bean.isThreadCpuTimeEnabled() ? bean : null;
    }

    public Timing forShells(int count, java.util.function.IntConsumer job) {
        int parts = Math.min(count, pool.getParallelism());
        if (parts < 2) {
            long start = System.nanoTime();
            for (int i=0; i<count; i++) job.accept(i);
            return new Timing(new long[]{System.nanoTime()-start},0);
        }
        ForkJoinTask<?>[] tasks = new ForkJoinTask<?>[parts];
        Throwable failure = null;
        long[] durations = new long[parts];
        var timer=clock;
        long[] cpu=timer==null ? null : new long[parts];
        int submitted = 0;
        try {
            for (int part=0; part<parts; part++) {
                int first = part;
                tasks[part] = pool.submit(() -> {
                    long cpuStart=timer==null ? 0 : timer.getCurrentThreadCpuTime();
                    long start = System.nanoTime();
                    for (int i=first; i<count; i+=parts) job.accept(i);
                    durations[first] = System.nanoTime()-start;
                    if (timer!=null) cpu[first]=Math.max(0,timer.getCurrentThreadCpuTime()-cpuStart);
                });
                submitted++;
            }
        } catch (RuntimeException | Error e) {
            failure = e;
        }
        // A partial submission must not leave existing jobs writing into released GPU memory.
        long join = System.nanoTime();
        for (int i=0; i<submitted; i++) {
            try { tasks[i].join(); }
            catch (RuntimeException | Error e) { if (failure == null) failure = e; }
        }
        if (failure instanceof Error e) throw e;
        if (failure instanceof RuntimeException e) throw e;
        return new Timing(durations,System.nanoTime()-join,cpu);
    }

    @Override public void close() {
        pool.close();
    }
}
