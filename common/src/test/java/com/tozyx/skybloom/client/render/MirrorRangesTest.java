package com.tozyx.skybloom.client.render;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MirrorRangesTest {
    @Test void preservesSmokeOffsetMergesNeighborsAndIncludesCrossingRibbons() {
        var ranges = new MirrorRanges();
        for (int i=0; i<4; i++) {
            ranges.begin(33+i);
            float x = i>=2 ? 30 : 0;
            ranges.add(x,0,-10,i==3?-30:x,0,-10,.1f);
        }
        var proj = new Matrix4f().perspective(1,1,.1f,100);
        var mirror = new Matrix4f().scale(1,-1,1);
        assertEquals(3,ranges.select(mirror,proj,720));
        assertEquals(2,ranges.ranges);
        assertEquals(33,ranges.start[0]);
        assertEquals(2,ranges.count[0]);
        assertEquals(36,ranges.start[1]);
        assertEquals(0,ranges.select(mirror.translate(0,40,0),proj,720));
        ranges.clear();
        assertEquals(0,ranges.select(new Matrix4f(),proj,720));
    }
}
