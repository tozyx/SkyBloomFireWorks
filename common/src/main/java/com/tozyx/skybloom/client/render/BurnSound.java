package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.item.SparklerItem;
import java.util.IdentityHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** One voice per emitter. Missing updates release the voice, including on chunk unload. */
final class BurnSound extends AbstractTickableSoundInstance {
    private static final IdentityHashMap<Object,BurnSound> active=new IdentityHashMap<>();
    private static final int MAX_VOICES=10;
    private static final float SPRAY_GAIN=2.4f;
    private int spraySlot=-1;
    private float target;
    private boolean refreshed;

    private BurnSound(SoundEvent event,SoundSource category,boolean centered) {
        super(event,category,RandomSource.create());
        looping=true;
        relative=centered;
        if (centered) attenuation=Attenuation.NONE;
        volume=.01f;
    }

    static void spray(Object key,Vec3 pos,float strength) {
        update(key,FireworkAudio.SPRAY_LOOP,SoundSource.BLOCKS,pos,strength*SPRAY_GAIN);
    }

    private static void update(Object key,SoundEvent event,SoundSource category,Vec3 pos,float gain) {
        var mc=Minecraft.getInstance();
        var camera=mc.gameRenderer.getMainCamera();
        if (camera.getPosition().distanceToSqr(pos)>=16*16) return;
        // Avoid panning a first-person source across the listener between game ticks.
        boolean centered=key==camera.getEntity() && !camera.isDetached();
        var manager=mc.getSoundManager();
        var voice=active.get(key);
        if (voice!=null && voice.relative!=centered) voice.stop();
        boolean start=voice==null || voice.isStopped() || !manager.isActive(voice);
        if (start) {
            if (active.size()>=MAX_VOICES && voice==null) return;
            var previous=voice;
            voice=new BurnSound(event,category,centered);
            if (event==FireworkAudio.SPRAY_LOOP) {
                // Keep simultaneous copies of the same loop from running in lockstep.
                int used=0;
                for (var other:active.values())
                    if (other.spraySlot>=0 && other!=previous) used|=1<<other.spraySlot;
                int slot=Integer.numberOfTrailingZeros(~used);
                voice.spraySlot=slot;
                voice.pitch=1f+(slot%2==0?1:-1)*((slot+1)/2)*.009f;
            }
            active.put(key,voice);
        }
        voice.x=centered?0:pos.x;
        voice.y=centered?0:pos.y;
        voice.z=centered?0:pos.z;
        voice.target=gain;
        voice.refreshed=true;
        if (start) manager.play(voice);
    }

    private static long age(ItemStack stack,long now) {
        if (!(stack.getItem() instanceof SparklerItem)) return -1;
        long start=SparklerItem.start(stack);
        return start<0 || now<start || now-start>=SparklerItem.BURN ? -1 : now-start;
    }

    static void finishTick(ClientLevel level) {
        mixSprays(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        long now=level.getGameTime();
        for (var player:level.players()) {
            long burn=Math.max(age(player.getMainHandItem(),now),age(player.getOffhandItem(),now));
            if (burn<0) continue;
            if (FireworkAudio.available(FireworkAudio.SPARKLER_LOOP)) {
                update(player,FireworkAudio.SPARKLER_LOOP,SoundSource.PLAYERS,player.getEyePosition(),.16f);
            } else if (burn%12==4) {
                level.playLocalSound(player.getX(),player.getY(),player.getZ(),SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS,.035f,1.95f,false);
            }
        }
        active.values().removeIf(voice -> {
            if (!voice.refreshed) voice.target=0;
            voice.refreshed=false;
            return voice.isStopped() || (voice.target==0 && !Minecraft.getInstance().getSoundManager().isActive(voice));
        });
    }

    private static void mixSprays(Vec3 listener) {
        double power=0;
        for (var voice:active.values()) {
            if (!voice.refreshed || voice.spraySlot<0) continue;
            double distance=Math.sqrt(listener.distanceToSqr(voice.x,voice.y,voice.z));
            double weight=Math.max(0,1-distance/16)*voice.target/(.13f*SPRAY_GAIN);
            power+=weight*weight;
        }
        if (power<=1) return;
        float scale=(float)(1/Math.sqrt(power));
        for (var voice:active.values())
            if (voice.refreshed && voice.spraySlot>=0) voice.target*=scale;
    }

    @Override public void tick() {
        if (spraySlot>=0 && target>0) volume+=(target-volume)*.32f;
        else volume+=Math.clamp(target-volume,-.032f,.025f);
        if (target==0 && volume<=0) stop();
    }

    static void clear() {
        active.values().forEach(BurnSound::stop);
        active.clear();
    }
}
