package com.tozyx.skybloom.client;

import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.engine.ShellDesign;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.tozyx.skybloom.client.UiText.tr;

/** Read-only designs shared by network playback and the editor. */
public final class BundledFireworks {
    private BundledFireworks() {}

    public static final List<String> IDS = List.of("peony", "saturn", "senrin", "crossette", "aurora", "sunburst", "stardust",
        "golden_willow", "kamuro", "silver_crown", "bees", "color_chrysanthemum");

    public static ShellDesign read(String id) throws IOException {
        if (!IDS.contains(id)) throw new IOException(tr("library.unknown"));
        try (var input=BundledFireworks.class.getResourceAsStream("/assets/"+SkyBloom.ID+"/fireworks/"+id+".json")) {
            if (input==null) throw new IOException(tr("library.missing")+id);
            return ShellDesign.parse(new String(input.readAllBytes(),StandardCharsets.UTF_8));
        }
    }
}
