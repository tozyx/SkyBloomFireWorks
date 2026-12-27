package com.tozyx.skybloom.client;

import com.tozyx.skybloom.engine.ShellDesign;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.io.IOException;

public final class DesignerFiles {
    private DesignerFiles() {}
    public static Path file(String id) {
        if (!id.matches("[a-z0-9_-]{1,64}") || id.matches("(con|aux|prn|nul|com[0-9]|lpt[0-9])"))
            throw new IllegalArgumentException("ID: a-z, 0-9, _ or -");
        return DesignLibrary.folder().resolve(id + ".json");
    }

    public static ShellDesign read(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !path.toString().endsWith(".json"))
            throw new IOException("JSON file not found");
        try (var input = Files.newInputStream(path)) {
            byte[] data = input.readNBytes(262145);
            if (data.length > 262144) throw new IOException("Maximum size 256 KiB");
            String text = new String(data, StandardCharsets.UTF_8);
            return ShellDesign.parse(text.startsWith("\ufeff") ? text.substring(1) : text);
        }
    }

    public static void write(Path path, ShellDesign design, boolean replace) throws IOException {
        byte[] data = design.toJson().getBytes(StandardCharsets.UTF_8);
        if (data.length > 262144) throw new IOException("Maximum size 256 KiB");
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), "skybloom-", ".tmp");
        try {
            Files.write(temp,data);
            if (!replace) Files.move(temp,path);
            else {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Invalid target");
                try {
                    Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
