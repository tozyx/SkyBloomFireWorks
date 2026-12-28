package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.EffectBatch;
import java.nio.ByteBuffer;
import org.joml.Matrix4f;

import static org.lwjgl.opengl.GL33C.*;

/** Left half contains terrain, right half has sky. Then an opaque cloud covers both. */
public final class CloudSmoke {
    public static void verify(SparkRenderer gpu,EffectBatch<?> batch,Matrix4f projection) {
        var capture = new CloudDepth();
        int fbo = glGenFramebuffers(), color = glGenTextures(), depth = glGenRenderbuffers();
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING), draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        try {
            glBindFramebuffer(GL_FRAMEBUFFER,fbo);
            glBindTexture(GL_TEXTURE_2D,color);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,256,256,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color,0);
            glBindRenderbuffer(GL_RENDERBUFFER,depth);
            glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,256,256);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,depth);
            glDepthMask(true);
            glClearDepth(1);
            glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
            glEnable(GL_SCISSOR_TEST);
            glScissor(0,0,128,256);
            glClearDepth(.1);
            glClear(GL_DEPTH_BUFFER_BIT);
            glDisable(GL_SCISSOR_TEST);
            capture.capture(fbo,256,256);
            glClearDepth(.2);
            glClear(GL_DEPTH_BUFFER_BIT);
            if (!capture.draw(fbo,color,256,256,()->gpu.draw(batch,.5f,new Matrix4f(),projection)))
                throw new AssertionError("Cloud capture unavailable");
            var pixels = ByteBuffer.allocateDirect(256*256*4);
            glReadPixels(0,0,256,256,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
            int lit=0;
            for (int i=0;i<65536;i++) {
                if ((pixels.getInt(i*4) & 0xffffff00)==0) continue;
                if (i%256<128) throw new AssertionError("Terrain leaked");
                lit++;
            }
            float[] value=new float[1];
            glReadPixels(200,128,1,1,GL_DEPTH_COMPONENT,GL_FLOAT,value);
            if (lit==0 || Math.abs(value[0]-.2)>.001 || glGetError()!=GL_NO_ERROR)
                throw new AssertionError("Incorrect cloud composition");
            System.out.println("Cloud pass: "+lit+" visible pixels, terrain occluded, world depth preserved");
        } finally {
            glClearDepth(1);
            capture.close();
            glBindFramebuffer(GL_READ_FRAMEBUFFER,read);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);
            glDeleteTextures(color);
            glDeleteRenderbuffers(depth);
            glDeleteFramebuffers(fbo);
        }
    }
}
