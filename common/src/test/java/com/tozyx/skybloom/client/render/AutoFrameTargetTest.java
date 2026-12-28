package com.tozyx.skybloom.client.render;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AutoFrameTargetTest {
    private final AutoFrameTarget target = new AutoFrameTarget();
    private long now;

    private void frames(int count, int fps, int cap, int shader, boolean idle) {
        for (int i=0; i<count; i++) {
            now += 1_000_000_000L / fps;
            target.sample(now, idle, cap, false, shader, 1920, 1080);
        }
    }

    @Test void lowerOfCapAndMeasuredRateWithHeadroom() {
        frames(500, 118, 144, 2, true);
        assertEquals(100, target.fps());
        frames(500, 118, 60, 2, true);
        assertEquals(51, target.fps());
        frames(800, 180, 0, 2, true);
        assertEquals(153, target.fps());
    }

    @Test void noFeedbackDuringFireworksOrMenus() {
        frames(500, 120, 0, 0, true);
        frames(300, 30, 0, 0, false);
        assertEquals(102, target.fps());
        frames(1, 30, 0, 2, false);
        assertEquals(60, target.fps());
        frames(400, 90, 0, 2, true);
        assertEquals(77, target.fps());
    }

    @Test void pauseAndLongFrameBreakPartialWindows() {
        frames(260, 100, 0, 0, true);
        target.interrupt();
        frames(140, 100, 0, 0, true);
        now += 500_000_000L;
        frames(120, 100, 0, 0, true);
        assertEquals(60, target.fps());
    }
}
