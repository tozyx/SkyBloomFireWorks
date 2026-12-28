package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;

class EffectBatchTest {
    record Shell(Effect effect, double x, double y, double z) implements EffectBatch.Entry {}

    static class Sample implements Effect {
        int remaining;
        Sample(int ticks) { remaining = ticks; }
        public boolean alive() { return remaining > 0; }
        public void tick(ParticleWorkers workers) { remaining--; }
        public int capacity() { return 1; }
        public int smokeCapacity() { return 1; }
        public void emit(float t, Sink s) { s.draw(0,1,2,3,4,5,1,123,t); }
        public void emitSmoke(float t, Sink s) { s.tintedSmoke(1,0,0,2,456,t); }
    }

    @Test void translatesBothEndpointsAndSmokeAtWorldBorder() {
        var batch = new EffectBatch<Shell>();
        batch.add(new Shell(new Sample(1), 29000000.25, 12, -6));
        batch.add(new Shell(new Sample(2), 28999998.5, 10, -4));
        batch.camera(29000000, 10, -5);
        var rows = new ArrayList<float[]>();
        Effect.Sink sink = (x,y,z,a,b,c,r,color,e) -> rows.add(new float[]{x,y,z,a,b,c,color,e});
        batch.emitSmoke(.5f,sink);
        batch.emit(.5f,sink);
        assertArrayEquals(new float[]{1.25f,2,-1,1.25f,2,-1,456,.5f},rows.get(0));
        assertArrayEquals(new float[]{.25f,3,1,3.25f,6,4,123,.5f},rows.get(2));
        assertArrayEquals(new float[]{-1.5f,1,3,1.5f,4,6,123,.5f},rows.get(3));
        assertEquals(2,batch.drawn());
        assertEquals(2,batch.clouds());
        batch.tick(null);
        assertEquals(1,batch.capacity());
        assertEquals(1,batch.smokeCapacity());
        batch.tick(null);
        assertFalse(batch.alive());
        assertEquals(0,batch.drawn());
    }

    @Test void reservesSmokeAndReleasesCapacityWithoutEvictingLiveShells() {
        var batch = new EffectBatch<Shell>();
        var full = new Shell(new Sample(1) {
            public int capacity() { return EffectBatch.MAX_INSTANCES - 1; }
        },0,0,0);
        assertTrue(batch.add(full));
        assertFalse(batch.add(new Shell(new Sample(2),0,0,0)));
        assertSame(full,batch.entries().getFirst());
        assertEquals(1,batch.rejected());
        batch.tick(null);
        assertTrue(batch.add(new Shell(new Sample(2),0,0,0)));
        batch.clear();
        assertEquals(0,batch.rejected());
        assertEquals(0,batch.smokeCapacity());
        assertFalse(batch.alive());
    }

    @Test void limitsTinyEffectsAndAllowsNewLaunchesAfterExpiry() {
        var batch = new EffectBatch<Shell>();
        for (int i=0; i<EffectBatch.MAX_SHELLS; i++)
            assertTrue(batch.add(new Shell(new Burst(1,42),i,0,0)));
        assertFalse(batch.add(new Shell(new Burst(1,42),0,0,0)));
        for (int i=0; i<56; i++) batch.tick(null);
        assertTrue(batch.add(new Shell(new WillowLaunch(42),0,0,0)));
        assertEquals(1,batch.entries().size());
    }

    @Test void fullSalvoStaysWithinReservationsThroughSmokeTail() {
        var batch = new EffectBatch<Shell>();
        for (int i = 0; i < 16; i++)
            assertTrue(batch.add(new Shell(new WillowLaunch(42+i), i*10, 68, -88)));
        Effect.Sink sink = (x,y,z,a,b,c,r,color,e) -> {};
        int peak = 0;
        for (int tick = 0; tick < 300 && batch.alive(); tick++) {
            batch.camera(0,0,0);
            batch.emitSmoke(.5f, sink);
            assertEquals(0, batch.drawn());
            if (tick == 60) assertTrue(batch.clouds() > 0);
            batch.emit(.5f, sink);
            assertTrue(batch.drawn() <= batch.capacity());
            assertTrue(batch.clouds() <= batch.smokeCapacity());
            peak = Math.max(peak, batch.drawn());
            batch.tick(null);
        }
        assertTrue(peak > 100000);
        assertFalse(batch.alive());
        assertEquals(0, batch.capacity() + batch.smokeCapacity());
    }
}
