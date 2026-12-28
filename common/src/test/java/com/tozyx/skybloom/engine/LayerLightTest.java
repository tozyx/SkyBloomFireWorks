package com.tozyx.skybloom.engine;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LayerLightTest {
    private static ShellDesign design(String more) {
        return ShellDesign.parse("""
            {"version":1,"name":"lights","layers":[{"shape":"sphere","speed":1,
            "count":1,"colors":["#FFFFFF","#FFFFFF"],"life":20,"trail":4
            """ + more + "}]}");
    }

    private static List<Float> sample(ShellDesign design, float t) {
        List<Float> values = new ArrayList<>();
        new LayeredBurst(design,0).sampleAt(t,(x,y,z,a,b,c,r,rgb,energy)->values.add(energy));
        return values;
    }

    @Test void omittedAndExplicitDefaultsMatch() {
        var old = design("");
        assertEquals(old, design(",\"glowIntensity\":1,\"trailBrightness\":1,\"afterglowDecay\":1"));
        assertEquals(List.of(1f,.75f*.74f,.5f*.74f,.25f*.74f),sample(old,6));
        assertEquals(old,ShellDesign.parse(old.toJson()));
    }

    @Test void lightMultipliersAndDecayAreIndependent() {
        var edited = design(",\"glowIntensity\":3,\"trailBrightness\":2,\"afterglowDecay\":2");
        var s = sample(edited,6);
        assertEquals(3f,s.getFirst());
        assertEquals(.25f*.74f*2,s.get(2),1e-6);
        assertEquals(List.of(1f),sample(design(",\"trailBrightness\":0"),5.5f));
        assertEquals(4,sample(design(",\"glowIntensity\":0"),5.5f).size());
        assertTrue(sample(edited,21.5f).getFirst() < sample(design(""),21.5f).getFirst());
        assertTrue(sample(edited,24).isEmpty());
    }

    @Test void nestedLightEditsSurviveUndoAndJson() {
        var session = new DesignSession(DesignSession.blank());
        session.edit(DesignSession.Action.CHILD);
        var previous = session.design();
        session.change(o -> {
            o.addProperty("trailBrightness", 2.4);
            o.addProperty("glowIntensity", 0);
            o.addProperty("afterglowDecay", .5);
        });
        var parent = ShellDesign.parse(session.design().toJson()).layers().getFirst();
        assertEquals(1f,parent.glowIntensity());
        var child = parent.child().layers().getFirst();
        assertEquals(0f,child.glowIntensity());
        assertEquals(2.4f,child.trailBrightness());
        assertEquals(.5f,child.afterglowDecay());
        session.undo();
        assertEquals(previous,session.design());
        session.redo();
        assertEquals(parent,session.design().layers().getFirst());
    }

    @Test void rejectInvalidLightValues() {
        for (String field : List.of("\"glowIntensity\":-1","\"trailBrightness\":9",
                "\"afterglowDecay\":0","\"afterglowDecay\":5.1","\"glowIntensity\":\"1\""))
            assertThrows(IllegalArgumentException.class,()->design(","+field));
    }
}

