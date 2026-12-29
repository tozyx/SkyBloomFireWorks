package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.tozyx.skybloom.engine.DesignSession.Action.*;

class DesignSessionTest {
    @Test void casingIsUndoableAndKeepsTheSimulation() {
        var s = new DesignSession(DesignSession.blank());
        var burst = s.burst();
        var preview = s.preview();
        assertEquals(ShellDesign.Casing.kraft,s.design().casing());
        for (var style : ShellDesign.Casing.values()) {
            s.casing(style);
            assertEquals(style,ShellDesign.parse(s.design().toJson()).casing());
            assertSame(burst,s.burst());
            assertSame(preview,s.preview());
        }
        s.undo();
        assertEquals(ShellDesign.Casing.rope,s.design().casing());
        s.redo();
        assertSame(burst,s.burst());
        s.metadata("Test",128);
        assertEquals(ShellDesign.Casing.cylinder,s.design().casing());
    }

    @Test void nestedChangesAreReversible() {
        var s=new DesignSession(DesignSession.blank());
        var initial=s.design();
        s.edit(CHILD);
        assertEquals(1,s.row().depth());
        assertEquals(20,s.row().start());
        s.change(o->o.addProperty("delay",4));
        assertEquals(24,s.row().start());
        s.edit(COPY);
        s.change(o->o.addProperty("count",51));
        s.edit(UP);
        assertEquals(1,s.index());
        assertEquals(51,s.row().layer().count());
        var edited=s.design();
        s.edit(DELETE);
        s.edit(DELETE);
        assertEquals(initial,s.design());
        s.undo();
        s.undo();
        assertEquals(edited,s.design());
        assertEquals(edited,ShellDesign.parse(s.design().toJson()));
        s.redo();
        assertEquals(2,s.rows().size());
        s.metadata("Test",75);
        assertFalse(s.canRedo());
    }

    @Test void rejectedEditKeepsSelectionPreviewAndHistory() {
        var s=new DesignSession(DesignSession.blank());
        var old=s.burst();
        assertThrows(IllegalArgumentException.class,()->s.change(o->o.addProperty("count",999999)));
        assertThrows(IllegalArgumentException.class,()->s.edit(DELETE));
        assertFalse(s.canUndo());
        assertSame(old,s.burst());
        s.edit(CHILD);
        s.edit(CHILD);
        assertThrows(IllegalArgumentException.class,()->s.edit(CHILD));
        assertEquals(2,s.row().depth());
    }
}
