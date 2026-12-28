package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.EffectBatch;
import com.tozyx.skybloom.engine.WillowLaunch;
import java.util.Arrays;
import java.util.List;

/** One 400 ms feedback window of lookahead. Estimates never change admission or physics. */
final class LoadForecast {
    private final int[] counts=new int[9];
    int peak, ahead;

    void refresh(List<? extends EffectBatch.Entry> entries) {
        Arrays.fill(counts,0);
        for (int i=0;i<entries.size();i++) {
            var effect=entries.get(i).effect();
            for (int t=0;t<counts.length;t++) {
                counts[t]+=effect instanceof WillowLaunch launch ? launch.forecast(t) : effect.capacity();
            }
        }
        peak=ahead=0;
        for (int t=0;t<counts.length;t++) {
            if (counts[t]>peak) {
                peak=counts[t];
                ahead=t;
            }
        }
    }

    int level(int target, boolean reflections) {
        // Initial throughput estimates from the 120 Hz Photon salvo traces.
        // Leave level 3 exclusively to measured frame pressure.
        long demand=(long)peak*target;
        if (reflections) demand+=demand/4;
        return demand>=95_000_000L ? 2 : demand>=70_000_000L ? 1 : 0;
    }
}
