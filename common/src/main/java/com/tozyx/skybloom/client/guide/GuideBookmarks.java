package com.tozyx.skybloom.client.guide;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;

/** Store stable article IDs. Only player-designed shells need a local snapshot. */
final class GuideBookmarks {
    record Bookmark(String key,String title,String design) {}
    private static final Gson JSON=new Gson();
    static final GuideBookmarks INSTANCE=new GuideBookmarks();
    private final Path file=Minecraft.getInstance().gameDirectory.toPath().resolve("config/skybloom/bookmarks.json");
    final LinkedHashMap<String,Bookmark> entries=new LinkedHashMap<>();

    private GuideBookmarks() {
        if (!Files.isRegularFile(file)) return;
        try {
            for (var entry:JSON.fromJson(Files.readString(file),Bookmark[].class)) {
                if (entry!=null && entry.key()!=null) entries.put(entry.key(),entry);
            }
        } catch (IOException | RuntimeException error) {
            LogUtils.getLogger().warn("Cannot load guide bookmarks",error);
        }
    }

    boolean toggle(String key,String title,String design) {
        var next=new LinkedHashMap<>(entries);
        if (next.remove(key)==null) next.putFirst(key,new Bookmark(key,design==null?null:title,design));
        try {
            Files.createDirectories(file.getParent());
            var temp=file.resolveSibling("bookmarks.json.tmp");
            Files.writeString(temp,JSON.toJson(next.values()));
            Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
            entries.clear();
            entries.putAll(next);
            return true;
        } catch (IOException error) {
            LogUtils.getLogger().warn("Cannot save guide bookmarks",error);
            return false;
        }
    }
}
