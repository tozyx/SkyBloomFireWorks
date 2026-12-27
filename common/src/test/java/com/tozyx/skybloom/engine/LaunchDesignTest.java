package com.tozyx.skybloom.engine;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LaunchDesignTest {
    private static ShellDesign design(String extra) {
        return ShellDesign.parse("""
            {"version":1,"name":"flight","layers":[{"shape":"sphere","count":3,
            "speed":1,"colors":["#FFFFFF","#FFFFFF"]}]
            """+extra+"}");
    }

    @Test void defaultsAndValidation() {
        var d=design("");
        assertEquals(48,d.launch().ticks());
        assertEquals(-68f,d.launch().position(0));
        assertEquals(d,ShellDesign.parse(d.toJson()));
        for (String invalid:List.of("\"launch\":{\"speed\":0}","\"launch\":{\"trailColor\":\"red\"}",
                "\"launchSmoke\":{\"lifetime\":-1}","\"burstSmoke\":{\"opacity\":1.1}",
                "\"burstSmoke\":{\"count\":2.5}","\"launch\":{\"height\":257}"))
            assertThrows(IllegalArgumentException.class,()->design(","+invalid));
    }

    @Test void launchAndSmokeSurviveOtherEditorChanges() {
        var s=new DesignSession(design(""));
        s.changeSection("launch",o->o.addProperty("height",82));
        s.changeSection("launch",o->o.addProperty("speed",20));
        s.changeSection("launchSmoke",o->o.addProperty("count",0));
        s.changeSection("burstSmoke",o->o.addProperty("count",7));
        s.undo();
        assertEquals(144,s.preview().smokeCapacity());
        s.redo();
        s.metadata("new name",91);
        s.flash(new ShellDesign.Flash("#ffaa33",2,12));
        var copy=ShellDesign.parse(s.design().toJson());
        assertEquals(copy,s.design());
        assertEquals(82,copy.launch().ticks());
        assertEquals(7,s.preview().smokeCapacity());
    }

    @Test void seekMatchesPlaybackAtEveryTick() {
        var d=design("""
            ,"launch":{"height":82,"speed":20,"trailColor":"#33EDFF","trailBrightness":2.6},
            "launchSmoke":{"count":86,"color":"#92CEEB"},
            "burstSmoke":{"count":240,"color":"#C3A5DD","lifetime":190}
            """);
        var shell=new WillowLaunch(d,new LayeredBurst(d,0));
        record Draw(float x,float y,float z,float ex,float ey,float ez,float size,int color,float power) {}
        var hits=new ArrayList<Draw>();
        Effect.Sink sink=(x,y,z,a,b,c,r,col,v)->hits.add(new Draw(x,y,z,a,b,c,r,col,v));
        for(int i=0;i<272;i++) {
            assertTrue(shell.alive());
            assertEquals(i==82,shell.breakingNow());
            hits.clear();
            shell.emit(.5f,sink);
            if (i==20) {
                assertEquals(0x33edff,hits.get(1).color());
                assertTrue(hits.get(1).power()>1);
            }
            assertTrue(hits.size()<=shell.capacity());
            shell.emitSmoke(.5f,sink);
            var playback=List.copyOf(hits);
            hits.clear();
            shell.sampleAt(i+.5f,sink);
            shell.smokeAt(i+.5f,sink);
            assertEquals(playback,hits,"tick "+i);
            shell.tick(null);
        }
        assertFalse(shell.alive());
    }

    @Test void zeroTrailAndIndependentSmoke() {
        var s=new DesignSession(design(",\"launch\":{\"trailBrightness\":0},\"launchSmoke\":{\"count\":0}"));
        var colors=new ArrayList<Integer>();
        Effect.Sink sink=(x,y,z,a,b,c,r,col,v)->colors.add(col);
        s.preview().sampleAt(17,sink);
        s.preview().smokeAt(17,sink);
        assertEquals(1,colors.size());
        colors.clear();
        s.preview().smokeAt(60,sink);
        assertEquals(144,colors.size());
        s.changeSection("burstSmoke",o->o.addProperty("opacity",0));
        colors.clear();
        s.preview().smokeAt(60,sink);
        assertTrue(colors.isEmpty());
    }
}

