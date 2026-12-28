package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ShellDesignTest {
    private static final String SPLIT = """
        {"version":1,"name":"test","layers":[
          {"shape":"ring","count":1,"speed":1,"gravity":0,"drag":1,"jitter":0,
           "colors":["#FF0000","#FF0000"],"life":8,"trail":0,"delay":3,
           "child":{"at":8,"layers":[{"shape":"sphere","count":6,"speed":1,
             "colors":["#FFFFFF","#FFFF00"],"trail":0,"life":5}]}}]}
        """;

    private List<Float> points(LayeredBurst effect, float time) {
        var data = new ArrayList<Float>();
        effect.sampleAt(time,(x,y,z,u,v,w,r,c,e) -> data.addAll(List.of(x,y,z)));
        return data;
    }

    @Test void childBornAtParentEndpointEvenWhenParentExpires() {
        var b = new LayeredBurst(ShellDesign.parse(SPLIT),0);
        assertTrue(points(b,2.9f).isEmpty());
        assertEquals(List.of(7f,0f,0f), points(b,10));
        var children = points(b,11);
        assertEquals(18, children.size());
        for (int i=0; i<18; i+=3) assertEquals(List.of(8f,0f,0f),children.subList(i,i+3));
        assertTrue(points(b,16).isEmpty());
        assertEquals(16,b.duration());
    }

    @Test void invalidDesignsRejectedBeforeExpansion() {
        for (String bad : List.of(SPLIT.replace("gravity","gravtiy"),SPLIT.replace("#FFFFFF","RED"),
            SPLIT.replace("\"at\":8","\"at\":9"),SPLIT.replace("\"count\":1","\"count\":4096"),
            SPLIT.replace("\"speed\":1","\"speed\":1e90"), SPLIT.replace("\"version\":1","\"version\":2")))
            assertThrows(IllegalArgumentException.class, () -> ShellDesign.parse(bad));
    }

    @Test void exampleRoundTripAndGpuBudget() throws Exception {
        for (String id : List.of("peony","saturn","senrin","crossette")) {
            try (var stream=getClass().getResourceAsStream("/assets/skybloom/fireworks/"+id+".json")) {
                assertNotNull(stream);
                var spec=ShellDesign.parse(new String(stream.readAllBytes(),StandardCharsets.UTF_8));
                assertEquals(spec,ShellDesign.parse(spec.toJson()));
                var effect=new LayeredBurst(spec,27);
                var snapshot=points(effect,32.5f);
                assertFalse(snapshot.isEmpty());
                for (int t=0; t<effect.duration(); t++) {
                    int[] count={0};
                    effect.emit(.5f,(x,y,z,u,v,w,r,c,e) -> {
                        assertTrue(Float.isFinite(x+y+z+u+v+w) && r>0 && e>=0 && e<=1);
                        count[0]++;
                    });
                    assertTrue(count[0]<=effect.capacity());
                    effect.tick(null);
                }
                assertEquals(snapshot, points(effect,32.5f));
                assertFalse(effect.alive());
            }
        }
    }
}
