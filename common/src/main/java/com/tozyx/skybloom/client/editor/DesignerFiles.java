package com.tozyx.skybloom.client.editor;

import com.tozyx.skybloom.engine.ShellDesign;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

import static com.tozyx.skybloom.client.UiText.tr;

public final class DesignerFiles {
    private DesignerFiles() {}
    static boolean validName(String id) {
        return id.matches("[\\p{L}\\p{N} _()-]{1,80}") && id.equals(id.strip())
            && !id.matches("(?i)con|aux|prn|nul|com[0-9]|lpt[0-9]");
    }

    public static Path file(String id) {
        if (!validName(id)) throw new IllegalArgumentException(tr("file.invalid"));
        return DesignLibrary.folder().resolve(id + ".json");
    }

    public static ShellDesign read(Path path) throws IOException {
        return ShellDesign.parse(readText(path));
    }

    static String readText(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !path.toString().endsWith(".json"))
            throw new IOException(tr("file.missing"));
        try (var input = Files.newInputStream(path)) {
            byte[] data = input.readNBytes(262145);
            if (data.length > 262144) throw new IOException(tr("file.size"));
            String text = new String(data, StandardCharsets.UTF_8);
            return text.startsWith("\ufeff") ? text.substring(1) : text;
        }
    }

    public static void write(Path path, ShellDesign design, boolean replace) throws IOException {
        writeText(path,design.toJson(),replace);
    }

    static void writeText(Path path,String text,boolean replace) throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        if (data.length > 262144) throw new IOException(tr("file.size"));
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), "skybloom-", ".tmp");
        try {
            Files.write(temp,data);
            if (!replace) Files.move(temp,path);
            else {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException(tr("file.target"));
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
