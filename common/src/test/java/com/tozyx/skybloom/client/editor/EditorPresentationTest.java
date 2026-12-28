package com.tozyx.skybloom.client.editor;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EditorPresentationTest {
    @Test void editorUsesWholePixelsAndKeepsRoomForTheTimeline() {
        assertEquals(2,DesignerScreen.pixelScale(1920,1012,1));
        assertEquals(2,DesignerScreen.pixelScale(854,480,2));
        assertEquals(1,DesignerScreen.pixelScale(640,360,1));
        assertEquals(3,DesignerScreen.pixelScale(1920,1080,3));
        assertEquals(4,DesignerScreen.pixelScale(3840,2160,1));
    }

    @Test void evenGuiScaleKeepsHalfUnitGlyphPixelsAligned() {
        assertEquals(4,DesignerScreen.pixelScale(1920,1012,4));
        assertEquals(4,DesignerScreen.pixelScale(1920,1080,4));
        assertEquals(4,DesignerScreen.pixelScale(1680,960,4));
        assertEquals(2,DesignerScreen.pixelScale(1679,960,4));
        assertEquals(2,DesignerScreen.pixelScale(1680,959,4));
        assertEquals(2,DesignerScreen.pixelScale(1600,900,4));
        assertEquals(1,DesignerScreen.pixelScale(640,360,4));
    }

    private JsonObject language(String locale) throws IOException {
        try (var input=getClass().getResourceAsStream("/assets/skybloom/lang/"+locale+".json")) {
            assertNotNull(input);
            return JsonParser.parseString(new String(input.readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test void translationsHaveMatchingPlaceholders() throws IOException {
        var english=language("en_us");
        var chinese=language("zh_cn");
        assertEquals(english.keySet(),chinese.keySet());
        for (String key:english.keySet()) {
            String en=english.get(key).getAsString(), zh=chinese.get(key).getAsString();
            assertFalse(en.isBlank() || zh.isBlank(),key);
            assertEquals(en.split("%s",-1).length,zh.split("%s",-1).length,key);
        }
    }
}
