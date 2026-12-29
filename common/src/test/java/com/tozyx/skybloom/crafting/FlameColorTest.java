package com.tozyx.skybloom.crafting;

import com.tozyx.skybloom.engine.ShellDesign;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.tozyx.skybloom.crafting.FlameColor.*;

class FlameColorTest {
    @Test void primarySkipsWhiteFlashesAndFadingEmbers() {
        assertEquals(YELLOW, primary(List.of("#FFFADA","#FFDB68","#FFAE32","#EB6220","#782809")));
        assertEquals(WHITE, primary(List.of("#FFFFFF","#E6F6FF","#B5DCFF","#94AFFF","#5869A2")));
        assertEquals(GREEN, primary(List.of("#FFFFFF","#00FF88")));
    }

    @Test void bandCountsVisibleChildrenAndUsesTheFirstShiftColor() {
        var d=ShellDesign.parse("""
            {"version":1,"name":"Band","layers":[
                {"shape":"ring","count":25,"speed":1,"colors":["#FFFFFF","#009955"]},
                {"shape":"sphere","hidden":true,"count":100,"speed":1,"colors":["#FFFF00","#FFBB00"],
                 "child":{"at":10,"every":10,"layers":[
                    {"shape":"sphere","count":3,"speed":1,"star":"colorShift","colors":["#9867DA","#1155CC"]}
                 ]}}
            ]}
            """);
        assertEquals(0x9867da,bandRgb(d));
        var firstOnly=ShellDesign.parse("""
            {"version":1,"name":"Band","layers":[
                {"shape":"ring","count":25,"speed":1,"colors":["#FFFFFF","#009955"]}
            ]}
            """);
        assertEquals(0x009955,bandRgb(firstOnly));
    }

    @Test void palette() {
        assertEquals(RED, of("#FF5678"));
        assertEquals(ORANGE, of("#FFAA00"));
        assertEquals(YELLOW, of("#FFD700"));
        assertEquals(GREEN, of("#45EA58"));
        assertEquals(CYAN, of("#00FFFF"));
        assertEquals(BLUE, of("#00CCFF"));
        assertEquals(PURPLE, of("#AA33FF"));
        assertEquals(WHITE, of("#FFFFFF"));
    }
}
