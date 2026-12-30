package com.tozyx.skybloom.compat.iris;

import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.client.render.CrackerLights;
import com.tozyx.skybloom.client.render.SparkRenderer;
import com.tozyx.skybloom.client.config.EnvironmentConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL33C.*;

/** Photon 1.4 composite1 inputs are still bound while the scene is being composed. */
public final class PhotonEnvironment implements AutoCloseable {
    private static final int SIDE = 96;
    private static final String[] INPUTS = {"colortex3","colortex11","colortex12","depthtex1"};
    private final float[] heights = new float[SIDE*SIDE];
    private int program, vao, mirror, water, target, w, h;
    private int left, north;
    private long refresh;
    private java.lang.ref.WeakReference<ClientLevel> sampled = new java.lang.ref.WeakReference<>(null);
    private boolean wet, logged;
    private float plane;

    public void prepareProgram() {
        if (program != 0) return;
        int prior = glGetInteger(GL_TEXTURE_BINDING_2D);
        try { init(); }
        finally { glBindTexture(GL_TEXTURE_2D,prior); }
    }

    private void init() {
        program = glCreateProgram();
        for (int type : new int[]{GL_VERTEX_SHADER, GL_FRAGMENT_SHADER}) {
            int shader = SparkRenderer.compile(type, type == GL_VERTEX_SHADER ? "flash.vert" : "environment.frag");
            glAttachShader(program,shader);
            glDeleteShader(shader);
        }
        glLinkProgram(program);
        if (glGetProgrami(program,GL_LINK_STATUS)==GL_FALSE)
            throw new IllegalStateException(glGetProgramInfoLog(program));
        vao = glGenVertexArrays();
        target = glGenFramebuffers();
        mirror = texture(GL_LINEAR);
        water = texture(GL_NEAREST);
    }

