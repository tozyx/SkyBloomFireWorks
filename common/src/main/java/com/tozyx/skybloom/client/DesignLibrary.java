package com.tozyx.skybloom.client;


import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import java.io.IOException;
import java.nio.file.*;

import java.util.List;
import java.util.TreeSet;

public final class DesignLibrary {
    public static final List<String> EXAMPLES = List.of("peony", "saturn", "senrin", "crossette");
    private static final String ID = "[a-z0-9_-]{1,64}";


    static Path folder() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config/skybloom/shells");
    }

    public static void installExamples() {
        EnvironmentConfig.load();
        try {
            Files.createDirectories(folder());
            for (String id : EXAMPLES) {
                Path target = folder().resolve(id + ".json");
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) continue;
                try (var input = DesignLibrary.class.getResourceAsStream("/assets/skybloom/shells/" + id + ".json")) {
                    if (input == null) throw new IOException("Missing example " + id);
                    Files.copy(input, target);
                }
            }
        } catch (IOException e) {
            LogUtils.getLogger().warn("Could not install SkyBloom examples", e);
        }
    }

    public static List<String> ids() {
        var ids = new TreeSet<String>();
        try (var files = Files.list(folder())) {
            files.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                .map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json"))
                .map(n -> n.substring(0, n.length()-5)).filter(n -> n.matches(ID)).forEach(ids::add);
        } catch (IOException e) {
            LogUtils.getLogger().warn("Cannot list firework designs", e);
        }
        return List.copyOf(ids);
    }

    private static void message(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[SkyBloom] " + text), false);
    }

    public static int list() {
        installExamples();
        message("config/skybloom/shells/  " + String.join(", ", ids()));
        return 1;
    }

    public static int fire(String id) {
        try {
            return Preview.launchDesign(DesignerFiles.read(DesignerFiles.file(id)));
        } catch (IOException | RuntimeException ex) {
            message(id + ".json - " + ex.getMessage());
            LogUtils.getLogger().warn("Cannot launch {}", id, ex);
            return 0;
        }
    }
}
