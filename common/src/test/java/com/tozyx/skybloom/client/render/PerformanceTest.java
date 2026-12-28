package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.client.config.PerformanceConfig;
import com.tozyx.skybloom.engine.*;
import java.nio.FloatBuffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PerformanceTest {
    private static void feed(AdaptiveQuality q,int frames,int ms) {
        for (int i=0; i<frames; i++) q.sample(ms*1_000_000L,60,true);
    }

    @Test void sustainedPressureRecoveryAndReset() {
        var q = new AdaptiveQuality();
        feed(q,1,100);
        feed(q,30,10);
        feed(q,1,2459);
        assertEquals(0,q.level());
        feed(q,16,25);
        assertEquals(1,q.level());
        feed(q,48,25);
        assertEquals(3,q.level());
        feed(q,80,10);
        assertEquals(3,q.level());
        feed(q,40,10);
        assertEquals(2,q.level());
        feed(q,240,10);
        assertEquals(0,q.level());
        feed(q,16,25);
        q.sample(0,60,false);
        assertEquals(0,q.level());
    }

    record Shell(Effect effect, double x, double y, double z) implements EffectBatch.Entry {}

    @Test void budgetChangesProtectLiveShells() {
        var batch = new EffectBatch<Shell>();
        batch.limits(128,1048576);
        for (int i=0;i<128;i++) assertTrue(batch.add(new Shell(new Burst(1,i),i,0,0)));
        assertFalse(batch.add(new Shell(new Burst(1,50),1,0,0)));
        batch.limits(16,131072);
        assertEquals(128,batch.entries().size());
        assertFalse(batch.add(new Shell(new Burst(1,0),0,0,0)));
        batch.clear();
        assertTrue(batch.add(new Shell(new Burst(131072,42),0,0,0)));
        assertFalse(batch.add(new Shell(new Burst(1,42),0,0,0)));
        assertThrows(IllegalArgumentException.class,()->batch.limits(129,1048576));
    }

    @Test void detailControlsBothParallelAndSerialAndRecoversExactly() {
        var batch = new EffectBatch<Shell>();
        for (int i=0;i<4;i++) batch.add(new Shell(new WillowLaunch(23+i),i*10,8,-80));
        for (int i=0;i<93;i++) batch.tick(null);
        var config = new PerformanceConfig();
        var frame = new SparkFrame();
        var full = FloatBuffer.allocate((batch.capacity()+batch.smokeCapacity())*9);
        var adjusted = FloatBuffer.allocate(full.capacity());
        try (var workers = new ParticleWorkers(3)) {
            batch.camera(0,0,0);
            frame.build(batch,.5f,full,true,false,workers);
            int prior = frame.sparks;
            int clouds = frame.smoke;
            for (int i=1;i<=3;i++) {
                batch.detail(config.detail(i));
                batch.camera(0,0,0);
                frame.build(batch,.5f,adjusted,true,false,workers);
                assertTrue(frame.parallel);
                assertTrue(frame.sparks<prior && frame.sparks>0);
                assertTrue(frame.smoke<clouds);
                prior = frame.sparks;
                clouds = frame.smoke;
            }
            batch.detail(new Effect.Detail(0,0,3));
            batch.camera(0,0,0);
            frame.build(batch,.5f,adjusted,true,false,null);
            assertEquals(0,frame.smoke);
            assertTrue(frame.sparks>0);
            batch.detail(Effect.Detail.FULL);
            batch.camera(0,0,0);
            frame.build(batch,.5f,adjusted,true,false,workers);
            assertEquals(-1,full.mismatch(adjusted));
        }
    }

    @Test void warmupCanRunWithoutGLAndYieldsToRealLaunches() {
        try (var pool = new ParticleWorkers(3)) {
            var warm = new RenderWarmup(PerformanceConfig.Warmup.LIGHT);
            for (int i=0; i<8; i++) {
                warm.startBatch(pool);
                while (warm.busy()) java.util.concurrent.locks.LockSupport.parkNanos(1000000);
            }
            assertEquals("ready",warm.state());
            warm.close();
            var early = new RenderWarmup(PerformanceConfig.Warmup.SMART);
            early.cancel();
            early.startBatch(pool);
            assertEquals("skipped",early.state());
            assertFalse(early.busy());
        }
    }
}
