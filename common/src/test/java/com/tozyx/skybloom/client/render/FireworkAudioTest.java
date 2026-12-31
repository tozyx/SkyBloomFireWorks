package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.DesignSession;
import org.junit.jupiter.api.Test;
import static com.tozyx.skybloom.engine.DesignSession.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class FireworkAudioTest {
    @Test void nearbyCrackleLayersShareOneRecordingAndLateLayersCanPlayAgain() {
        var session=new DesignSession(DesignSession.blank());
        session.change(o->{
            o.addProperty("star","crackle");
            o.addProperty("life",40);
        });
        for (int delay:new int[]{0,10,25,26}) {
            session.edit(COPY);
            session.change(o->o.addProperty("delay",delay));
        }
        var audio=new FireworkAudio(session.design(),7);
        for (int t=-1;t<80;t++) assertEquals(t==22 || t==48,audio.crackleAt(t));
        assertEquals("fx.crackle",FireworkAudio.crackle(68).getLocation().getPath());
        assertEquals("fx.crackle_far",FireworkAudio.crackle(80).getLocation().getPath());
    }

    @Test void onlyVisibleCrackleStarsTriggerTheSound() {
        var session=new DesignSession(DesignSession.blank());
        session.change(o->o.addProperty("star","twinkle"));
        session.edit(CHILD);
        session.change(o->o.addProperty("star","crackle"));
        var audio=new FireworkAudio(session.design(),7);
        assertFalse(audio.crackleAt(30));
        assertTrue(audio.crackleAt(39));
        session.change(o->o.addProperty("hidden",true));
        assertFalse(new FireworkAudio(session.design(),7).crackleAt(39));
    }

    @Test void defaultWillowUsesNearLargeBlastAndChildrenUseSmallBlasts() {
        var audio=new FireworkAudio(null,7);
        assertEquals("skybloom:fx.burst.large",audio.burst(68,false).getLocation().toString());
        assertEquals("skybloom:fx.burst.large_far",audio.burst(80,false).getLocation().toString());
        assertEquals("skybloom:fx.burst.small",audio.burst(79.9,true).getLocation().toString());
        assertEquals("skybloom:fx.burst.small_far",audio.burst(120,true).getLocation().toString());
    }

    @Test void authoredReachSelectsTheMainBlastSize() {
        var session=new DesignSession(DesignSession.blank());
        String[] names={"small","medium","large","grand"};
        float[] speeds={1,1.7f,2.3f,3.2f};
        for (int i=0;i<names.length;i++) {
            float speed=speeds[i];
            session.change(layer->layer.addProperty("speed",speed));
            var audio=new FireworkAudio(session.design(),42);
            assertEquals("fx.burst."+names[i],audio.burst(32,false).getLocation().getPath());
            assertEquals("fx.burst."+names[i]+"_far",audio.burst(100,false).getLocation().getPath());
        }
    }

    @Test void splitSoundFollowsVisibleChildDelaysAndNestedSplits() {
        var session=new DesignSession(DesignSession.blank());
        session.edit(CHILD);
        session.change(o->o.addProperty("delay",3));
        session.edit(COPY);
        session.change(o->o.addProperty("delay",6));
        session.edit(CHILD);
        var audio=new FireworkAudio(session.design(),7);
        assertFalse(audio.splitAt(-1));
        assertFalse(audio.splitAt(20));
        assertTrue(audio.splitAt(23));
        assertTrue(audio.splitAt(26));
        assertTrue(audio.splitAt(46));
        session.change(o->o.addProperty("hidden",true));
        assertFalse(new FireworkAudio(session.design(),7).splitAt(46));
    }
}
