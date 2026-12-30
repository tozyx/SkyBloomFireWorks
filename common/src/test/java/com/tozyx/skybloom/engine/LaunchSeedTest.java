package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class LaunchSeedTest {
    private static List<Float> positions(Effect shell) {
        var values = new ArrayList<Float>();
        for (int i=0; i<54; i++) shell.tick(null);
        shell.emit(.25f,(x,y,z,a,b,c,r,rgb,e) -> { values.add(x); values.add(y); values.add(z); });
        assertFalse(values.isEmpty());
        return values;
    }

    private static ShellDesign design(String shape, double jitter) {
        return ShellDesign.parse("""
            {"version":1,"name":"test","seed":17,"layers":[{"shape":"%s","speed":1,
             "count":24,"colors":["#FFFF00","#FFFFFF"],"life":30,"trail":2,"jitter":%s}]}
            """.formatted(shape,jitter));
    }

    private static List<Float> sample(ShellDesign d, long seed) {
        return positions(new WillowLaunch(d,new LayeredBurst(d,0,seed),seed));
    }

    @Test void sameEventReplaysAndOtherEventsVary() {
        var d = design("sphere",.1);
        long seed = 0x123456789L;
        assertEquals(sample(d,seed),sample(d,seed));
        assertNotEquals(sample(d,seed),sample(d,seed+1));
        assertEquals(positions(new WillowLaunch(d,new LayeredBurst(d,0))),sample(d,d.seed()));
        assertNotEquals(positions(new WillowLaunch(1)),positions(new WillowLaunch(2)));
    }

    @Test void seededDriftPreservesBothEndsAndStrandSpacing() {
        for (var kind:ShellDesign.Path.values()) {
            var lift=new ShellDesign.Launch(68,28,"auto",1,kind,3,2);
            var a=new LiftPath(lift,1);
            var b=new LiftPath(lift,1);
            var c=new LiftPath(lift,2);
            for (boolean z:List.of(false,true)) {
                assertEquals(0f,a.offset(0,z,1));
                assertEquals(0f,a.offset(lift.ticks(),z,1));
                assertNotEquals(a.offset(24,z,1),c.offset(24,z,1));
                for (float t=0;t<lift.ticks();t+=.25f) {
                    float x=a.offset(t,z,1);
                    assertEquals(x,b.offset(t,z,1));
                    assertTrue(Math.abs(x-lift.offset(t,z))<.63f);
                    assertEquals(2*lift.offset(t,z),x-a.offset(t,z,-1),.00001f);
                }
            }
        }
    }

    private static List<Float> geometry(ShellDesign design,long seed) {
        var points=new ArrayList<Float>();
        new LayeredBurst(design,0,seed).sampleAt(6.25f,(x,y,z,a,b,c,r,rgb,e)->{
            points.add(x); points.add(y); points.add(z);
        });
        assertFalse(points.isEmpty());
        return points;
    }

    @Test void zeroJitterKeepsGeometricTrajectory() {
        for (String shape : List.of("ring","cross","sphere")) {
            var d = design(shape,0);
            assertEquals(geometry(d,1),geometry(d,2));
        }
    }
}
