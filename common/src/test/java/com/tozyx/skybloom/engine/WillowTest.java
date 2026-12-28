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

    @Test void switchingDetailKeepsFadingAnchorsAndLastEndpoint() {
        var willow = new Willow(42, Palette.GOLD);
        record Segment(float x,float y,float z,float u,float v,float w) {}
        class Lines implements Effect.Sink {
            final java.util.List<Segment> segments = new java.util.ArrayList<>();
            int step;
            @Override public Effect.Detail detail() { return new Effect.Detail(0,0,step); }
            @Override public void draw(float x,float y,float z,float u,float v,float w,
                                       float radius,int rgb,float energy) {
                if (x!=u || y!=v || z!=w) segments.add(new Segment(x,y,z,u,v,w));
            }
        }
        var sink = new Lines();
        for (int age : new int[]{7, 45, 77, 101, 132}) {
            sink.step = 1;
            sink.segments.clear();
            willow.sampleAt(age+.5f,sink);
            var full = java.util.List.copyOf(sink.segments);
            for (int step : new int[]{2,3,1}) {
                sink.step = step;
                sink.segments.clear();
                willow.sampleAt(age+.5f,sink);
                var random = new java.util.Random(42);
                int offset = 0, drawn = 0;
                int last = Math.min(age,38);
                for (int i=0; i<216; i++) {
                    float life = Willow.branch(random,i).life();
                    int anchor = offset;
                    for (int j=0; j<=last; j++) {
                        if (age-j >= life) continue;
                        Segment end = full.get(offset++);
                        if (j!=last && j%step!=0) continue;
                        Segment start = full.get(anchor);
                        assertEquals(new Segment(start.x(),start.y(),start.z(),end.u(),end.v(),end.w()),
                            sink.segments.get(drawn++));
                        anchor = offset;
                    }
                }
                assertEquals(full.size(),offset);
                assertEquals(sink.segments.size(),drawn);
            }
        }
    }

}
