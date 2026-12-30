package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.EffectBatch;
import net.minecraft.world.phys.Vec3;
import com.tozyx.skybloom.engine.ParticleWorkers;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL33C.*;

/** OpenGL consumer of a SparkFrame. All GL state and fences stay on the render thread. */
public final class SparkRenderer implements AutoCloseable {
    private int program, vao, view, projection, viewportHeight;
    private final GlInstanceStream stream = new GlInstanceStream();
    private final SparkFrame immediate = new SparkFrame();
    private SparkFrame frame = immediate;
    MirrorRanges mirror = frame.mirror;
    AsyncPacking pipeline;
    private boolean synchronous = Boolean.getBoolean("skybloom.forceSync");

    void invalidate() { if (pipeline!=null) pipeline.invalidate(); }

    public boolean hasReflections() { return mirror.total > 0; }

    public Matrix4f reflectedModel(Matrix4f model) {
        return pipeline==null ? model : pipeline.correct(model);
    }
    ParticleWorkers workers;
    long packNanos, uploadNanos;
    boolean parallel;
    private final boolean allowMapping;

    public SparkRenderer() {
        this(!Boolean.getBoolean("skybloom.forceStream"));
    }

    SparkRenderer(boolean allowMapping) { this.allowMapping = allowMapping; }

    ParticleWorkers.Timing timing() { return packNanos==0 ? null : frame.timing; }
    String uploadMode() { return stream.mode; }
    int drawRanges() { return frame.ranges; }
    int frameSparks() { return frame.sparks; }

