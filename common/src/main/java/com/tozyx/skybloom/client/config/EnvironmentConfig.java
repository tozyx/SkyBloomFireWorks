package com.tozyx.skybloom.client.config;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import net.minecraft.client.Minecraft;

/** Per-client environment controls. Read when playback starts, never in a draw call. */
public record EnvironmentConfig(float reflectionBrightness, float groundLightRadius, float cloudLightAngle) {
    static final EnvironmentConfig DEFAULT = new EnvironmentConfig(1,165,68);

    public float cloudCos() { return (float)Math.cos(Math.toRadians(cloudLightAngle)); }

    public static EnvironmentConfig load() {
        Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("config/skybloom/environment.json");
        try {
            return read(file);
        } catch (Exception ex) {
            LogUtils.getLogger().warn("Cannot load {}. Using default environment settings.",file,ex);
            return DEFAULT;
        }
    }

    static EnvironmentConfig read(Path file) throws java.io.IOException {
        if (Files.notExists(file)) {
            Files.createDirectories(file.getParent());
            Files.writeString(file,new GsonBuilder().setPrettyPrinting().create().toJson(DEFAULT)+"\n",
                StandardOpenOption.CREATE_NEW);
            return DEFAULT;
        }
        var json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        if (!Set.of("reflectionBrightness","groundLightRadius","cloudLightAngle").containsAll(json.keySet()))
            throw new IllegalArgumentException("Unknown environment setting");
        return new EnvironmentConfig(value(json,"reflectionBrightness",DEFAULT.reflectionBrightness,8),
            value(json,"groundLightRadius",DEFAULT.groundLightRadius,512),
            value(json,"cloudLightAngle",DEFAULT.cloudLightAngle,180));
    }

    private static float value(JsonObject object,String key,float fallback,float max) {
        if (!object.has(key)) return fallback;
        var element = object.get(key);
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            double v = element.getAsDouble();
            if (v >= 0 && v <= max) return (float)v;
        }
        throw new IllegalArgumentException(key + " must be in [0, " + max + "]");
    }
}

