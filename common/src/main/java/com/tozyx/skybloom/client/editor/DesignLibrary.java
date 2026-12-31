package com.tozyx.skybloom.client.editor;

import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.client.BundledFireworks;
import com.tozyx.skybloom.client.config.EnvironmentConfig;
import com.tozyx.skybloom.client.render.Preview;
import com.tozyx.skybloom.engine.ShellDesign;
import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class DesignLibrary {
    static final Path FIREWORKS = PresetLibrary.DIRECTORY.resolve("fireworks");

    static Path folder() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve(FIREWORKS);
    }

    public static void initialize() {
        EnvironmentConfig.load();
        try {
            Files.createDirectories(folder());
        } catch (IOException e) {
            LogUtils.getLogger().warn("Cannot create fireworks directory", e);
        }
    }

    // Localize packaged designs only. Saved designs always retain the author's name.
    public static ShellDesign localized(String id) throws IOException {
        var d=BundledFireworks.read(id);
        String key="gui.skybloom.firework."+id;
        String name=net.minecraft.locale.Language.getInstance().getOrDefault(key,d.name());
        return new ShellDesign(d.version(),name,d.seed(),d.layers(),d.flash(),d.launch(),d.launchSmoke(),d.burstSmoke(),d.casing(),d.paper());
    }

    static ShellDesign read(String id) throws IOException {
        if (id.startsWith("@")) return localized(id.substring(1));
        var file=DesignerFiles.file(id);
        if (BundledFireworks.IDS.contains(id) && Files.notExists(file,LinkOption.NOFOLLOW_LINKS)) return localized(id);
        return DesignerFiles.read(file);
    }

    private static TreeSet<String> userIds() {
        var ids = new TreeSet<String>();
        try (var files = Files.list(folder())) {
            files.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                .map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json"))
                .map(n -> n.substring(0, n.length()-5)).filter(DesignerFiles::validName).forEach(ids::add);
        } catch (IOException e) {
            LogUtils.getLogger().warn("Cannot list firework designs", e);
        }
        return ids;
    }

    static List<String> imports() {
        var names=new java.util.ArrayList<>(userIds());
        for (String id:BundledFireworks.IDS) names.add("@"+id);
        return List.copyOf(names);
    }

    public static List<String> ids() {
        var ids=userIds();
        for (String id:BundledFireworks.IDS) if (!ids.add(id)) ids.add("@"+id);
        return List.copyOf(ids);
    }

    private static void message(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(Component.literal("[").append(Component.translatable("itemGroup.skybloom.main")).append("] " + text), false);
    }

    public static int list() {
        message(FIREWORKS + "  " + String.join(", ", ids()));
        return 1;
    }

    public static int fire(String id) {
        try {
            return Preview.fire(read(id));
        } catch (IOException | RuntimeException ex) {
            message(id + " - " + ex.getMessage());
            LogUtils.getLogger().warn("Cannot launch {}", id, ex);
            return 0;
        }
    }
}
