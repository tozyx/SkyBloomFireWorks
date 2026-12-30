package com.tozyx.skybloom.client.selection;

import java.io.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OutlineModelTest {
    private SelectionMesh load(String name) throws IOException {
        try (var in=getClass().getResourceAsStream("/assets/skybloom/models/block/"+name+".json");
             var reader=new InputStreamReader(in,StandardCharsets.UTF_8)) {
            return OutlineModel.read(reader);
        }
    }

    @Test void loadedTubesRetainOneOctagonalRim() throws IOException {
        for (String name:new String[]{"launch_tube","tube_barrel"}) {
            var actual=load(name+"_loaded");
            var visual=load(name+"_loaded_outline");
            var lines=OutlineModel.filtered(visual);
            double rim=17.4875/16;
            assertEquals(8,lines.stream().filter(e->Math.abs(e.a().y-rim)<1e-6 &&
                Math.abs(e.b().y-rim)<1e-6).count());
            var ray=new Vec3(0,-.30,0);
            var start=new Vec3(.5,1.25,.5);
            assertNotNull(actual.cast(start,ray));
            assertNull(visual.cast(start,ray));
            int before=actual.lines().size();
            assertTrue(lines.size()<before);
            System.out.println(name+" "+before+" -> "+lines.size());
        }
    }

    @Test void tinyEdgesDoNotAffectHitFaces() {
        var m=new SelectionMesh();
        m.quad(Vec3.ZERO,new Vec3(1,0,0),new Vec3(1,.005,0),new Vec3(0,.005,0));
        assertEquals(2,OutlineModel.filtered(m).size());
        assertNotNull(m.cast(new Vec3(.5,.002,1),new Vec3(0,0,-2)));
    }

    @Test void preservesBoxFlapsAndAllowsEmptyModelFallback() throws IOException {
        assertEquals(24,OutlineModel.filtered(load("firework_box")).size());
        assertThrows(IllegalArgumentException.class,()->OutlineModel.read(new StringReader("{\"elements\":[]}")));
    }
}
