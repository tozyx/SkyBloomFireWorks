package com.tozyx.skybloom.client.render;

import static org.lwjgl.opengl.GL33C.*;

/** Draw into the scene color using terrain depth captured before clouds. Never replace world depth. */
final class CloudDepth {
    private int texture, framebuffer, width, height, source;
    private boolean captured;

    void reset() { captured = false; }

    void capture(int main,int w,int h) {
        if (main<=0 || w<=0 || h<=0 || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=main ||
            glGetInteger(GL_SAMPLES)>1) return;
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
        try {
            glBindFramebuffer(GL_READ_FRAMEBUFFER,main);
            if (texture==0) texture=glGenTextures();
            glBindTexture(GL_TEXTURE_2D,texture);
            if (width!=w || height!=h) {
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
                glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT32F,w,h,0,GL_DEPTH_COMPONENT,GL_FLOAT,0L);
                width=w;
                height=h;
            }
            glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,w,h);
            source=main;
            captured=true;
        } finally {
            glBindTexture(GL_TEXTURE_2D,bound);
            glBindFramebuffer(GL_READ_FRAMEBUFFER,read);
        }
    }

    boolean draw(int main,int color,int w,int h,Runnable draw) {
        if (!captured || source!=main || color<=0 || w!=width || h!=height ||
            glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=main) return false;
        captured=false;
        if (framebuffer==0) framebuffer=glGenFramebuffers();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,framebuffer);
        try {
            attach(GL_COLOR_ATTACHMENT0,color);
            attach(GL_DEPTH_ATTACHMENT,texture);
            if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE) return false;
            draw.run();
            return true;
        } finally {
            attach(GL_COLOR_ATTACHMENT0,0);
            attach(GL_DEPTH_ATTACHMENT,0);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,main);
        }
    }

    private static void attach(int target,int id) {
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,target,GL_TEXTURE_2D,id,0);
    }

    void close() {
        if (framebuffer!=0) glDeleteFramebuffers(framebuffer);
        if (texture!=0) glDeleteTextures(texture);
        framebuffer=texture=width=height=0;
        reset();
    }
}
