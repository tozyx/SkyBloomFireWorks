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

    @Test void measuredThroughputIgnoresSmallFramesAndOutliers() {
        var forecast=new LoadForecast();
        forecast.reset(524288);
        forecast.peak=400_000;
        for (int i=0;i<10;i++) forecast.sample(1000,100_000,true);
        for (int i=0;i<4;i++) forecast.sample(50_000,1_000_000,true);
        assertEquals(0,forecast.level(100));
        forecast.sample(50_000,100_000_000,true);
        assertEquals(50_000_000,forecast.measured,1);
        assertEquals(40_000_000,forecast.targetRate,1);
        assertEquals(1,forecast.level(100));
        assertEquals(2,forecast.level(120));
        forecast.sample(50_000,1_000_000,false);
        assertEquals(0,forecast.level(120));
    }

    @Test void budgetsReserveDifferentHeadroomAtTheSameMeasuredRate() {
        var forecast=new LoadForecast();
        int[] budgets={131072,262144,524288,786432,1048576};
        double[] fractions={.65,.72,.80,.84,.88};
        for (int i=0;i<budgets.length;i++) {
            forecast.reset(budgets[i]);
            assertEquals(0,forecast.targetRate,0);
            for (int j=0;j<5;j++) forecast.sample(100_000,2_000_000,true);
            assertEquals(50_000_000*fractions[i],forecast.targetRate,1);
        }
    }

    @Test void presetDetailChangesEstimatedWillowDemand() {
        var shell=new WillowLaunch(42);
        for (int t=0;t<shell.flight()+30;t++) shell.tick(null);
        int high=shell.forecast(8,Effect.Detail.FULL);
        int medium=shell.forecast(8,new Effect.Detail(75,75,1));
        int low=shell.forecast(8,new Effect.Detail(50,50,2));
        assertTrue(high>medium && medium>low && low>0);
    }

    @Test void overlapIsPredictedBeforePeakAndCannotForceLevelThree() {
        var forecast = new LoadForecast();
        forecast.reset(524288);
        for (int i=0;i<5;i++) forecast.sample(80_000,1_000_000,true);
        var shell = new WillowLaunch(42);
        var entries = java.util.Collections.nCopies(60,new Source(shell,null,0));
        forecast.refresh(entries,Effect.Detail.FULL);
        assertEquals(0,forecast.level(101));
        for (int t=0;t<shell.flight()+30;t++) shell.tick(null);
        forecast.refresh(entries,Effect.Detail.FULL);
        assertEquals(8,forecast.ahead);
        assertEquals(2,forecast.level(101));
        assertEquals(0,forecast.level(30));
        var adaptive = new AdaptiveQuality();
        adaptive.anticipate(2);
        adaptive.anticipate(0);
        assertEquals(2,adaptive.level());
        for (int i=0;i<120;i++) adaptive.sample(10_000_000,60,true);
        assertEquals(0,adaptive.level());
        forecast.refresh(List.of(),Effect.Detail.FULL);
        assertEquals(0,forecast.peak);
    }
}
