package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.client.config.EnvironmentConfig;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL32C.*;

/** Short-lived, depth-reconstructed light. Never changes world blocks or the light engine. */
final class FlashRenderer implements AutoCloseable {
    private int program, vao, texture, width, height;

    void prepareProgram() { if (program == 0) init(); }

    private void init() {
        program = glCreateProgram();
        for (int type : new int[]{GL_VERTEX_SHADER, GL_FRAGMENT_SHADER}) {
            int shader = SparkRenderer.compile(type, type == GL_VERTEX_SHADER ? "flash.vert" : "flash.frag");
            glAttachShader(program, shader);
            glDeleteShader(shader);
        }
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
            throw new IllegalStateException(glGetProgramInfoLog(program));
        vao = glGenVertexArrays();
        texture = glGenTextures();
    }

    void draw(Matrix4f view, Matrix4f projection, float x, float y, float z, float cloudY, float intensity, int tint, EnvironmentConfig config, CrackerLights local) {
        int oldProgram = glGetInteger(GL_CURRENT_PROGRAM), oldVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int unit = glGetInteger(GL_ACTIVE_TEXTURE);
        glActiveTexture(GL_TEXTURE0);
        int oldTex = glGetInteger(GL_TEXTURE_BINDING_2D);
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        boolean depth = glIsEnabled(GL_DEPTH_TEST), blend = glIsEnabled(GL_BLEND);
        int src = glGetInteger(GL_BLEND_SRC_RGB), dst = glGetInteger(GL_BLEND_DST_RGB);
        int sa = glGetInteger(GL_BLEND_SRC_ALPHA), da = glGetInteger(GL_BLEND_DST_ALPHA);
        int eq = glGetInteger(GL_BLEND_EQUATION_RGB), ea = glGetInteger(GL_BLEND_EQUATION_ALPHA);
        try (var stack = MemoryStack.stackPush()) {
            if (program == 0) init();
            var vp = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, vp);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, draw);
            glBindTexture(GL_TEXTURE_2D, texture);
            if (width != vp.get(2) || height != vp.get(3)) {
                width = vp.get(2);
                height = vp.get(3);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, width, height, 0, GL_DEPTH_COMPONENT, GL_FLOAT, 0L);
            }
            glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, vp.get(0), vp.get(1), width, height);
            glUseProgram(program);
            CrackerLights.upload(program,local);
            glBindVertexArray(vao);
            var inv = new Matrix4f(projection).mul(view).invert();
            glUniformMatrix4fv(glGetUniformLocation(program,"inverseClip"), false, inv.get(stack.mallocFloat(16)));
            glUniform3f(glGetUniformLocation(program,"source"), x, y, z);
            glUniform1f(glGetUniformLocation(program,"cloudY"), cloudY);
            glUniform1f(glGetUniformLocation(program,"intensity"), intensity);
            glUniform3f(glGetUniformLocation(program,"tint"),((tint>>16)&255)/255f,((tint>>8)&255)/255f,(tint&255)/255f);
            glUniform1f(glGetUniformLocation(program,"groundRadius"), local==null ? config.groundLightRadius() : local.radius());
            glUniform1f(glGetUniformLocation(program,"cloudCos"), local==null ? config.cloudCos() : 1f);
            glUniform1i(glGetUniformLocation(program,"sceneDepth"), 0);
            glDisable(GL_DEPTH_TEST);
            glEnable(GL_BLEND);
            glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_DST_COLOR, GL_ONE, GL_ZERO, GL_ONE);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE, GL_ZERO, GL_ONE);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
            glBindTexture(GL_TEXTURE_2D, oldTex);
            glActiveTexture(unit);
            glUseProgram(oldProgram);
            glBindVertexArray(oldVao);
            glBlendFuncSeparate(src, dst, sa, da);
            glBlendEquationSeparate(eq, ea);
            if (!blend) glDisable(GL_BLEND);
            if (depth) glEnable(GL_DEPTH_TEST);
        }
    }

    @Override public void close() {
        if (program != 0) glDeleteProgram(program);
        if (vao != 0) glDeleteVertexArrays(vao);
        if (texture != 0) glDeleteTextures(texture);
        program = vao = texture = width = height = 0;
    }
}