    private static int texture(int filter) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D,id);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,filter);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,filter);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        return id;
    }

    // Cache only loaded surface columns. Glass and translucent blocks are not water.
    private void sample(ClientLevel world, Vec3 eye) {
        int cx=(int)Math.floor(eye.x), cz=(int)Math.floor(eye.z);
        long tick=world.getGameTime();
        if (world==sampled.get() && tick<refresh && Math.abs(cx-left-SIDE/2)<8 && Math.abs(cz-north-SIDE/2)<8) return;
        sampled=new java.lang.ref.WeakReference<>(world);
        refresh=tick+10;
        left=cx-SIDE/2;
        north=cz-SIDE/2;
        wet=false;
        double nearest=Double.MAX_VALUE;
        var pos=new BlockPos.MutableBlockPos();
        for (int i=0;i<heights.length;i++) {
            int x=left+i%SIDE,z=north+i/SIDE;
            heights[i]=-10000;
            var chunk=world.getChunkSource().getChunkNow(x>>4,z>>4);
            if (chunk==null) continue;
            int y=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15);
            pos.set(x,y,z);
            var fluid=chunk.getFluidState(pos);
            if (!fluid.is(FluidTags.WATER)) continue;
            float surface=y+fluid.getOwnHeight();
            if (surface>=eye.y) continue;
            heights[i]=surface;
            double distance=(x-cx)*(x-cx)+(z-cz)*(z-cz);
            if (distance<nearest) { nearest=distance; plane=surface; wet=true; }
        }
        glBindTexture(GL_TEXTURE_2D,water);
        glTexImage2D(GL_TEXTURE_2D,0,GL_R32F,SIDE,SIDE,0,GL_RED,GL_FLOAT,heights);
    }

    private int loc(String name) { return glGetUniformLocation(program,name); }

    public void draw(ClientLevel world, Camera camera, Matrix4f view, Matrix4f projection,
              Vec3 source, float flash, int tint, EnvironmentConfig config, int depth, int width, int height, SparkRenderer renderer, boolean mirrorPass, int lightCount, CrackerLights local) {
        if (!mirrorPass && flash<=0) return;
        Vec3 eye=camera.getPosition();
        int iris=glGetInteger(GL_CURRENT_PROGRAM), oldUnit=glGetInteger(GL_ACTIVE_TEXTURE);
        int fbo=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), oldVao=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        boolean blend=glIsEnabled(GL_BLEND), test=glIsEnabled(GL_DEPTH_TEST);
        int src=glGetInteger(GL_BLEND_SRC_RGB),dst=glGetInteger(GL_BLEND_DST_RGB);
        int sa=glGetInteger(GL_BLEND_SRC_ALPHA),da=glGetInteger(GL_BLEND_DST_ALPHA);
        int eq=glGetInteger(GL_BLEND_EQUATION_RGB),ea=glGetInteger(GL_BLEND_EQUATION_ALPHA);
        try (var stack=MemoryStack.stackPush()) {
            var inputs=stack.callocInt(7);
            for(int i=0;i<INPUTS.length;i++){
                int l=glGetUniformLocation(iris,INPUTS[i]);
                if(l<0) continue;
                glActiveTexture(GL_TEXTURE0+glGetUniformi(iris,l));
                inputs.put(i,glGetInteger(GL_TEXTURE_BINDING_2D));
            }
            var saved=stack.mallocInt(7);
            var samplers=stack.mallocInt(7);
            for(int i=0;i<7;i++){
                glActiveTexture(GL_TEXTURE0+i);
                saved.put(i,glGetInteger(GL_TEXTURE_BINDING_2D));
                samplers.put(i,glGetInteger(GL_SAMPLER_BINDING));
                glBindSampler(i,0);
            }
            try {
                if(program==0) init();
                boolean waterInput = inputs.get(3)!=0 &&
                    camera.getFluidInCamera()==net.minecraft.world.level.material.FogType.NONE;
                int quality = Preview.reflection();
                int divisor = quality == 1 ? 2 : 1;
                int rw = Math.max(1,width/divisor), rh = Math.max(1,height/divisor);
                boolean eligible = quality>0 && mirrorPass && waterInput && config.reflectionBrightness()>0 && renderer.hasReflections();
                if (eligible || (waterInput && flash>0)) sample(world,eye);
                Matrix4f model = null;
                boolean reflect = false;
                if (eligible && wet) {
                    // Instance positions already include camera-relative shell offsets.
                    model = new Matrix4f(view).translate(0, (float)(2*(plane-eye.y)), 0).scale(1,-1,1);
                    model = renderer.reflectedModel(model);
                    reflect = Preview.selectReflections(renderer, model, projection, rh);
                }
                if(!reflect && flash<=0) return;
                if (!logged && Preview.settings().diagnostics()){
                    LogUtils.getLogger().info("SkyBloomFireWorks Photon water={} waves={} clouds={} scatter={} depth1={}",
                        wet,inputs.get(0),inputs.get(1),inputs.get(2),inputs.get(3));
                    logged=true;
                }
                if(reflect){
                    Preview.mirrorPass(false);
                    glBindFramebuffer(GL_DRAW_FRAMEBUFFER,target);
                    if(w!=rw || h!=rh){
                        w=rw; h=rh;
                        glBindTexture(GL_TEXTURE_2D,mirror);
                        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA16F,w,h,0,GL_RGBA,GL_FLOAT,0L);
                        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,mirror,0);
                        if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)
                            throw new IllegalStateException("Incomplete spark mirror");
                    }
                    glClearBufferfv(GL_COLOR,0,stack.callocFloat(4));
                    if (divisor>1) glViewport(0,0,w,h);
                    try { renderer.reflect(model,projection); }
                    finally { if (divisor>1) glViewport(0,0,width,height); }
                    Preview.mirrorPass(true);
                    glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
                }
                Preview.environmentPass(false);
                inputs.put(4,depth).put(5,water).put(6,reflect?mirror:0);
                glUseProgram(program);
                glBindVertexArray(vao);
                for(int i=0;i<7;i++){
                    glActiveTexture(GL_TEXTURE0+i);
                    glBindTexture(GL_TEXTURE_2D,inputs.get(i));
                    glUniform1i(loc(i<4?INPUTS[i]:i==4?"sceneDepth":i==5?"waterMap":"mirrorImage"),i);
                }
                glUniform1i(loc("hasClouds"),inputs.get(1)!=0 && inputs.get(2)!=0?1:0);
                glUniform1i(loc("hasWaves"),inputs.get(0)!=0?1:0);
                glUniform1i(loc("hasWater"),waterInput && wet ? 1:0);
                glUniform1i(loc("hasMirror"),reflect?1:0);
                CrackerLights.upload(program,local);
                glUniform1f(loc("flash"),flash);
                glUniform1f(loc("gainExponent"),1f / Math.max(1, lightCount));
                glUniform3f(loc("tint"),((tint>>16)&255)/255f,((tint>>8)&255)/255f,(tint&255)/255f);
                glUniform1f(loc("plane"),plane);
                glUniform1f(loc("reflectionBrightness"),config.reflectionBrightness());
                glUniform1f(loc("groundRadius"),local==null ? config.groundLightRadius() : local.radius());
                glUniform1f(loc("cloudCos"),local==null ? config.cloudCos() : 1f);
                glUniform3f(loc("eye"),(float)(eye.x-left),(float)eye.y,(float)(eye.z-north));
                glUniform3f(loc("source"),(float)source.x,(float)source.y,(float)source.z);
                glUniformMatrix4fv(loc("inverseClip"),false,new Matrix4f(projection).mul(view).invert().get(stack.mallocFloat(16)));
                glDisable(GL_DEPTH_TEST);
                glEnable(GL_BLEND);
                glBlendEquation(GL_FUNC_ADD);
                if (flash>0) {
                    // Scale existing radiance first to preserve Photon terrain albedo and cloud detail.
                    glUniform1i(loc("modulate"),1);
                    glBlendFuncSeparate(GL_DST_COLOR,GL_ONE,GL_ZERO,GL_ONE);
                    glDrawArrays(GL_TRIANGLES,0,3);
                }
                glUniform1i(loc("modulate"),0);
                glBlendFuncSeparate(GL_ONE,GL_ONE,GL_ZERO,GL_ONE);
                glDrawArrays(GL_TRIANGLES,0,3);
                Preview.environmentPass(true);
            } finally {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
                for(int i=0;i<7;i++){
                    glActiveTexture(GL_TEXTURE0+i);
                    glBindTexture(GL_TEXTURE_2D,saved.get(i));
                    glBindSampler(i,samplers.get(i));
                }
                glUseProgram(iris);
                glBindVertexArray(oldVao);
                glBlendFuncSeparate(src,dst,sa,da);
                glBlendEquationSeparate(eq,ea);
                if(!blend) glDisable(GL_BLEND);
                if(test) glEnable(GL_DEPTH_TEST); else glDisable(GL_DEPTH_TEST);
            }
        } finally { glActiveTexture(oldUnit); }
    }

    public void close(){
        glDeleteTextures(mirror);
        glDeleteTextures(water);
        glDeleteFramebuffers(target);
        if (program!=0) glDeleteProgram(program);
        glDeleteVertexArrays(vao);
        sampled.clear();
        program=vao=mirror=water=target=w=h=0;
        logged=false;
    }
}


