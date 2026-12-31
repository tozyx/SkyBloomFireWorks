package com.tozyx.skybloom.client.editor;

import com.tozyx.skybloom.engine.DesignSession;
import com.tozyx.skybloom.item.ShellData;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static com.tozyx.skybloom.client.editor.PresetLibrary.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class PresetLibraryTest {
    @TempDir Path root;

    @Test void savesIndependentSnapshots() throws Exception {
        var library=new PresetLibrary(root);
        var layer=library.layer("@stardust");
        library.save(LAYER,"星屑",layer,false);
        library.save(COLORS,"星屑",layer,false);
        var directory=root.resolve("schematics").resolve(com.tozyx.skybloom.SkyBloom.ID);
        assertTrue(java.nio.file.Files.isRegularFile(directory.resolve("templates/星屑.json")));
        assertTrue(java.nio.file.Files.isRegularFile(directory.resolve("palettes/星屑.json")));
        var reopened=new PresetLibrary(root);
        assertEquals(layer,reopened.layer("星屑"));
        assertEquals(layer.colors(),reopened.colors("星屑").stops());
        assertThrows(IllegalArgumentException.class,()->library.path(LAYER,"../bad"));
        assertThrows(java.io.IOException.class,()->library.save(LAYER,"星屑",layer,false));
    }

    @Test void hiddenParentKeepsChildrenAndSurvivesCrafting() throws Exception {
        var session=new DesignSession(DesignSession.blank());
        var layer=new PresetLibrary(root).layer("@stardust");
        session.applyTemplate(layer,DesignSession.Placement.REPLACE);
        int total=session.burst().capacity();
        session.toggleHidden(0);
        assertTrue(session.burst().capacity()>0);
        assertTrue(session.burst().capacity()<total);
        assertEquals(total,session.burst().reserved());
        var restored=ShellData.design(ShellData.of(session.design()).json());
        assertTrue(restored.layers().getFirst().hidden());
        assertEquals(layer.child(),restored.layers().getFirst().child());
        session.undo();
        assertEquals(layer,session.row().layer());
    }

    @Test void templateAsFirstChildCreatesOneGroup() throws Exception {
        var session=new DesignSession(DesignSession.blank());
        var library=new PresetLibrary(root);
        session.applyTemplate(library.layer("@bees"),DesignSession.Placement.CHILD);
        var parent=session.design().layers().getFirst();
        assertEquals(1,parent.child().pointCount(parent.count()));
        var colors=library.colors("@moon");
        session.applyColors(colors.stops(),colors.gradient());
        assertEquals(colors.stops(),session.row().layer().colors());
        assertEquals(parent.colors(),session.design().layers().getFirst().colors());
    }
}
