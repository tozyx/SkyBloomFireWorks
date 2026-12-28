package com.tozyx.skybloom.client.config;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class EnvironmentConfigTest {
    @Test void createAndReload(@TempDir Path dir) throws Exception {
        var p=dir.resolve("skybloom/environment.json");
        assertEquals(EnvironmentConfig.DEFAULT,EnvironmentConfig.read(p));
        assertEquals(EnvironmentConfig.DEFAULT,EnvironmentConfig.read(p));
        Files.writeString(p,"{\"cloudLightAngle\":0,\"reflectionBrightness\":2.5}");
        var updated=EnvironmentConfig.read(p);
        assertEquals(2.5f,updated.reflectionBrightness());
        assertEquals(1f,updated.cloudCos());
        assertEquals(165,updated.groundLightRadius());
        Files.writeString(p,"{\"groundLightRadius\":-1}");
        assertThrows(IllegalArgumentException.class,()->EnvironmentConfig.read(p));
        assertEquals("{\"groundLightRadius\":-1}",Files.readString(p));
    }
}

