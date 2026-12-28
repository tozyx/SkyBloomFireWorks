package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.client.config.PerformanceConfig;
import com.tozyx.skybloom.engine.Burst;
import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.EffectBatch;
import com.tozyx.skybloom.engine.ParticleWorkers;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.joml.Matrix4f;

import static org.lwjgl.opengl.GL33C.*;

/** Exercised by :common:gpuSmoke in a real context. */
public final class MirrorSmoke {
    public static void verify(SparkRenderer gpu, EffectBatch<?> batch, Matrix4f projection) throws Exception {
        record Shell(Effect effect,double x,double y,double z) implements EffectBatch.Entry {}
        var large = new EffectBatch<Shell>();
        large.add(new Shell(new Burst(16384,31),0,0,-32));
        large.add(new Shell(new Burst(16384,57),100,0,-32));
        try (var pool = new ParticleWorkers(2)) {
            gpu.workers = pool;
            for (int frame=0; frame<2; frame++) {
                large.camera(0,0,0);
                gpu.drawHdr(large, .5f, new Matrix4f(), projection);
            }
            if (!gpu.parallel || gpu.mirror.select(new Matrix4f().scale(1,-1,1),projection,256)!=16384)
                throw new AssertionError("Parallel mirror packing");
            gpu.workers = null;
        }
        int program = glCreateProgram();
        for (int type : new int[]{GL_VERTEX_SHADER,GL_FRAGMENT_SHADER}) {
            int shader = SparkRenderer.compile(type, type == GL_VERTEX_SHADER ? "flash.vert" : "environment.frag");
            glAttachShader(program,shader);
            glDeleteShader(shader);
        }
        glLinkProgram(program);
        if (glGetProgrami(program,GL_LINK_STATUS)==0) throw new AssertionError(glGetProgramInfoLog(program));
        glDeleteProgram(program);
        int bits = glGetQueryi(GL_TIMESTAMP, GL_QUERY_COUNTER_BITS);
        Path output = Files.createTempDirectory(Path.of("build"), "mirror-check-");
        try (var log = new FrameLog(output)) {
            log.begin(0);
            System.out.println("GL timestamp bits: " + bits);
            log.begin(2);
            log.quality(90,1,new PerformanceConfig().detail(1),2,"ready");
            log.workers(new ParticleWorkers.Timing(new long[]{1000000,2000000},2100000));
            log.stamp(FrameLog.MAIN);
            gpu.drawHdr(batch, .5f, new Matrix4f(), projection);
            log.stamp(FrameLog.MAIN+1);
            var model = new Matrix4f().translation(18,0,0).scale(1,-1,1);
            int n = gpu.mirror.select(model, projection, 256);
            if (n != 512 || gpu.mirror.total != 1024) throw new AssertionError("Expected half visible: "+n);
            log.mirror(gpu.mirror.total,n);
            log.drawn("photon",1024,0,100);
            log.packing(gpu.packNanos, gpu.uploadNanos, gpu.parallel, gpu.uploadMode(), gpu.drawRanges());
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            log.stamp(FrameLog.MIRROR);
            gpu.reflect(model,projection);
            log.stamp(FrameLog.MIRROR+1);
            var pixels = ByteBuffer.allocateDirect(256*256*4);
            glReadPixels(0,0,256,256,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
            int lit = 0;
            for (int i=0; i<256*256; i++) if (pixels.get(i*4)!=0) lit++;
            if (lit == 0 || glGetError()!=GL_NO_ERROR) throw new AssertionError("Missing mirror");
            if (gpu.mirror.select(model.translate(0,100,0),projection,256)!=0)
                throw new AssertionError("Offscreen mirror");
            // No swap loop here. Allow outstanding driver queries to retire as in subsequent game frames.
            glFlush();
            for (int i=0; i<8; i++) {
                Thread.sleep(5);
                log.begin(0);
            }
        }
        try (var files = Files.list(output)) {
            var frame = files.filter(f -> f.toString().endsWith("-frames.csv")).findFirst().orElseThrow();
            String row = Files.readAllLines(frame).get(2);
            System.out.println("Mirror timing CSV: "+row);
            String[] cells = row.split(",",-1);
            if (cells.length != Files.readAllLines(frame).getFirst().split(",",-1).length || !cells[31].equals("1.0|2.0") || !cells[23].equals("75") || !cells[18].equals("0") || !cells[8].equals("512") || (bits>0 && (cells[13].isEmpty() || cells[14].isEmpty())))
                throw new AssertionError("Missing GPU samples");
        }
    }
}
