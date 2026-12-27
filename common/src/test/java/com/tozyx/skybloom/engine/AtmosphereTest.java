package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtmosphereTest {
    @Test void smokeAndFlashFollowFlight() {
        var shell = new WillowLaunch(42);
        int[] count = {0};
        Effect.Sink smoke = (x,y,z,u,v,w,r,c,e) -> {
            assertTrue(Float.isFinite(x+y+z));
            assertTrue(r > 0 && e > 0 && e <= 1);
            assertEquals(x,u);
            assertEquals(y,v);
            assertEquals(z,w);
            count[0]++;
        };
        float previous = 1;
        for (int i = 0; i <= 205; i++) {
            float flash = shell.flash(0);
            if (i < 48 || i >= 64) assertEquals(0, flash);
            if (i == 48) assertEquals(1, flash);
            if (i >= 48) {
                assertTrue(flash <= previous);
                previous = flash;
            }
            count[0] = 0;
            shell.emitSmoke(.5f, smoke);
            assertTrue(count[0] <= shell.smokeCapacity());
            if (i == 23 || i == 155) assertTrue(count[0] > 0);
            if (i == 55) assertTrue(count[0] >= 144);
            if (i >= 204) assertEquals(0, count[0]);
            shell.tick(null);
        }
    }
}
