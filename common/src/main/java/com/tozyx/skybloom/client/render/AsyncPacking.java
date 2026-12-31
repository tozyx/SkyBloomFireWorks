package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.WillowLaunch;
import com.tozyx.skybloom.engine.EffectBatch;
import com.tozyx.skybloom.engine.ParticleWorkers;
import java.nio.FloatBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.joml.Matrix4f;

/** One producer, one displayed buffer. No access to the live simulation from a worker. */
final class AsyncPacking implements AutoCloseable {
    interface Source extends EffectBatch.Entry {
        Replay replay();
        int age();
    }

    // Owned by the producer. A skipped rendering frame never skips a simulation tick.
    static final class Replay implements EffectBatch.Entry {
        private final Supplier<Effect> factory;
        private double x,y,z;
        private volatile WillowLaunch.Impact pending;

        void correct(WillowLaunch.Impact impact) { pending=impact; }
        private Effect effect;
        private int age;

        Replay(Supplier<Effect> factory, double x, double y, double z) {
            this.factory=factory;
            this.x=x; this.y=y; this.z=z;
        }

        void advance(int to) {
            if (effect==null) effect=factory.get();
            // Only the producer ever changes replay coordinates or particle state.
            var hit=pending;
            if (hit!=null) {
                ((WillowLaunch)effect).impact(hit);
                x-=hit.x(); y-=hit.y(); z-=hit.z();
                pending=null;
            }
            while (age<to) {
                effect.tick(null);
                age++;
            }
        }
        public Effect effect() { return effect; }
        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
    }

    private static final class Page {
        final SparkFrame frame = new SparkFrame();
        double x,y,z;
        long time, sequence, generation, build, simulation, queued;
        boolean hdr;
        Effect.Detail detail;
    }

    interface Buffers {
        default int slotCount() { return 0; }
        // Null means no writable slot. No pending page is reserved in that case.
        FloatBuffer acquirePending(int required, boolean mapping);
        void publishPending();
        void discardPending();
    }

    private static final long MAX_AGE = 500_000_000L;
    private final Replay[] sources = new Replay[EffectBatch.SHELL_LIMIT];
    private final int[] ages = new int[sources.length];
    private final EffectBatch<Replay> snapshot = new EffectBatch<>();
    private final ExecutorService producer = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("SkyBloomFireWorks frame producer").factory());
    private CompletableFuture<Void> job;
    private Page front = new Page(), back = new Page();
    private long generation=1, sequence;
    private boolean valid;
    long transfer;
    private double dx,dy,dz;
    String state;
    long ageNanos, waitNanos, seq, pack, simulation, queue;
    int consecutive, slots;
    boolean expanded, slotBusy, slotReuse;
    Effect.Detail displayed;

    AsyncPacking() {
        snapshot.limits(EffectBatch.SHELL_LIMIT, EffectBatch.INSTANCE_LIMIT);
    }

    void invalidate() {
        generation++;
        valid=false;
        consecutive=0;
    }

    private void build(Page page, int n, FloatBuffer memory, float partial, ParticleWorkers pool) {
        long start=System.nanoTime();
        page.queued=start-page.time;
        try {
            for (int i=0;i<n;i++) {
                Replay source=sources[i];
                source.advance(ages[i]);
                if (!snapshot.add(source)) throw new IllegalStateException("Replay exceeds admitted budget");
            }
            snapshot.camera(page.x,page.y,page.z);
            snapshot.detail(page.detail);
            long ready=System.nanoTime();
            page.simulation=ready-start;
            page.frame.build(snapshot,partial,memory,page.hdr,true,pool);
            page.build=System.nanoTime()-ready;
        } finally {
            snapshot.clear();
            java.util.Arrays.fill(sources,0,n,null);
        }
    }

    SparkFrame poll(EffectBatch<? extends Source> batch, float partial, double x,double y,double z,
                    boolean hdr, ParticleWorkers pool, Buffers stream, boolean mapping) {
        transfer=pack=simulation=queue=0;
        if (valid && front.hdr!=hdr) invalidate();
        // Do not briefly show the last frame from before a long pause or reload.
        if (valid && System.nanoTime()-front.time>MAX_AGE) invalidate();
        state = valid ? "reuse" : "startup";
        if (job!=null && job.isDone()) {
            var done=job;
            job=null;
            done.join(); // already completed; propagates exceptions and publishes worker writes
            if (back.generation==generation && back.hdr==hdr && System.nanoTime()-back.time<=MAX_AGE) {
                long publish=System.nanoTime();
                stream.publishPending();
                transfer=System.nanoTime()-publish;
                Page old=front; front=back; back=old;
                valid=true;
                state="fresh";
                pack=front.build;
                simulation=front.simulation;
                queue=front.queued;
            } else {
                stream.discardPending();
                state="discard";
            }
        }
        // A missed reservation affects the next display, even when this poll was fresh.
        slotReuse=slotBusy && valid && "reuse".equals(state);
        slotBusy=expanded=false;
        if (job==null) {
            int required=(batch.capacity()+batch.smokeCapacity())*SparkFrame.STRIDE;
            long acquire=System.nanoTime();
            int before=stream.slotCount();
            var memory=stream.acquirePending(required,mapping);
            transfer+=System.nanoTime()-acquire;
            slots=stream.slotCount();
            expanded=slots>before;
            slotBusy=memory==null;
            if (!slotBusy) {
                int n=batch.entries().size();
                for (int i=0;i<n;i++) {
                    Source s=batch.entries().get(i);
                    sources[i]=s.replay();
                    ages[i]=s.age();
                }
                Page page=back;
                page.generation=generation;
                page.sequence=++sequence;
                page.x=x; page.y=y; page.z=z;
                page.hdr=hdr;
                page.detail=batch.detail();
                page.time=System.nanoTime();
                job=CompletableFuture.runAsync(() -> build(page,n,memory,partial,pool),producer);
            }
        }
        long end=System.nanoTime();
        waitNanos=job==null ? 0 : Math.max(0,end-back.time);
        ageNanos=valid ? end-front.time : 0;
        seq=valid ? front.sequence : 0;
        displayed=valid ? front.detail : null;
        consecutive=valid && !"fresh".equals(state) ? consecutive+1 : 0;
        if (!valid) return null;
        dx=front.x-x; dy=front.y-y; dz=front.z-z;
        return front.frame;
    }

    Matrix4f correct(Matrix4f model) {
        return new Matrix4f(model).translate((float)dx,(float)dy,(float)dz);
    }

    // Only teardown may wait: a mapped buffer must outlive every writer.
    @Override public void close() {
        if (job!=null) {
            try { job.join(); }
            catch (CompletionException ex) {
                System.getLogger("SkyBloomFireWorks").log(System.Logger.Level.WARNING,"Frame producer stopped",ex);
            }
        }
        producer.shutdown();
    }
}
