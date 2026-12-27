package com.tozyx.skybloom.client;

import com.tozyx.skybloom.engine.DesignSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;

class DesignerFilesTest {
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
