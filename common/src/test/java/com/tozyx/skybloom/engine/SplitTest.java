package com.tozyx.skybloom.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SplitTest {
    private record Position(float x,float y,float z) {}

    private static ShellDesign canopy(String settings) {
        return ShellDesign.parse("""
            {"version":1,"name":"split","layers":[
              {"shape":"canopy","count":31,"speed":2,"trail":0,"colors":["#FFFFFF","#FFFFEE"],
               "child":{"at":12,%s,"layers":[
                 {"shape":"sphere","count":1,"speed":1,"trail":0,"colors":["#FF0000","#FF3300"]}
               ]}}
            ]}
            """.formatted(settings));
    }

    private static List<Position> sample(ShellDesign design,long seed) {
        var positions=new ArrayList<Position>();
        new LayeredBurst(design,0,seed).sampleAt(12,(x,y,z,a,b,c,r,rgb,energy)->positions.add(new Position(x,y,z)));
        return positions;
    }

    @Test void exactCountOnParentAndRepeatableRandomSelection() {
        for (String mode:List.of("uniform","random")) {
            var design=canopy("\"points\":7,\"distribution\":\""+mode+"\"");
            var positions=sample(design,123);
            assertEquals(38,positions.size());
            var children=positions.subList(31,38);
            assertEquals(7,new HashSet<>(children).size());
            assertTrue(positions.subList(0,31).containsAll(children));
            assertEquals(positions,sample(ShellDesign.parse(design.toJson()),123));
        }
    }

    @Test void sphereIgnoresCanopyAndLegacyKeepsStride() {
        var sphere=sample(canopy("\"points\":7,\"placement\":\"sphere\""),12);
        assertEquals(38,sphere.size());
        assertFalse(sphere.subList(0,31).contains(sphere.get(31)));
        var old=sample(canopy("\"every\":5"),12);
        for (int i=0;i<7;i++) assertEquals(old.get(i*5),old.get(31+i));
        assertThrows(IllegalArgumentException.class,()->canopy("\"points\":32"));
        assertThrows(IllegalArgumentException.class,()->canopy("\"points\":0"));
    }

    @Test void editorConvertsLegacyAndSupportsUndo() {
        var session=new DesignSession(canopy("\"every\":5"));
        session.splitSetting("points","9");
        assertEquals(9,session.row().layer().child().points());
        session.splitSetting("placement","sphere");
        session.undo();
        assertEquals(ShellDesign.Placement.parent,session.row().layer().child().placement());
        session.undo();
        assertEquals(5,session.row().layer().child().every());
    }
}
