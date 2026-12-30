package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SparklerSprayTest {
    @Test void coatingRecedesToWireGrip() {
        assertEquals(300,SparklerSpray.BURN);
        assertEquals(1f,SparklerSpray.length(0));
        assertEquals(.5f,SparklerSpray.length(150));
        assertEquals(0f,SparklerSpray.length(300));
        assertEquals(0f,SparklerSpray.intensity(300));
    }

    @Test void sprayHasBoundedLifetimesAndStopsAtBurnout() {
        int[] counts=new int[2];
        SparklerSpray.Sink sink=(age,x,y,z,dx,dy,width,rgb,alpha)->{
            assertTrue(age>=0 && age<9);
            assertTrue(Float.isFinite(x+y+z+dx+dy));
            assertTrue(width>0 && alpha>=0 && alpha<=1);
            counts[dx==0 && dy==0?0:1]++;
        };
        for (int t=0;t<300;t++) SparklerSpray.sample(t,42,56,sink);
        assertTrue(counts[0]>0 && counts[1]>0);
        int before=counts[0]+counts[1];
        SparklerSpray.sample(300,42,56,sink);
        assertEquals(before,counts[0]+counts[1]);
    }

    @Test void burstsStayWithinTheInstanceBudgetAndDropOutAtDistance() {
        int[] emitted=new int[2];
        SparklerSpray.Sink sink=(age,x,y,z,dx,dy,width,rgb,alpha)->{
            emitted[0]++;
            if (rgb==0xfff8d0) emitted[1]++;
        };
        for (int count:new int[]{6,16,32,56}) {
            emitted[1]=0;
            for (int frame=0;frame<1200;frame++) {
                emitted[0]=0;
                SparklerSpray.sample(frame*.25f,42,count,sink);
                assertTrue(emitted[0]<=count*SparklerSpray.MAX_PER_SPARK);
            }
            assertEquals(count>=10,emitted[1]>0);
        }
    }
}
