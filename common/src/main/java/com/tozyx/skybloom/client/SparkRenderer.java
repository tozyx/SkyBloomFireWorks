package com.tozyx.skybloom.client;

import com.tozyx.skybloom.engine.Effect;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;

import static org.lwjgl.opengl.GL33C.*;

/** Owned by the render thread. Each instance is a segment or a square, in shell space. */
public final class SparkRenderer implements AutoCloseable, Effect.Sink {
    private int program, vao, vbo, view, projection, viewportHeight;
    private FloatBuffer data;

    static int compile(int type, String file) {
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
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 4, GL_FLOAT, false, 36, 0L);
        divisor(0, 1);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 4, GL_FLOAT, false, 36, 16L);
        divisor(1, 1);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, 36, 32L);
        divisor(2, 1);
    }

    private void bindOffset(long offset) {
        glVertexAttribPointer(0, 4, GL_FLOAT, false, 36, offset);
        glVertexAttribPointer(1, 4, GL_FLOAT, false, 36, offset + 16);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, 36, offset + 32);
    }

    @Override public void tintedSmoke(float x,float y,float z,float size,int rgb,float opacity) {
        // Negative values distinguish authored smoke from auto-lit ash. All 24 bits fit exactly.
        draw(x,y,z,x,y,z,size,-1-rgb,opacity);
    }

    @Override public void draw(float x, float y, float z, float ex, float ey, float ez,
                               float radius, int rgb, float energy) {
        data.put(x).put(y).put(z).put(radius).put(ex).put(ey).put(ez).put(energy).put(rgb);
    }

    public void draw(Effect burst, float partial, Matrix4f modelView, Matrix4f proj) {
        draw(burst, partial, modelView, proj, true, false);
    }

    void drawGui(Effect burst, Matrix4f modelView, Matrix4f proj) {
        draw(burst, 0, modelView, proj, false, false);
    }

    private int firstSpark, sparkCount;

    // Reuse the current frame's spark instances. Smoke does not emit reflected light.
    void reflect(Matrix4f model, Matrix4f proj) {
        if (sparkCount == 0) return;
        int oldVao=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int oldBuffer=glGetInteger(GL_ARRAY_BUFFER_BINDING);
        int previous=glGetInteger(GL_CURRENT_PROGRAM);
        try (var stack=MemoryStack.stackPush()) {
            glUseProgram(program);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER,vbo);
            glUniformMatrix4fv(view,false,model.get(stack.mallocFloat(16)));
            glUniformMatrix4fv(projection,false,proj.get(stack.mallocFloat(16)));
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_ONE,GL_ONE,GL_ZERO,GL_ONE);
            glDisable(GL_DEPTH_TEST);
            bindOffset(firstSpark*36L);
            glDrawArraysInstanced(GL_TRIANGLE_STRIP,0,4,sparkCount);
            bindOffset(0);
        } finally {
            glBindVertexArray(oldVao);
            glBindBuffer(GL_ARRAY_BUFFER,oldBuffer);
            glUseProgram(previous);
        }
    }

    void drawHdr(Effect burst, float partial, Matrix4f modelView, Matrix4f proj) {
        draw(burst, partial, modelView, proj, true, true);
    }

    private void draw(Effect burst, float partial, Matrix4f modelView, Matrix4f proj, boolean world, boolean hdr) {
        if (!burst.alive()) return;
        if (data == null || data.capacity() < (burst.capacity() + burst.smokeCapacity()) * 9) {
            FloatBuffer next = MemoryUtil.memAllocFloat((burst.capacity() + burst.smokeCapacity()) * 9);
            if (data != null) MemoryUtil.memFree(data);
            data = next;
        }
        data.clear();
        burst.emitSmoke(partial, this);
        int smokeCount = data.position() / 9;
        burst.emit(partial, this);
        data.flip();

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
            glUseProgram(program);
            glUniform1i(glGetUniformLocation(program, "hdr"), hdr ? 1 : 0);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, data, GL_STREAM_DRAW);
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
                glUniform1i(smokePass, 1);
                glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
                glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, smokeCount);
                glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
            }
            glUniform1i(smokePass, 0);
            int sparks = data.remaining() / 9 - smokeCount;
            firstSpark = smokeCount;
            sparkCount = sparks;
            if (sparks > 0) {
                bindOffset(smokeCount * 36L);
                glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, sparks);
                if (smokeCount > 0) bindOffset(0);
            }
        } finally {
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
        if (data != null) MemoryUtil.memFree(data);
        data = null;
        if (vao != 0) glDeleteVertexArrays(vao);
        if (vbo != 0) glDeleteBuffers(vbo);
        if (program != 0) glDeleteProgram(program);
        vao = vbo = program = 0;
    }
}
