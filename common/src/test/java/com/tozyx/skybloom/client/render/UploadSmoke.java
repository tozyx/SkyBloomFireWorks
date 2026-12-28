package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;
import org.joml.Matrix4f;

import static org.lwjgl.opengl.GL33C.*;

/** Run after the basic GL checks. Compare identical frames and include GPU drain in the loop average. */
public final class UploadSmoke {
    private record Shell(Effect effect, double x, double y, double z) implements EffectBatch.Entry {}

    public static void verify() {
        boolean mapped = GlInstanceStream.supported();
        try (var pool = new ParticleWorkers(Math.clamp(Runtime.getRuntime().availableProcessors()-1,1,6));
             var legacy = new SparkRenderer(false); var current = new SparkRenderer(true)) {
            legacy.workers = current.workers = pool;
            var batch = new EffectBatch<Shell>();
            for (int n : new int[]{16,30}) {
                for (int i=batch.entries().size(); i<n; i++) {
                    var effect = new WillowLaunch(7000+i);
                    for (int t=0; t<93; t++) effect.tick(null);
                    double a = Math.toRadians(-36+72.0*(i%16)/15);
                    batch.add(new Shell(effect,88*Math.sin(a),5,-88*Math.cos(a)));
                }
                // Alternate the order so that a cold JVM is not always charged to the same path.
                if (n==30) run(current,batch,mapped);
                var reference = run(legacy,batch,false);
                var result = run(current,batch,mapped);
                if (n==16 && !result.equals(run(legacy,batch,false)))
                    throw new AssertionError("Repeated streaming pixels differ");
                if (!reference.equals(result)) throw new AssertionError("Streaming and mapped pixels differ");
            }
        }
    }

    private static ByteBuffer run(SparkRenderer gpu, EffectBatch<Shell> batch, boolean mapped) {
        var projection = new Matrix4f().perspective(1.45f,1,.1f,500);
        var view = new Matrix4f();
        var mirror = new Matrix4f().translation(0,-8,0).scale(1,-1,1);
        int frames = 40, mappedFrames = 0;
        long[] pack = new long[frames], upload = new long[frames];
        long start = 0;
        for (int i=-15; i<frames; i++) {
            if (i==0) {
                glFinish();
                start = System.nanoTime();
            }
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            batch.camera(0,0,0);
            gpu.drawHdr(batch,(i&15)/16f,view,projection);
            if (gpu.mirror.total != batch.drawn() || batch.clouds()==0)
                throw new AssertionError("Incorrect instance accounting");
            if (gpu.mirror.select(mirror,projection,256)>0) gpu.reflect(mirror,projection);
            if (i>=0) {
                if (!gpu.parallel) throw new AssertionError("Expected parallel generation");
                if ("mapped".equals(gpu.uploadMode())) mappedFrames++;
                pack[i] = gpu.packNanos;
                upload[i] = gpu.uploadNanos;
            }
        }
        glFinish();
        double avg = (System.nanoTime()-start)/1e6/frames;
        Arrays.sort(pack);
        Arrays.sort(upload);
        System.out.printf(Locale.ROOT,
            "%d shells, mapped %d/%d, median pack %.3f ms, upload %.3f ms, loop avg %.3f ms%n",
            batch.entries().size(),mappedFrames,frames,pack[frames/2]/1e6,upload[frames/2]/1e6,avg);
        if (mapped != (mappedFrames>0)) throw new AssertionError("Unexpected upload mode");
        ByteBuffer pixels = ByteBuffer.allocateDirect(256*256*4);
        glReadPixels(0,0,256,256,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
        if (glGetError()!=GL_NO_ERROR) throw new AssertionError("Instance stream GL error");
        for (int i=0; i<pixels.capacity(); i+=4) if (pixels.get(i)!=0) return pixels;
        throw new AssertionError("Empty image");
    }
}
