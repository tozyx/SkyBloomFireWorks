package com.tozyx.skybloom.engine;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FlashTest {
    @Test void roundTripEditUndoAndRename() {
        var s=new DesignSession(DesignSession.blank());
        assertEquals(ShellDesign.Flash.DEFAULT,s.design().flash());
        var flash=new ShellDesign.Flash("#FF4285",1.7f,40);
        s.flash(flash);
        s.undo();
        assertEquals(ShellDesign.Flash.DEFAULT,s.design().flash());
        s.redo();
        s.metadata("Glow",12);
        s.edit(DesignSession.Action.CHILD);
        var copy=ShellDesign.parse(s.design().toJson());
        assertEquals(flash,copy.flash());
        assertEquals(0xff4285,copy.flashRgb());
    }

    @Test void customFlashOnlyAfterFlight() {
        var d=DesignSession.blank();
        var f=new ShellDesign.Flash("#abcdef",2,40);
        var shell=new WillowLaunch(42,new LayeredBurst(d,0),f,0xabcdef);
        for(int i=0;i<WillowLaunch.FLIGHT;i++){
            assertEquals(0,shell.flash(.5f));
            shell.tick(null);
        }
        assertEquals(2,shell.flash(0));
        assertEquals(0xabcdef,shell.flashTint());
        for(int i=0;i<40;i++){
            assertTrue(shell.flash(.5f)>0);
            shell.tick(null);
        }
        assertEquals(0,shell.flash(0));
        assertEquals(0,new ShellDesign.Flash("auto",0,1).energy(0));
    }

    @Test void invalidFlashRejected() {
        String json=DesignSession.blank().toJson();
        for (String bad : new String[]{"{\"duration\":0}","{\"duration\":2.5}","{\"brightness\":9}",
                "{\"brightness\":-1}","{\"color\":\"#fff\"}","{\"typo\":1}","null"}) {
            String input=json.substring(0,json.lastIndexOf("\"flash\""))+"\"flash\":"+bad+"}";
            assertThrows(IllegalArgumentException.class,()->ShellDesign.parse(input));
        }
    }
}

