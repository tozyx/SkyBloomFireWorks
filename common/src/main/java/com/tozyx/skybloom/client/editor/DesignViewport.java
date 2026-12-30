package com.tozyx.skybloom.client.editor;

import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.client.render.SparkRenderer;
import com.tozyx.skybloom.engine.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL32C.*;

/** A world-independent viewport using the normal instance renderer on the GUI thread. */
public final class DesignViewport implements Effect, AutoCloseable {
    private final SparkRenderer renderer = new SparkRenderer();
    private WillowLaunch burst;
    private boolean software;
    float time, yaw, pitch, zoom;
    public DesignViewport() { reset(); }
    public void reset() { burst=null; yaw = 0; pitch = -.57f; zoom = 1; }
    public boolean alive() { return true; }
    public int capacity() { return burst.capacity(); }
    public int smokeCapacity() { return burst.smokeCapacity(); }
    public void emitSmoke(float partial,Sink sink) { burst.smokeAt(time,sink); }
    public void tick(ParticleWorkers workers) {}
    public void emit(float partial, Sink sink) {
        burst.sampleAt(time,(x,y,z,u,v,w,r,c,e) -> sink.draw(x,y,z,u,v,w,r*1.32f,c,e));
    }

    public void rotate(double x,double y) {
        yaw+=x*.014f;
        pitch=Math.clamp(pitch+(float)y*.014f,-1.56f,1.56f);
    }
    public void zoom(double delta) { zoom=Math.clamp(zoom*(float)Math.pow(1.12,delta),.3f,4f); }
    public void seek(float ticks) { time=ticks; }

    public void render(GuiGraphics g, WillowLaunch effect, int x, int y, int w, int h) {
        burst = effect;
        var view = new Matrix4f().translation(0,2,-122).rotateX(pitch).rotateY((float)Math.PI+yaw);
        float progress=Math.clamp(time/burst.flight(),0f,1f);
        float remaining=1-progress;
        // Frame the launch pad while rising, then smoothly settle on the break point.
        float focus=burst.height()*.5f*remaining*remaining;
        float scale=Math.min(1f,88f/burst.height());
        view.scale(scale+(1-scale)*progress*progress).translate(0,focus,0);
        float aspect = w/(float)h;
        var projection = new Matrix4f().perspective((float)(2*Math.atan(.49 / (zoom*Math.min(1,aspect)))),aspect,.1f,2000);
        g.flush();
        g.enableScissor(x,y,x+w,y+h);
        try {
            if (!software) {
                try (var stack = MemoryStack.stackPush()) {
                    var old = stack.mallocInt(4);
                    glGetIntegerv(GL_VIEWPORT,old);
                    var window = Minecraft.getInstance().getWindow();
                    double s = window.getGuiScale();
                    try {
                        if (!GL.getCapabilities().OpenGL33 && !GL.getCapabilities().GL_ARB_instanced_arrays)
                            throw new IllegalStateException("Instancing unavailable");
                        glViewport((int)(x*s),window.getHeight()-(int)((y+h)*s),(int)(w*s),(int)(h*s));
                        renderer.drawGui(this,view,projection);
                    } finally {
                        glViewport(old.get(0),old.get(1),old.get(2),old.get(3));
                    }
                } catch (RuntimeException failure) {
                    renderer.close();
                    software = true;
                    LogUtils.getLogger().warn("Switching to CPU preview",failure);
                }
            }
            if (software) {
                var clip = projection.mul(view);
                var point = new Vector4f();
                Sink plot=(a,b,c,d,e,f,r,col,alpha) -> {
                    clip.transform(point.set(a,b,c,1));
                    if (point.w<=0 || alpha<.1) return;
                    int px=x+(int)((1+point.x/point.w)*w*.5f), py=y+(int)((1-point.y/point.w)*h*.5f);
                    g.fill(px,py,px+1,py+1,col | ((int)(Math.min(1,alpha)*255)<<24));
                };
                emitSmoke(0,plot);
                emit(0,plot);
            }
        } finally {
            burst=null;
            try { g.flush(); } finally { g.disableScissor(); }
        }
    }
    @Override public void close() { burst=null; renderer.close(); }
}
