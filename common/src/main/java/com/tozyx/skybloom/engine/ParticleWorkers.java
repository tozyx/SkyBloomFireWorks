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

    @Override public void close() {
        pool.close();
    }
}
