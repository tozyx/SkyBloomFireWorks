package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.EffectBatch;
import com.tozyx.skybloom.engine.WillowLaunch;
import java.util.Arrays;
import java.util.List;

/** One 400 ms feedback window of lookahead. Estimates never change admission or physics. */
final class LoadForecast {
    private final int[] counts=new int[9];
    int peak, ahead;

    void refresh(List<? extends EffectBatch.Entry> entries, Effect.Detail detail) {
        Arrays.fill(counts,0);
        for (int i=0;i<entries.size();i++) {
            var effect=entries.get(i).effect();
            for (int t=0;t<counts.length;t++) {
                counts[t]+=effect instanceof WillowLaunch launch ? launch.forecast(t,detail) : effect.capacity();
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

    // Producer throughput, not game FPS. A median rejects one-off warmup and GC stalls.
    private final double[] rates=new double[9], sorted=new double[rates.length];
    private int samples, next;
    private double utilization;
    private boolean async;
    double measured, targetRate;

    void reset(int budget) {
        samples=next=0;
        measured=targetRate=0;
        // Custom presets use the actual instance budget, including the 786432 option.
        utilization = switch (budget) {
            case 131072 -> .65;
            case 262144 -> .72;
            case 524288 -> .80;
            case 786432 -> .84;
            default -> .88;
        };
    }

    void sample(int instances,long nanos,boolean asynchronous) {
        if (samples>0 && async!=asynchronous) {
            samples=next=0;
            measured=targetRate=0;
        }
        async=asynchronous;
        // Small jobs are dominated by dispatch costs and often run serially.
        if (instances<8192 || nanos<50_000 || nanos>150_000_000) return;
        rates[next]=instances*1e9/nanos;
        next=(next+1)%rates.length;
        samples=Math.min(samples+1,rates.length);
        if (samples<5) return;
        System.arraycopy(rates,0,sorted,0,samples);
        Arrays.sort(sorted,0,samples);
        double median=sorted[samples/2];
        measured=measured==0 ? median : measured+.15*(median-measured);
        targetRate=measured*utilization;
    }

    int level(int targetFps) {
        if (measured==0) return 0;
        double demand=(double)peak*targetFps;
        // GPU cost (including reflections) is handled by real frame-time feedback.
        return demand>=targetRate+.12*measured ? 2 : demand>=targetRate ? 1 : 0;
    }
}
