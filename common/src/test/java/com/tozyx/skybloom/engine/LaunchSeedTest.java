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

    @Test void zeroJitterKeepsGeometricTrajectory() {
        for (String shape : List.of("ring","cross","sphere")) {
            var d = design(shape,0);
            assertEquals(sample(d,1),sample(d,2));
        }
    }
}
