package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class StarEffectsTest {
    private static ShellDesign preset(String name) throws Exception {
        try (var input=StarEffectsTest.class.getResourceAsStream("/assets/skybloom/fireworks/"+name+".json")) {
            assertNotNull(input);
            return ShellDesign.parse(new String(input.readAllBytes(),StandardCharsets.UTF_8));
        }
    }

    private static final class Frame implements Effect.Sink {
        int count;
        long hash;
        @Override public void draw(float x,float y,float z,float a,float b,float c,float r,int rgb,float power) {
            assertTrue(Float.isFinite(x+y+z+a+b+c+r+power));
            count++;
            hash=hash*31+Float.floatToIntBits(x);
            hash=hash*31+Float.floatToIntBits(y);
            hash=hash*31+Float.floatToIntBits(z);
            hash=hash*31+Float.floatToIntBits(a+b+c);
            hash=hash*31+Float.floatToIntBits(r);
            hash=hash*31+rgb;
            hash=hash*31+Float.floatToIntBits(power);
        }
    }

    @Test void classicWillowMatchesEditableShell() throws Exception {
        var design=preset("golden_willow");
        long seed=6138123456L;
        var classic=new WillowLaunch(seed);
        var editor=new WillowLaunch(design,new LayeredBurst(design,90,seed),seed);
        assertEquals(classic.flashTint(),editor.flashTint());
        assertEquals(classic.capacity(),editor.capacity());
        for (int tick=0;tick<210;tick++) {
            assertEquals(classic.alive(),editor.alive());
            var a=new Frame(); var b=new Frame();
            classic.emit(.5f,a);
            editor.emit(.5f,b);
            assertEquals(a.count,b.count);
            assertEquals(a.hash,b.hash,"tick "+tick);
            classic.tick(null);
            editor.tick(null);
        }
    }

    @Test void crownPuffsStayAboveBreakAndChildSmokeWaitsForSplit() throws Exception {
        for (String name:List.of("golden_willow","kamuro","silver_crown","stardust")) {
            var session=new DesignSession(preset(name));
            session.changeSection("launchSmoke",o->o.addProperty("count",0));
            var rocket=session.preview();
            var puffs=new Frame();
            rocket.smokeAt(rocket.flight()+10,(x,y,z,a,b,c,r,rgb,e)->{
                if (!name.equals("stardust")) assertTrue(y>=0);
                puffs.draw(x,y,z,a,b,c,r,rgb,e);
            });
            assertTrue(puffs.count>0);
            if (name.equals("stardust")) {
                var later=new Frame();
                rocket.smokeAt(rocket.flight()+25,later);
                assertTrue(later.count>puffs.count);
            }
        }
    }

    @Test void pinwheelTurnsBrieflyThenCoasts() {
        var design=ShellDesign.parse("""
            {"version":1,"name":"turn","layers":[{"shape":"pinwheel","speed":1,
            "count":16,"colors":["#FFFF00","#FFFFFF"],"gravity":0,"drag":1,
            "jitter":0,"life":70,"trailBrightness":0}]}
            """);
        var burst=new LayeredBurst(design,0);
        assertEquals(16,burst.capacity());
        double[] angles=new double[3];
        for (int i=0;i<3;i++) {
            var points=new java.util.ArrayList<Double>();
            burst.sampleAt(i==0 ? 1 : i==1 ? 15 : 60,
                (x,y,z,a,b,c,r,rgb,e)->points.add(Math.atan2(y,x)));
            assertEquals(16,points.size());
            angles[i]=points.getFirst();
        }
        double turn=Math.abs(Math.toDegrees(angles[1]-angles[0]));
        assertTrue(turn>2 && turn<8);
        assertEquals(angles[1],angles[2],1e-6);
    }

    @Test void beeSteeringEndsAndKeepsItsOffset() {
        for (int i=0;i<128;i++) {
            int key=i*0x9e3779b9;
            for (int axis=0;axis<3;axis++) {
                assertEquals(0f,StarMotion.bee(key,0,0,axis));
                assertEquals(StarMotion.bee(key,31,0,axis),StarMotion.bee(key,70,.5f,axis));
            }
        }
    }

    @Test void rewindAndCapacity() throws Exception {
        for (var name:List.of("golden_willow","kamuro","silver_crown","bees","color_chrysanthemum","aurora")) {
            var design=preset(name);
            assertEquals(design,ShellDesign.parse(design.toJson()));
            var burst=new LayeredBurst(design,0);
            var first=new Frame();
            burst.sampleAt(22.5f,first);
            assertTrue(first.count>0);
            for (int i=0;i<burst.duration();i++) {
                var frame=new Frame();
                burst.sampleAt(i+.25f,frame);
                assertTrue(frame.count<=burst.capacity());
            }
            var replay=new Frame();
            burst.sampleAt(22.5f,replay);
            assertEquals(first.hash,replay.hash);
        }
    }

    @Test void nestedCopyIsIndependentAndUndoable() throws Exception {
        var session=new DesignSession(preset("stardust"));
        var layer=session.row().layer();
        assertNotNull(layer.child());
        session.load(preset("bees"));
        var before=session.design();
        session.insertLayer(layer);
        assertEquals(layer,session.row().layer());
        session.change(o->o.addProperty("star","crackle"));
        assertNotEquals(layer.star(),session.row().layer().star());
        session.undo();
        assertEquals(layer,session.row().layer());
        session.undo();
        assertEquals(before,session.design());
    }

    @Test void expandedStarBudget() {
        var design=ShellDesign.parse("""
            {"version":1,"name":"stars","layers":[{"shape":"sphere","star":"twinkle","speed":1,
            "count":2000,"trail":40,"colors":["#FFEEDD","#BB9988"]}]}
            """);
        assertEquals(ShellDesign.Shape.sphere,design.layers().getFirst().shape());
        assertEquals(ShellDesign.Star.twinkle,design.layers().getFirst().star());
        var session=new DesignSession(design);
        assertThrows(IllegalArgumentException.class,()->session.change(o->o.addProperty("star","willow")));
        assertEquals(design,session.design());
    }
}
