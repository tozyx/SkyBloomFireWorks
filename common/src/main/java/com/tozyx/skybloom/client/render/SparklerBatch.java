package com.tozyx.skybloom.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.ParticleWorkers;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

/** One synchronous submission per pass. Never retain a pose stack, camera or vertex consumer. */
final class SparklerBatch implements Effect {
    private final SparklerTrail[] entries;
    private final Matrix4f view=new Matrix4f(), projection=new Matrix4f();
    private final boolean hand;
    private int size,capacity;

    SparklerBatch(int limit,boolean hand) {
        entries=new SparklerTrail[limit];
        this.hand=hand;
    }

    void add(SparklerTrail trail,Matrix4f pose,float age,int count) {
        if (trail.queued || size==entries.length) return;
        if (size==0) {
            projection.set(RenderSystem.getProjectionMatrix());
            if (hand) view.identity();
            else view.set(RenderSystem.getModelViewMatrix());
        }
        // Vanilla prepends inverse view to the hand pose, including view bobbing.
        if (hand) RenderSystem.getModelViewMatrix().mul(pose,trail.transform);
        else trail.transform.set(pose);
        trail.age=age;
        trail.count=count;
        trail.queued=true;
        entries[size++]=trail;
        capacity+=trail.capacity();
    }

    boolean steady() {
        for (int i=0;i<size;i++) if (entries[i].age<20) return false;
        return size>0;
    }

    void draw(SparkRenderer renderer) {
        if (hand) renderer.drawGui(this,view,projection);
        else renderer.draw(this,0,view,projection);
    }

    void clear() {
        while (size>0) {
            var trail=entries[--size];
            trail.queued=false;
            entries[size]=null;
        }
        capacity=0;
    }

    @Override public boolean alive() { return size>0; }
    @Override public int capacity() { return capacity; }
    @Override public void tick(ParticleWorkers workers) {}
    @Override public void emit(float partial,Sink sink) {
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        for (int i=0;i<size;i++) entries[i].emit(camera,sink,null);
    }
}
