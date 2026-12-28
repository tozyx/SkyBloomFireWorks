package com.tozyx.skybloom.client;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static com.tozyx.skybloom.client.PerformanceConfig.Warmup.*;
import static com.tozyx.skybloom.client.WarmupPlan.Action.*;

class StartupTest {
    @TempDir Path dir;
    private static final long MS = 1000000L;

    @Test void delayAndRecovery() {
        var plan = new WarmupPlan();
        plan.enter(0,SMART);
        for (int i=1;i<500;i++) assertEquals(NONE,plan.step(i*10*MS,SMART,true,false,false));
        assertEquals(SPARK_PROGRAM,plan.step(5000*MS,SMART,true,false,false));
        for (int i=501;i<508;i++) assertEquals(NONE,plan.step(i*10*MS,SMART,true,false,false));
        assertEquals(ENVIRONMENT_PROGRAM,plan.step(5080*MS,SMART,true,false,false));
        assertEquals(NONE,plan.step(5200*MS,SMART,true,false,false));
        for (int i=521;i<595;i++) assertEquals(NONE,plan.step(i*10*MS,SMART,true,false,false));
        assertEquals(NONE,plan.step(5950*MS,SMART,true,false,true));
        assertEquals(CPU,plan.step(5960*MS,SMART,true,false,false));
        assertEquals(NONE,plan.step(5970*MS,SMART,true,true,false));
        for (int i=598;i<897;i++) assertEquals(NONE,plan.step(i*10*MS,SMART,true,false,false));
        assertEquals(CPU,plan.step(8970*MS,SMART,true,false,false));
        assertEquals(NONE,plan.step(8980*MS,SMART,false,false,false));
    }

    @Test void oldConfigAndOff() throws Exception {
        var file = dir.resolve("performance.json");
        Files.writeString(file,"{}");
        var config = PerformanceConfig.read(file);
        assertEquals(SMART,config.warmup);
        config.warmup = OFF;
        config.save(file);
        assertEquals(OFF,PerformanceConfig.read(file).warmup);
        var plan = new WarmupPlan();
        plan.enter(0,OFF);
        for (int i=1;i<1000;i++) assertEquals(NONE,plan.step(i*10*MS,OFF,true,false,false));
    }

    @Test void automaticAndEarlyFlush() throws Exception {
        for (int duration : new int[]{30000,100}) {
            var folder = dir.resolve(""+duration);
            var log = new StartupLog(folder,Runnable::run);
            var warm = new RenderWarmup(OFF);
            log.enter(0);
            for (int i=0;i<=duration;i+=10) log.frame(i*MS,i!=30,0,warm,NONE,0,0);
            if (duration<30000) log.finish();
            try (var files = Files.list(folder)) {
                var csv = files.sorted().toList();
                assertEquals(2,csv.size());
                var seconds = Files.readAllLines(csv.get(0));
                assertEquals(duration==100 ? 2 : 31,seconds.size());
                assertTrue(seconds.get(1).startsWith(duration==100 ? "0,8,2,100.0," : "0,98,2,100.0,"));
                assertEquals(duration/10+1,Files.readAllLines(csv.get(1)).size());
            }
        }
    }
}
