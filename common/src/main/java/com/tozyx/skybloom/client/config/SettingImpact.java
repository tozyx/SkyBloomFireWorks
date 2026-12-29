package com.tozyx.skybloom.client.config;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import java.util.Locale;

/** Relative sensitivity under load, shared by the standalone screen and Sodium. */
public enum SettingImpact {
    LOW(ChatFormatting.GREEN), MEDIUM(ChatFormatting.YELLOW),
    HIGH(ChatFormatting.GOLD), VARIES(ChatFormatting.GRAY);

    private final ChatFormatting color;
    SettingImpact(ChatFormatting color) { this.color = color; }

    public static SettingImpact forKey(String key) {
        return switch (key) {
            case "preset", "shells", "budget", "adaptive", "trails", "reflection" -> HIGH;
            case "smoke", "embers", "debug" -> MEDIUM;
            case "flash" -> LOW;
            case "target", "warmup" -> VARIES;
            default -> throw new IllegalArgumentException(key);
        };
    }

    Component tooltip(String key) {
        String prefix = "gui.skybloom.settings.";
        return Component.translatable(prefix + key + "_hint")
            .append("\n\n")
            .append(Component.translatable(prefix + "impact").withStyle(ChatFormatting.GRAY))
            .append(Component.translatable(prefix + "impact_" + name().toLowerCase(Locale.ROOT)).withStyle(color));
    }
}
