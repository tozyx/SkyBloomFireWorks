package com.tozyx.skybloom.client.editor;

import com.tozyx.skybloom.client.BundledFireworks;
import com.tozyx.skybloom.engine.DesignSession;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class DesignerFilesTest {
    @Test void projectNamesAndBundledResources() throws Exception {
        assertTrue(DesignerFiles.validName("球星 (A2)"));
        assertFalse(DesignerFiles.validName("../file"));
        assertFalse(DesignerFiles.validName("@saturn"));
        assertFalse(DesignerFiles.validName("CON"));
        for (String id:BundledFireworks.IDS) {
            var design=DesignLibrary.read("@"+id);
            assertTrue(DesignerFiles.validName(design.name()));
        }
    }

    @Test void exportRoundTripAndOverwrite(@TempDir Path dir) throws Exception {
        var file=dir.resolve("design.json");
        var design=DesignSession.blank();
        DesignerFiles.write(file,design,false);
        assertEquals(design,DesignerFiles.read(file));
        var session=new DesignSession(design);
        session.edit(DesignSession.Action.CHILD);
        assertThrows(FileAlreadyExistsException.class,()->DesignerFiles.write(file,session.design(),false));
        assertEquals(design,DesignerFiles.read(file));
        DesignerFiles.write(file,session.design(),true);
        assertEquals(session.design(),DesignerFiles.read(file));
        Files.write(file,new byte[262145]);
        assertThrows(java.io.IOException.class,()->DesignerFiles.read(file));
    }
}
