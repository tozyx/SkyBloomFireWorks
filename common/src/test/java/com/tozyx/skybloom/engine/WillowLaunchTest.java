package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WillowLaunchTest {
    @Test void liftAndBreak() {
        var rocket = new WillowLaunch(42L);
        float[] head = { -Float.MAX_VALUE };
        int[] draws = { 0 };
        int breaks = 0;
        for (int tick = 0; tick < 210; tick++) {
            draws[0] = 0;
            float previous = head[0];
            rocket.emit(0, (x,y,z,u,v,w,r,c,e) -> {
                if (draws[0]++ == 0) head[0] = y;
                assertTrue(e >= 0 && e <= 1 && r > 0);
            });
            if (tick == 0) assertEquals(-WillowLaunch.HEIGHT, head[0]);
            if (tick <= WillowLaunch.FLIGHT) assertTrue(head[0] > previous);
            if (rocket.breakingNow()) {
                assertEquals(48, tick);
                assertEquals(0f, head[0]);
                breaks++;
            }
            assertTrue(draws[0] <= rocket.capacity());
            rocket.tick(null);
        }
        assertEquals(1, breaks);
        assertFalse(rocket.alive());
        assertEquals(0, draws[0]);
    }
}
