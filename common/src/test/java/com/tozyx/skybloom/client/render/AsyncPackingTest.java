package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.*;

class AsyncPackingTest {
    private record Source(Effect effect, AsyncPacking.Replay replay, int age) implements AsyncPacking.Source {
        public double x() { return 0; }
        public double y() { return 0; }
        public double z() { return 0; }
    }

    private static final class Buffers implements AsyncPacking.Buffers {
        int requests, published, discarded;
        @Override public FloatBuffer acquirePending(int size, boolean mapped) {
            requests++;
            return FloatBuffer.allocate(size);
        }
        @Override public void publishPending() { published++; }
        @Override public void discardPending() { discarded++; }
    }

    private static final class SlowEffect implements Effect {
        final CountDownLatch entered = new CountDownLatch(1), resume = new CountDownLatch(1);
        int calls;
        public int capacity() { return 1; }
        public boolean alive() { return true; }
        public void tick(ParticleWorkers workers) {}
        public void emit(float partial, Sink sink) {
            if (++calls == 2) {
                entered.countDown();
                try {
                    if (!resume.await(3,TimeUnit.SECONDS)) throw new AssertionError("Renderer blocked on producer");
                } catch (InterruptedException ex) { throw new AssertionError(ex); }
            }
            sink.point(0,0,0,1,0xffffff,1);
        }
    }

    @Test @Timeout(8) void busyFrameIsReusedAndStaleWritesAreNotPublished() throws Exception {
        var batch = new EffectBatch<Source>();
        var slow = new SlowEffect();
        batch.add(new Source(new SlowEffect(),new AsyncPacking.Replay(() -> slow,0,0,0),0));
        var buffers = new Buffers();
        try (var pipe = new AsyncPacking()) {
            assertNull(pipe.poll(batch,0,1,0,0,false,null,buffers,false));
            SparkFrame shown;
            do {
                LockSupport.parkNanos(100_000);
                shown=pipe.poll(batch,0,1,0,0,false,null,buffers,false);
            } while (shown==null);
            try {
                assertTrue(slow.entered.await(2,TimeUnit.SECONDS));
                assertSame(shown,pipe.poll(batch,0,3,0,0,false,null,buffers,false));
                assertEquals(-2f,pipe.correct(new org.joml.Matrix4f()).m30());
                assertEquals("reuse",pipe.state);
                assertEquals(2,buffers.requests);
                pipe.invalidate();
                assertNull(pipe.poll(batch,0,3,0,0,true,null,buffers,false));
            } finally { slow.resume.countDown(); }
            while (buffers.discarded==0) {
                LockSupport.parkNanos(100_000);
                assertNull(pipe.poll(batch,0,3,0,0,true,null,buffers,false));
            }
            assertEquals(1,buffers.published);
            assertEquals(3,buffers.requests);
        }
    }

    @Test void overlapIsPredictedBeforePeakAndCannotForceLevelThree() {
        var forecast = new LoadForecast();
        var shell = new WillowLaunch(42);
        var entries = java.util.Collections.nCopies(60,new Source(shell,null,0));
        forecast.refresh(entries);
        assertEquals(0,forecast.level(101,true));
        for (int t=0;t<shell.flight()+30;t++) shell.tick(null);
        forecast.refresh(entries);
        assertEquals(8,forecast.ahead);
        assertEquals(2,forecast.level(101,true));
        assertEquals(0,forecast.level(30,true));
        var adaptive = new AdaptiveQuality();
        adaptive.anticipate(2);
        adaptive.anticipate(0);
        assertEquals(2,adaptive.level());
        for (int i=0;i<120;i++) adaptive.sample(10_000_000,60,true);
        assertEquals(0,adaptive.level());
        forecast.refresh(List.of());
        assertEquals(0,forecast.peak);
    }
}
