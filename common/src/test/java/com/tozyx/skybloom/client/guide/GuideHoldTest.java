package com.tozyx.skybloom.client.guide;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuideHoldTest {
    @Test void interpolatesAndShowsAFullBarBeforeOpening() {
        var hold=new GuideHold();
        assertFalse(hold.tick(true));
        assertTrue(hold.visible(.5f)>hold.visible(0));
        assertTrue(hold.visible(.5f)<hold.visible(1));
        for (int i=1;i<11;i++) assertFalse(hold.tick(true));
        assertEquals(1f,hold.visible(1));
        assertTrue(hold.tick(true));
    }

    @Test void releasingNeverOpensAndChangingTargetClearsProgress() {
        var hold=new GuideHold();
        for (int i=0;i<6;i++) hold.tick(true);
        float end=hold.visible(1);
        assertFalse(hold.tick(false));
        assertEquals(end,hold.visible(0));
        assertTrue(hold.visible(1)<end);
        assertTrue(hold.visible(1)>0);
        hold.reset();
        assertTrue(hold.empty());
        assertEquals(0f,hold.visible(.5f));
        for (int i=0;i<11;i++) hold.tick(true);
        for (int i=0;i<25;i++) assertFalse(hold.tick(false));
        assertTrue(hold.empty());
    }
}
