package com.tozyx.skybloom.client.render;

/** Hysteresis in wall-clock windows. Single long frames must not force a quality change. */
final class AdaptiveQuality {
    private int level, frames, slow, fast, recoveryWindows;
    private long elapsed;
    int level() { return level; }

    void reset() {
        level = frames = slow = fast = recoveryWindows = 0;
        elapsed = 0;
    }

    // Prediction can raise quality reduction, but never overrides a stronger
    // measured response. Recovery still requires consecutive fast windows.
    void anticipate(int minimum) {
        if (minimum<=level) return;
        level=Math.min(2,minimum);
        frames=slow=fast=recoveryWindows=0;
        elapsed=0;
    }

    void sample(long nanos, int target, boolean active) {
        if (!active) { reset(); return; }
        if (nanos<=0 || nanos>150_000_000L) return;
        double ratio = nanos * target / 1e9;
        frames++;
        elapsed += nanos;
        if (ratio>1.10) slow++;
        if (ratio<.88) fast++;
        if (elapsed<400_000_000L || frames<6) return;
        if (slow*2>frames) level = Math.min(3,level+1);
        if (level>0 && fast*4>=frames*3) {
            if (++recoveryWindows==3) {
                level--;
                recoveryWindows = 0;
            }
        } else recoveryWindows = 0;
        frames = slow = fast = 0;
        elapsed = 0;
    }
}
