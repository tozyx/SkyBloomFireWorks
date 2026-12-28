package com.tozyx.skybloom.client.render;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class FrameLogTest {
    private static FrameLog.Sample sample(int shells, long ms) {
        var row = new FrameLog.Sample();
        row.shells = shells;
        row.duration = ms * 1_000_000;
        return row;
    }

    @Test void separatesBaselineAndAveragesSlowestFrameTimes() {
        var rows = new ArrayList<FrameLog.Sample>();
        rows.add(sample(0, 5));
        for (int i=0; i<998; i++) rows.add(sample(16, 10));
        rows.add(sample(16, 20));
        rows.add(sample(16, 100));
        String csv = FrameLog.summary(rows);
        assertTrue(csv.contains("baseline,1,200.00,200.00,200.00,5.0,0,0"));
        assertTrue(csv.contains("active,1000,99.01,50.00,10.00,100.0,1,16"));
    }

    @Test void writesOnlyRecentBaselineAndFlushesAtStop(@TempDir Path directory) throws Exception {
        try (var log = new FrameLog(directory)) {
            log.accept(sample(0, 20));
            var recent = sample(0, 10);
            recent.start = 4_000_000_000L;
            log.accept(recent);
            var row = sample(5, 15);
            row.start = recent.start+recent.duration;
            log.accept(row);
        }
        try (var files = Files.list(directory)) {
            var paths = files.toList();
            assertEquals(2,paths.size());
            var frames = Files.readAllLines(paths.stream().filter(f -> f.toString().endsWith("-frames.csv")).findFirst().orElseThrow());
            assertEquals(3,frames.size());
            assertTrue(frames.get(2).startsWith("10.0,15.0,0,"));
            assertEquals(frames.getFirst().split(",",-1).length,frames.get(2).split(",",-1).length);
            assertTrue(frames.getFirst().contains("display_age_ms"));
            assertTrue(frames.getFirst().contains("job_cpu_ms"));
        }
    }
}
