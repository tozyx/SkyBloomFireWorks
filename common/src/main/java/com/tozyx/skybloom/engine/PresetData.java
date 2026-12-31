package com.tozyx.skybloom.engine;

import com.tozyx.skybloom.SkyBloom;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Bundled shell data, also available on a dedicated server without client classes. */
public final class PresetData {
    private PresetData() {}

    public static ShellDesign read(String id) throws IOException {
        if (!id.matches("[a-z0-9_]+")) throw new IOException("Invalid preset");
        try (var input=PresetData.class.getResourceAsStream("/assets/"+SkyBloom.ID+"/fireworks/"+id+".json")) {
            if (input==null) throw new IOException("Missing preset "+id);
            return ShellDesign.parse(new String(input.readAllBytes(),StandardCharsets.UTF_8));
        }
    }
}
