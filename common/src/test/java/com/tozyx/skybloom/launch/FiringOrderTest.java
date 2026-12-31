package com.tozyx.skybloom.launch;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FiringOrderTest {
    @Test void resumePreservesTheSavedShuffleAndSkipsEmptySlots() {
        int[] saved={8,12,3,2,9,0};
        int mask=(1<<12)|(1<<2);
        assertArrayEquals(new int[]{12,2},FiringOrder.RANDOM.remaining(saved,mask));
        assertArrayEquals(new int[]{8,12,3,2},FiringOrder.ROW.remaining(saved,mask));
    }

    @Test void legacySalvoFallsBackToRow() {
        assertEquals(FiringOrder.ROW,FiringOrder.from(4));
        assertEquals(FiringOrder.RANDOM,FiringOrder.from(3));
    }
}
