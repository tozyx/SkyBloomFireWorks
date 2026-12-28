package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.*;
import java.nio.FloatBuffer;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SparkFrameTest {
    record Entry(Effect effect,double x,double y,double z) implements EffectBatch.Entry {}

    @Test void directSpansMatchPackedFramesWithSmokeAndExpiredShells() {
        var batch = new EffectBatch<Entry>();
        for (int i=0; i<6; i++) {
            var shell = new WillowLaunch(i);
            for (int t=0; t<(i==2 ? 205 : 90); t++) shell.tick(null);
            batch.add(new Entry(shell, 29000000.125+i*2, 4, -88));
        }
        var frame = new SparkFrame();
        var reference = new SparkFrame();
        var dense = FloatBuffer.allocate((batch.capacity()+batch.smokeCapacity())*SparkFrame.STRIDE);
        var sparse = FloatBuffer.allocate(dense.capacity());
        try (var workers = new ParticleWorkers(3)) {
            for (boolean hdr : new boolean[]{true,false,true}) {
                for (float t : new float[]{0,.25f,.9f}) {
                    batch.camera(29000000,0,0);
                    reference.build(batch,t,dense,hdr,false,null);
                    batch.camera(29000000,0,0);
                    frame.build(batch,t,sparse,hdr,true,workers);
                    assertEquals(reference.smoke,frame.smoke);
                    assertEquals(reference.sparks,frame.sparks);
                    assertTrue(frame.smoke>0);
                    int prefix = frame.smoke*SparkFrame.STRIDE;
                    assertEquals(dense.slice(0,prefix),sparse.slice(0,prefix));
                    int pos = prefix;
                    for (int i=0; i<frame.ranges; i++) {
                        int size = frame.count[i]*SparkFrame.STRIDE;
                        int start = frame.first[i]*SparkFrame.STRIDE;
                        assertEquals(dense.slice(pos,size), sparse.slice(start,size));
                        pos += size;
                    }
                    assertEquals(dense.limit(),pos);
                    if (frame.parallel) assertEquals(5,frame.ranges);
                    if (hdr) {
                        var proj = new Matrix4f().perspective(2,1,.1f,500);
                        assertEquals(frame.sparks,frame.mirror.select(new Matrix4f(),proj,720));
                        assertEquals(frame.ranges,frame.mirror.ranges);
                        for (int i=0; i<frame.ranges; i++) {
                            assertEquals(frame.first[i],frame.mirror.start[i]);
                            assertEquals(frame.count[i],frame.mirror.count[i]);
                        }
                    } else assertEquals(0,frame.mirror.total);
                }
            }
            assertTrue(frame.parallel);
        }
    }

    @Test void adjacentWritesMergeButHolesStayOutOfDraws() {
        var frame = new SparkFrame();
        frame.range(12,10);
        frame.range(22,0);
        frame.range(22,4);
        frame.range(33,5);
        assertEquals(2,frame.ranges);
        assertEquals(14,frame.count[0]);
        assertEquals(33,frame.first[1]);
        assertEquals(19,frame.sparks);
    }
}
