package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.*;
import java.nio.FloatBuffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SparkPackerTest {
    record Shell(Effect effect, double x, double y, double z) implements EffectBatch.Entry {}

    @Test void packedOutputMatchesSerialIncludingTranslationSmokeOffsetAndTrails() {
        var batch = new EffectBatch<Shell>();
        for (int i=0; i<5; i++) {
            var shell = new WillowLaunch(42+i);
            for (int t=0; t<90-i*15; t++) shell.tick(null);
            batch.add(new Shell(shell,29_000_000+i*.3,50,-88));
        }
        var packer = new SparkPacker();
        var mirror = new MirrorRanges();
        var expected = FloatBuffer.allocate(batch.capacity()*9);
        var actual = FloatBuffer.allocate(expected.capacity()+18);
        try (var pool = new ParticleWorkers(3)) {
            for (float partial : new float[]{0,.5f,.999f}) {
                batch.camera(29_000_000.25,5,-10);
                expected.clear();
                batch.emit(partial, (x,y,z,ex,ey,ez,r,c,e) ->
                    expected.put(x).put(y).put(z).put(r).put(ex).put(ey).put(ez).put(e).put(c));
                expected.flip();
                for (boolean hdr : new boolean[]{true,false}) {
                    actual.clear().position(18);
                    mirror.clear();
                    packer.pack(batch,partial,actual,hdr ? mirror : null,pool,null);
                    actual.flip().position(18);
                    assertEquals(-1,expected.mismatch(actual));
                    assertEquals(expected.remaining()/9,batch.drawn());
                    if (hdr) {
                        assertEquals(batch.drawn(),mirror.total);
                        var proj = new org.joml.Matrix4f().perspective(2,1,.1f,500);
                        assertEquals(batch.drawn(),mirror.select(new org.joml.Matrix4f(),proj,720));
                        assertEquals(2,mirror.start[0]);
                    }
                }
            }
        }
    }
}
