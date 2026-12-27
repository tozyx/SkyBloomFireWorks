package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WillowTest {
    @Test void paletteClampsAndInterpolates() {
        var palette = new Palette(0xff0000, 0x00ff00);
        assertEquals(0xff0000, palette.at(-1));
        assertEquals(0x808000, palette.at(.5f));
        assertEquals(0x00ff00, palette.at(2));
    }

    @Test void historyWrapsAndExpires() {
        var effect = new Willow(42, Palette.GOLD);
        int[] counts = new int[2];
        Effect.Sink sink = (x,y,z,u,v,w,r,color,e) -> {
            assertTrue(Float.isFinite(x+y+z+u+v+w));
            assertTrue(r > 0 && e >= 0 && e <= 1);
            if (x == u && y == v && z == w) counts[0]++;
            else {
                counts[1]++;
                assertTrue(Math.abs(y-v) < 4 && Math.abs(x-u) < 4 && Math.abs(z-w) < 4);
            }
        };
        for (int i = 0; i < 160; i++) {
            counts[0] = counts[1] = 0;
            effect.emit(.5f, sink);
            assertTrue(counts[0] + counts[1] <= effect.capacity());
            if (i == 49) assertTrue(counts[0] > 200 && counts[1] > 1000);
            effect.tick(null);
        }
        assertFalse(effect.alive());
        assertEquals(0, counts[0] + counts[1]);
    }
}
