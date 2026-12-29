package com.tozyx.skybloom.gameplay;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/** Server thread only. Reload replaces the complete configuration or keeps the previous one. */
public final class GameplayConfig {
    private static GameplayConfig current = new GameplayConfig();
    private static Path file;

    public String mode = "standard";
    public boolean requireFireworkTable = true;
    public boolean consumeMaterials = true;
    public boolean enableResearch = true;
    public RankRules rankRequirements = RankRules.DEFAULT;
    public boolean enableStatistics = true;
    public double materialCostMultiplier = 1;
    public boolean enableSaltBoiling = true;
    public int saltBoilingTicks = 400;
    public int saltYield = 2;
    public int coastalSaltYield = 3;

    public static GameplayConfig get() { return current; }
    public boolean table() { return requireFireworkTable && !mode.equals("free"); }
    public boolean research() { return enableResearch && !mode.equals("free") && !mode.equals("light"); }
    public double cost() {
        if (!consumeMaterials || mode.equals("free")) return 0;
        return materialCostMultiplier * (mode.equals("expert") ? 2 : 1);
    }

    public static void start(Path configDir) {
        file = configDir.resolve("skybloom/gameplay.json");
        current = new GameplayConfig();
        reload();
    }

    public static boolean reload() {
        var gson = new GsonBuilder().setPrettyPrinting().create();
        try {
            Files.createDirectories(file.getParent());
            if (Files.notExists(file)) Files.writeString(file,gson.toJson(new GameplayConfig()) + System.lineSeparator());
            var next = gson.fromJson(Files.readString(file),GameplayConfig.class);
            if (next == null || next.rankRequirements == null || next.mode == null || !Set.of("standard","light","free","expert").contains(next.mode)
                || !(next.materialCostMultiplier >= .01 && next.materialCostMultiplier <= 16)
                || next.saltBoilingTicks < 20 || next.saltBoilingTicks > 72000
                || next.saltYield < 1 || next.saltYield > 64
                || next.coastalSaltYield < 1 || next.coastalSaltYield > 64)
                throw new IllegalArgumentException("Invalid gameplay settings");
            current = next;
            return true;
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().error("Cannot load {}",file,e);
            return false;
        }
    }
}
