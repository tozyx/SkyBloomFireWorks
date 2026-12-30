package com.tozyx.skybloom.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tozyx.skybloom.engine.SparklerSpray;
import com.tozyx.skybloom.engine.Effect;
import java.lang.ref.WeakReference;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Hand rendering uses view space, entity rendering uses camera-relative world axes. */
final class SparklerTrail implements SparklerSpray.Sink {
    private static final int SIZE=40;
    final WeakReference<ItemStack> stack;
    final ItemDisplayContext context;
    final long start;
    int seen;
    private final int seed;
    private final double[] xs=new double[SIZE],ys=new double[SIZE],zs=new double[SIZE];
    private final float[] times=new float[SIZE];
    private final Vector3f[] history=new Vector3f[SIZE+1];
    private final Vector3f tip=new Vector3f(),source=new Vector3f();
    private final Vector3f right=new Vector3f(),up=new Vector3f(),normal=new Vector3f();
    private final Vector3f head=new Vector3f(),tail=new Vector3f(),edge=new Vector3f();
    private int cursor,size;
    private float now,scale;
    private VertexConsumer out;
    private Effect.Sink instances;
    final Matrix4f transform=new Matrix4f();
    float age;
    int count;
    boolean queued;

    int capacity() { return SIZE+4+count*SparklerSpray.MAX_PER_SPARK; }

    SparklerTrail(ItemStack stack,ItemDisplayContext context,long start) {
        this.stack=new WeakReference<>(stack);
        this.context=context;
        this.start=start;
        seed=(int)start^System.identityHashCode(stack);
        for (int i=0;i<history.length;i++) history[i]=new Vector3f();
    }

    private int index(int n) { return (cursor+SIZE-n)%SIZE; }

    void emit(Camera camera,Effect.Sink sink,VertexConsumer buffer) {
        var matrix=transform;
        boolean first=context.firstPerson();
        var eye=camera.getPosition();
        var rotation=camera.rotation();
        scale=matrix.getScale(tip).x;
        matrix.getTranslation(tip);
        right.set(1,0,0);
        up.set(0,1,0);
        normal.set(0,0,1);
        if (!first) {
            rotation.transform(right);
            rotation.transform(up);
            rotation.transform(normal);
        }
        // Keep first-person trails relative to the player to avoid crossing the near plane while walking.
        double ox=first?0:eye.x,oy=first?0:eye.y,oz=first?0:eye.z;
        source.set(tip);
        if (first) rotation.transform(source);
        if (age<now || age-now>2 || count<10) size=0;
        now=age;
        history[0].set(tip);
        for (int n=1;n<=size;n++) {
            int i=index(n);
            var pos=history[n].set((float)(xs[i]-ox),(float)(ys[i]-oy),(float)(zs[i]-oz));
            if (first) rotation.transformInverse(pos);
            if (age-times[i]>9 || pos.distanceSquared(history[n-1])>.64f || (first && pos.z>-.06f)) {
                size=n-1;
                break;
            }
        }
        instances=sink;
        out=buffer;
        try {
            float power=SparklerSpray.intensity(age);
            for (int n=1;n<=size;n++) {
                float f=1-(age-times[index(n)])/4;
                if (f<=0) break;
                if (history[n].distanceSquared(history[n-1])>.000003f)
                    ribbon(history[n-1],history[n],.009f*scale*f,0xffb643,.62f*f*power);
            }
            SparklerSpray.sample(age,seed,count,this);
            // Place the glow on the camera-facing side of the coating, outside the solid depth.
            tip.fma(.021f*scale,normal);
            float pulse=.94f+.10f*(float)Math.sin(3.1*age+(seed&255))
                +.06f*(float)Math.sin(7.7*age+(seed>>>8&255));
            ribbon(tip,tip,.088f*scale*pulse,0xff9e54,.17f*power);
            ribbon(tip,tip,.056f*scale*pulse,0xffcc85,.49f*power);
            ribbon(tip,tip,.033f*scale*pulse,0xffedbc,1.3f*power);
            ribbon(tip,tip,.019f*scale,0xfffff4,1.8f*power);
        } finally {
            instances=null;
            out=null;
        }
        if (size==0 || age-times[index(1)]>=.22f) {
            xs[cursor]=source.x+ox;
            ys[cursor]=source.y+oy;
            zs[cursor]=source.z+oz;
            times[cursor]=age;
            cursor=(cursor+1)%SIZE;
            size=Math.min(SIZE,size+1);
        }
    }

    @Override public void streak(float age,float x,float y,float z,float dx,float dy,float width,int rgb,float alpha) {
        int n=1;
        while (n<=size && now-times[index(n)]<age) n++;
        if (n>size) head.set(history[size]);
        else {
            float newer=n==1?now:times[index(n-1)];
            float span=newer-times[index(n)];
            head.set(history[n-1]).lerp(history[n],span>0?(age-now+newer)/span:0);
        }
        head.fma(x*scale,right).fma(y*scale,up).fma(z*scale,normal);
        tail.set(head).fma(-dx*scale,right).fma(-dy*scale,up);
        ribbon(head,tail,width*scale,rgb,alpha);
    }

    private void ribbon(Vector3f a,Vector3f b,float radius,int rgb,float alpha) {
        if (alpha<.01f) return;
        if (instances!=null) {
            instances.draw(a.x,a.y,a.z,b.x,b.y,b.z,radius,rgb,alpha);
            return;
        }
        int color=((int)(255*Math.min(1,alpha))<<24)|rgb;
        edge.set(a).sub(b).cross(normal);
        if (edge.lengthSquared()<1e-10f) {
            edge.set(right).mul(radius);
            head.set(a).fma(radius,up);
            tail.set(head).fma(-2*radius,up);
            a=head;
            b=tail;
        } else edge.normalize(radius);
        vertex(a,-1,color);
        vertex(b,-1,color);
        vertex(b,1,color);
        vertex(a,1,color);
    }

    private void vertex(Vector3f p,int sign,int color) {
        out.addVertex(p.x+sign*edge.x,p.y+sign*edge.y,p.z+sign*edge.z).setColor(color)
            .setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
            .setNormal(normal.x,normal.y,normal.z);
    }
}
