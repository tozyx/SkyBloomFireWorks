package com.tozyx.skybloom.client.config;

import com.tozyx.skybloom.engine.Effect;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class PerformanceConfigTest {
    @Test void diagnosticsFollowLoaderUnlessExplicitlySet(@TempDir Path dir) throws IOException {
        var file = dir.resolve("performance.json");
        var config = new PerformanceConfig();
        try {
            ClientDiagnostics.initialize(false);
            assertFalse(config.diagnostics());
            ClientDiagnostics.initialize(true);
            assertTrue(config.diagnostics());
            config.save(file);
            ClientDiagnostics.initialize(false);
            assertFalse(PerformanceConfig.read(file).diagnostics());
            config.debug = true;
            config.save(file);
            assertTrue(PerformanceConfig.read(file).diagnostics());
            ClientDiagnostics.initialize(true);
            config.debug = false;
            assertFalse(config.copy().diagnostics());
        } finally {
            ClientDiagnostics.initialize(false);
        }
    }

    @Test void defaultsPresetsAndAtomicSave(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("skybloom/performance.json");
        var config = PerformanceConfig.read(file);
        assertTrue(config.adaptive);
        assertEquals(PerformanceConfig.Warmup.OFF,config.warmup());
        config.warmup=PerformanceConfig.Warmup.SMART;
        config.save(file);
        assertEquals(PerformanceConfig.Warmup.SMART,PerformanceConfig.read(file).warmup());
        assertEquals(PerformanceConfig.AUTO, config.target);
        config.save(file);
        assertEquals(PerformanceConfig.AUTO, PerformanceConfig.read(file).target);
        config.target = 60;
        config.save(file);
        assertEquals(60, PerformanceConfig.read(file).target);
        config.adaptive = false;
        config.save(file);
        assertFalse(PerformanceConfig.read(file).adaptive);
        assertEquals(2,config.preset());
        assertEquals(Effect.Detail.FULL,config.detail(0));
        config.adaptive = true;
        config.target = 90;
        for (int i=0;i<4;i++) {
            config.preset(i);
            assertEquals(i,config.preset());
            config.save(file);
            var loaded = PerformanceConfig.read(file);
            assertEquals(i,loaded.preset());
            assertTrue(loaded.adaptive);
            assertEquals(90,loaded.target);
            assertTrue(loaded.reflection(2)<=loaded.reflection(0));
        }
        var draft = config.copy();
        draft.instances = -1;
        assertThrows(IOException.class,()->draft.save(file));
        assertEquals(1048576,PerformanceConfig.read(file).instances);
        assertEquals(1048576,config.instances);
    }

}
