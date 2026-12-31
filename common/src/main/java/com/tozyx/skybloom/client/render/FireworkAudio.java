package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.engine.ShellDesign;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** Client-only cues from the bundled sounds or a resource pack override. */
final class FireworkAudio {
    private static SoundEvent cue(String path) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"fx."+path));
    }

    static boolean available(SoundEvent event) {
        return Minecraft.getInstance().getSoundManager().getSoundEvent(event.getLocation())!=null;
    }

    static final SoundEvent POP=cue("pop"), FOUNTAIN=cue("fountain"), WATERFALL=cue("waterfall");
    static final SoundEvent SPRAY_LOOP=cue("spray.loop"), SPARKLER_LOOP=cue("sparkler.loop");
    private static final SoundEvent CRACKLE=cue("crackle"), FAR_CRACKLE=cue("crackle_far");
    private static final SoundEvent[] LIFT={cue("lift.small"),cue("lift.medium"),cue("lift.large")};
    private static final SoundEvent[] BURST={cue("burst.small"),cue("burst.medium"),cue("burst.large"),cue("burst.grand")};
    private static final SoundEvent[] FAR_BURST={cue("burst.small_far"),cue("burst.medium_far"),cue("burst.large_far"),cue("burst.grand_far")};
    // A standard shell breaks 68 blocks overhead, even for a listener at the pad.
    private static final double FAR_DISTANCE=80;

    static final SoundEvent BOX=cue("lift.box"), TUBE=cue("lift.tube"), FLIGHT=cue("flight");
    final SoundEvent lift;
    final float pitch,burstPitch;
    private final int size;
    private final java.util.BitSet splits=new java.util.BitSet();
    private final java.util.BitSet crackles=new java.util.BitSet();
    private double radius;

    FireworkAudio(ShellDesign design,long seed) {
        if (design==null) radius=48;
        else scan(design.layers(),0,0,false);
        // Each recording already contains a continuous 1.3–1.9 s shower of sparks.
        for (int t=crackles.nextSetBit(0);t>=0;t=crackles.nextSetBit(t+26))
            crackles.clear(t+1,t+26);
        size=radius<33?0:radius<42?1:radius<60?2:3;
        lift=LIFT[Math.min(2,size)];
        pitch=.97f+(Long.hashCode(seed)&255)*(.06f/255);
        burstPitch=pitch*switch (size) {
            case 0 -> 1.06f;
            case 1 -> .94f;
            case 2 -> 1f;
            default -> .91f;
        };
    }

    SoundEvent burst(double distance,boolean child) {
        return (distance>=FAR_DISTANCE ? FAR_BURST : BURST)[child ? 0 : size];
    }

    static SoundEvent crackle(double distance) {
        return distance>=FAR_DISTANCE ? FAR_CRACKLE : CRACKLE;
    }

    // Estimate visible reach with the same per-tick drag as LayeredBurst.
    // Inspect the design once, without expanding the hundreds of child instances.
    private void scan(List<ShellDesign.Layer> layers,int start,double origin,boolean child) {
        for (var l:layers) {
            int at=start+l.delay();
            if (!l.hidden()) {
                double reach=origin+travel(l,l.life());
                if (l.star()==ShellDesign.Star.willow) reach=Math.max(46,reach);
                radius=Math.max(radius,reach);
                if (child) splits.set(at);
                if (l.star()==ShellDesign.Star.crackle) {
                    int onset=at+Math.round(l.life()*.55f);
                    crackles.set(onset);
                }
            }
            var next=l.child();
            if (next!=null) scan(next.layers(),at+next.at(),origin+travel(l,next.at()),true);
        }
    }

    private static double travel(ShellDesign.Layer layer,int ticks) {
        double d=layer.drag();
        return layer.speed()*(d==1?ticks:(1-Math.pow(d,ticks))/(1-d));
    }

    boolean splitAt(int elapsed) { return elapsed>=0 && splits.get(elapsed); }
    boolean crackleAt(int elapsed) { return elapsed>=0 && crackles.get(elapsed); }
}
