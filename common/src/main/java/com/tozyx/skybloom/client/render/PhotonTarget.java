package com.tozyx.skybloom.client.render;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL33C.*;

/** Borrow only Photon 1.4's scene texture. Its other MRT outputs contain fog data. */
final class PhotonTarget {
    private static int framebuffer;
    private static boolean logged;

    static void close() {
        if (framebuffer != 0) glDeleteFramebuffers(framebuffer);
        framebuffer = 0;
    }

    static boolean render(Runnable draw, Runnable environment) {
        int previous = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int output = glGetInteger(GL_DRAW_BUFFER0);
        int program = glGetInteger(GL_CURRENT_PROGRAM);
        if (previous == 0 || output < GL_COLOR_ATTACHMENT0 || output > GL_COLOR_ATTACHMENT31
            || program == 0 || glGetFragDataLocation(program, "fragment_color") != 0) return false;
        var main = Minecraft.getInstance().getMainRenderTarget();
        int depth = main.getDepthTextureId();
        if (depth <= 0 || attachment(output, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) != GL_TEXTURE
            || attachment(output, GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE) != GL_FLOAT) return false;
        int scene = attachment(output, GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        try (var stack = MemoryStack.stackPush()) {
            var viewport = stack.mallocInt(4);
            glGetIntegerv(GL_VIEWPORT, viewport);
            if (viewport.get(0) != 0 || viewport.get(1) != 0 ||
                viewport.get(2) != main.width || viewport.get(3) != main.height) return false;
        }
        if (framebuffer == 0) framebuffer = glGenFramebuffers();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
        try {
            attach(GL_COLOR_ATTACHMENT0, scene);
            attach(GL_DEPTH_ATTACHMENT, depth);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) return false;
            draw.run();
            // Do not sample a depth attachment that is still bound for drawing.
            attach(GL_DEPTH_ATTACHMENT,0);
            environment.run();
            if (!logged && Preview.settings().diagnostics()) {
                LogUtils.getLogger().info("SkyBloomFireWorks HDR active in Photon composite1 before exposure and bloom");
                logged = true;
            }
            return true;
        } finally {
            attach(GL_COLOR_ATTACHMENT0, 0);
            attach(GL_DEPTH_ATTACHMENT, 0);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, previous);
        }
    }

    private static int attachment(int output, int property) {
        return glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, output, property);
    }

    private static void attach(int attachment, int texture) {
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, attachment, GL_TEXTURE_2D, texture, 0);
    }
}
