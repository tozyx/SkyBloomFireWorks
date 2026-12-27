package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class BurstTest {
    private List<Float> snapshot(Burst burst, float t) {
        var data = new ArrayList<Float>();
        burst.sample(t, (x, y, z, brightness) -> data.addAll(List.of(x, y, z, brightness)));
        return data;
    }

    @Test void replayAndInterpolation() {
        var first = new Burst(32, 123);
        var second = new Burst(32, 123);
        var next = snapshot(first, 1);
        assertEquals(128, next.size());
        assertEquals(next, snapshot(second, 1));
        first.tick();
        assertEquals(next, snapshot(first, 0));
    }

    @Test void parallelMatchesSerialWithUnevenRanges() {
        var serial = new Burst(16387, 912);
        var parallel = new Burst(16387, 912);
        try (var workers = new ParticleWorkers(3)) {
            for (int tick = 0; tick < Burst.LIFETIME; tick++) {
                serial.tick();
                parallel.tick(workers);
                assertEquals(snapshot(serial, 0.45f), snapshot(parallel, 0.45f));
            }
        }
    }

    @Test void expires() {
        var burst = new Burst(1, 42);
        for (int i = 0; i < Burst.LIFETIME; i++) burst.tick();
        assertFalse(burst.alive());
        assertTrue(snapshot(burst, 0).isEmpty());
    }

    @Test void rejectsInvalidSizes() {
        assertThrows(IllegalArgumentException.class, () -> new Burst(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Burst(Burst.MAX_SPARKS + 1, 0));
    }
}


