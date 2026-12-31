package com.tozyx.skybloom;

import com.tozyx.skybloom.engine.ContinuousSpray;
import com.tozyx.skybloom.engine.Effect;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ContinuousSprayTest {
    private static final class Sample implements Effect.Sink {
        int count;
        long hash;
        float low=0, high=0;
        @Override public void draw(float x,float y,float z,float ex,float ey,float ez,float size,int rgb,float energy) {
            count++;
            hash=31*hash+Float.floatToIntBits(x+y+z+ex+ey+ez+size+energy)+rgb;
            low=Math.min(low,Math.min(y,ey));
            high=Math.max(high,Math.max(y,ey));
        }
    }

    @Test void waterfallStartsAtTheFourDownwardBoresOnEitherAxis() {
        assertEquals(5f/16,ContinuousSpray.WATERFALL.nozzle());
        for (boolean alongX:new boolean[]{true,false}) {
            var spray=new ContinuousSpray(new ContinuousSpray.Source(ContinuousSpray.WATERFALL,17,alongX,-20,20));
            var bores=new java.util.HashSet<Integer>();
            Effect.Sink sink=(x,y,z,ex,ey,ez,size,rgb,energy)->{
                if (y!=0 || ey>=0) return;
                assertEquals(0f,alongX ? z : x);
                float pos=8+16*(alongX ? x : z);
                bores.add((int)Math.floor(pos));
            };
            for (int i=0;i<30;i++) {
                spray.emit(.9f,sink);
                spray.tick(null);
            }
            assertEquals(java.util.Set.of(2,5,10,13),bores);
        }
    }

    @Test void fountainStartsInsideTheHalfBlockVent() {
        assertEquals(.5f,ContinuousSpray.VOLCANO.nozzle());
        var spray=new ContinuousSpray(new ContinuousSpray.Source(ContinuousSpray.VOLCANO,17,true,-20,20));
        for (int i=0;i<40;i++) spray.tick(null);
        int[] trails={0};
        spray.emit(.9f,(x,y,z,ex,ey,ez,size,rgb,energy)->{
            if (y==0 && ey>0) {
                assertTrue(Math.hypot(x,z)<=.5/16);
                trails[0]++;
            }
        });
        assertTrue(trails[0]>0);
    }

    @Test void boundedSpraysDrainAndRespectTerrain() {
        for (var profile:new ContinuousSpray.Profile[]{ContinuousSpray.VOLCANO,ContinuousSpray.WATERFALL}) {
            var effect=new ContinuousSpray(new ContinuousSpray.Source(profile,123,true,-3,4));
            int peak=0;
            for (int i=0;i<profile.duration()+50;i++) {
                var sparks=new Sample();
                var smoke=new Sample();
                effect.emit(.75f,sparks);
                effect.emitSmoke(.75f,smoke);
                assertTrue(sparks.count<=effect.capacity());
                assertTrue(smoke.count<=effect.smokeCapacity());
                assertTrue(sparks.low>=-3 && sparks.high<=4);
                peak=Math.max(peak,sparks.count);
                effect.tick(null);
            }
            assertTrue(peak>10);
            assertFalse(effect.alive());
        }
    }

    @Test void volcanoShrinksBeforeTheNozzleGoesDark() {
        var effect=new ContinuousSpray(new ContinuousSpray.Source(ContinuousSpray.VOLCANO,123,true,-10,10));
        float peak=0;
        for (int i=0;i<=160;i++) {
            var sample=new Sample();
            effect.emit(.5f,sample);
            assertTrue(sample.count<=effect.capacity());
            if (i<130) peak=Math.max(peak,sample.high);
            if (i==151) {
                assertTrue(sample.high>0 && sample.high<.5f);
                assertTrue(effect.light(.5f)<.02f);
            }
            if (i==160) assertEquals(0,sample.count);
            effect.tick(null);
        }
        assertTrue(peak>4);
    }

    @Test void removedFloorDoesNotResurrectExtinguishedWaterfallSparks() {
        var source=new ContinuousSpray.Source(ContinuousSpray.WATERFALL,12,true,-20,20);
        var spray=new ContinuousSpray(source);
        for (int i=0;i<35;i++) spray.tick(null);
        float[] floors={-.5f,-.5f,-.5f,-.5f};
        source.update(35,floors,20);
        java.util.Arrays.fill(floors,-20);
        var blocked=new Sample();
        spray.emit(.5f,blocked);
        assertTrue(blocked.low>=-.5f);
        for (int i=0;i<4;i++) spray.tick(null);
        source.update(39,floors,20);
        var resumed=new Sample();
        spray.emit(.5f,resumed);
        assertTrue(resumed.low>=-1);
        var replay=new ContinuousSpray(source);
        for (int i=0;i<35;i++) replay.tick(null);
        var past=new Sample();
        replay.emit(.5f,past);
        assertEquals(blocked.hash,past.hash);
        for (int i=0;i<16;i++) spray.tick(null);
        var restored=new Sample();
        spray.emit(.5f,restored);
        assertTrue(restored.low<-1);
    }

    @Test void brokenEmitterStopsBothProducerAndLateReplayButKeepsTails() {
        var source=new ContinuousSpray.Source(ContinuousSpray.VOLCANO,31,false,-10,10);
        var active=new ContinuousSpray(source);
        for (int i=0;i<24;i++) active.tick(null);
        active.stop();
        assertFalse(active.emitting());
        assertTrue(active.alive());
        assertEquals(0f,active.light(.5f));
        var replay=new ContinuousSpray(source);
        for (int i=0;i<24;i++) replay.tick(null);
        var first=new Sample();
        var second=new Sample();
        active.emit(.5f,first);
        replay.emit(.5f,second);
        assertTrue(first.count>0);
        assertEquals(first.hash,second.hash);
        for (int i=0;i<45;i++) replay.tick(null);
        assertFalse(replay.alive());
    }
}