    public static int compile(int type, String file) {
        String source;
        try (var stream = SparkRenderer.class.getResourceAsStream("/assets/skybloom/shaders/" + file)) {
            if (stream == null) throw new IllegalStateException("Missing " + file);
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(file, e);
        }
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            String error = glGetShaderInfoLog(shader);
            glDeleteShader(shader);
            throw new IllegalStateException(file + " " + error);
        }
        return shader;
    }

    private static void divisor(int index, int value) {
        if (org.lwjgl.opengl.GL.getCapabilities().OpenGL33) glVertexAttribDivisor(index, value);
        else org.lwjgl.opengl.ARBInstancedArrays.glVertexAttribDivisorARB(index, value);
    }

    void prepareProgram() {
        if (program != 0) return;
        int priorVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        try { initialize(); }
        finally { glBindVertexArray(priorVao); }
    }

    private void initialize() {
        program = glCreateProgram();
        for (int type : new int[]{GL_VERTEX_SHADER, GL_FRAGMENT_SHADER}) {
            int shader = compile(type, type == GL_VERTEX_SHADER ? "spark.vert" : "spark.frag");
            glAttachShader(program, shader);
            glDeleteShader(shader);
        }
        glBindAttribLocation(program, 0, "startSize");
        glBindAttribLocation(program, 1, "endEnergy");
        glBindAttribLocation(program, 2, "packedColor");
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
            throw new IllegalStateException(glGetProgramInfoLog(program));
        view = glGetUniformLocation(program, "view");
        projection = glGetUniformLocation(program, "projection");
        viewportHeight = glGetUniformLocation(program, "viewportHeight");
        vao = glGenVertexArrays();
        glBindVertexArray(vao);
        for (int i=0; i<3; i++) {
            glEnableVertexAttribArray(i);
            divisor(i,1);
        }
    }

    private void bindOffset(long offset) {
        glVertexAttribPointer(0, 4, GL_FLOAT, false, SparkFrame.BYTES, offset);
        glVertexAttribPointer(1, 4, GL_FLOAT, false, SparkFrame.BYTES, offset + 16);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, SparkFrame.BYTES, offset + 32);
    }

    public void draw(Effect burst, float partial, Matrix4f modelView, Matrix4f proj) {
        draw(burst, partial, modelView, proj, true, false);
    }

    public void drawGui(Effect burst, Matrix4f modelView, Matrix4f proj) {
        draw(burst, 0, modelView, proj, false, false);
    }

    // Reuse the current frame's spark instances. Smoke does not emit reflected light.
    public void reflect(Matrix4f model, Matrix4f proj) {
        if (mirror.visible == 0) return;
        int oldVao=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int oldBuffer=glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int previous=glGetInteger(GL_CURRENT_PROGRAM);
        try (var stack=MemoryStack.stackPush()) {
            glUseProgram(program);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER,stream.buffer());
            glUniformMatrix4fv(view,false,model.get(stack.mallocFloat(16)));
            glUniformMatrix4fv(projection,false,proj.get(stack.mallocFloat(16)));
            var viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT,viewport);
            glUniform1f(viewportHeight,Math.max(1,viewport.get(3)));
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_ONE,GL_ONE,GL_ZERO,GL_ONE);
            glDisable(GL_DEPTH_TEST);
            for (int i=0; i<mirror.ranges; i++) {
                bindOffset((long)mirror.start[i]*SparkFrame.BYTES);
                glDrawArraysInstanced(GL_TRIANGLE_STRIP,0,4,mirror.count[i]);
            }
        } finally {
            stream.markRead();
            glBindVertexArray(oldVao);
            glBindBuffer(GL_ARRAY_BUFFER,oldBuffer);
            glUseProgram(previous);
        }
    }

    void drawHdr(Effect burst, float partial, Matrix4f modelView, Matrix4f proj) {
        draw(burst, partial, modelView, proj, true, true);
    }

    private void draw(Effect burst, float partial, Matrix4f modelView, Matrix4f proj, boolean world, boolean hdr) {
        draw(burst,partial,modelView,proj,world,hdr,null,null);
    }

    void drawWorld(EffectBatch<? extends AsyncPacking.Source> batch, float partial, Matrix4f view,
                   Matrix4f proj, boolean hdr, Vec3 eye) {
        draw(batch,partial,view,proj,true,hdr,batch,eye);
    }

    private void draw(Effect burst, float partial, Matrix4f modelView, Matrix4f proj, boolean world, boolean hdr,
                      EffectBatch<? extends AsyncPacking.Source> batch, Vec3 eye) {
        if (!burst.alive()) return;
        // Raw GL calls bypass Minecraft's state cache. Restore the exact incoming bindings.
        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM);
        int oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        boolean blend = glIsEnabled(GL_BLEND), depth = glIsEnabled(GL_DEPTH_TEST);
        boolean write = glGetBoolean(GL_DEPTH_WRITEMASK);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int srcA = glGetInteger(GL_BLEND_SRC_ALPHA), dstA = glGetInteger(GL_BLEND_DST_ALPHA);
        int eq = glGetInteger(GL_BLEND_EQUATION_RGB), eqA = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        try (var stack = MemoryStack.stackPush()) {
            if (program == 0) initialize();
            long acquire = System.nanoTime();
            if (batch!=null && !synchronous) {
                if (pipeline==null) pipeline=new AsyncPacking();
                try {
                    var ready=pipeline.poll(batch,partial,eye.x,eye.y,eye.z,hdr,workers,stream,allowMapping);
                    uploadNanos=pipeline.transfer;
                    packNanos=pipeline.pack;
                    if (ready==null) {
                        frame=immediate;
                        frame.ranges=frame.sparks=frame.smoke=0;
                        mirror=frame.mirror;
                        mirror.clear();
                        parallel=false;
                        return;
                    }
                    frame=ready;
                    modelView=pipeline.correct(modelView);
                    glBindBuffer(GL_ARRAY_BUFFER,stream.buffer());
                } catch (java.util.concurrent.CompletionException ex) {
                    pipeline.close();
                    pipeline=null;
                    stream.discardPending();
                    synchronous=true;
                    System.getLogger("SkyBloomFireWorks").log(System.Logger.Level.WARNING,
                        "Async packing failed; using synchronous packing",ex);
                }
            }
            if (batch==null || synchronous) {
                frame=immediate;
                int required = (burst.capacity()+burst.smokeCapacity()) * SparkFrame.STRIDE;
                var data = stream.acquire(required, world && allowMapping);
                long packStart = System.nanoTime();
                frame.build(burst,partial,data,hdr,stream.mapped(),workers);
                packNanos = System.nanoTime() - packStart;
                long publish = System.nanoTime();
                stream.publish();
                uploadNanos = (packStart-acquire) + (System.nanoTime()-publish);
            } else batch.recordDisplayed(frame.sparks,frame.smoke);
            mirror=frame.mirror;
            parallel=frame.parallel;
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "hdr"), hdr ? 1 : 0);
            glBindVertexArray(vao);
            int smokeCount = frame.smoke;
            var matrix = stack.mallocFloat(16);
            glUniformMatrix4fv(view, false, modelView.get(matrix));
            glUniformMatrix4fv(projection, false, proj.get(matrix));
            var viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            glUniform1f(viewportHeight, Math.max(1, viewport.get(3)));
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
            if (world) glEnable(GL_DEPTH_TEST); else glDisable(GL_DEPTH_TEST);
            glDepthMask(false);
            int smokePass = glGetUniformLocation(program, "smokePass");
            if (smokeCount > 0) {
                bindOffset(0);
                glUniform1i(smokePass, 1);
                glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
                glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, smokeCount);
                glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
            }
            glUniform1i(smokePass, 0);
            for (int i=0; i<frame.ranges; i++) {
                bindOffset((long)frame.first[i]*SparkFrame.BYTES);
                glDrawArraysInstanced(GL_TRIANGLE_STRIP,0,4,frame.count[i]);
            }
        } finally {
            stream.markRead();
            glUseProgram(oldProgram);
            glBindVertexArray(oldVao);
            glBindBuffer(GL_ARRAY_BUFFER, oldBuffer);
            glDepthMask(write);
            if (depth) glEnable(GL_DEPTH_TEST); else glDisable(GL_DEPTH_TEST);
            glBlendFuncSeparate(src, dst, srcA, dstA);
            glBlendEquationSeparate(eq, eqA);
            if (!blend) glDisable(GL_BLEND);
        }
    }

    @Override public void close() {
        if (pipeline!=null) pipeline.close();
        pipeline=null;
        frame=immediate;
        mirror=frame.mirror;
        stream.close();
        if (vao != 0) glDeleteVertexArrays(vao);
        if (program != 0) glDeleteProgram(program);
        vao = program = 0;
    }
}
