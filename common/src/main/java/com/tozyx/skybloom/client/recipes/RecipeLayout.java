package com.tozyx.skybloom.client.recipes;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.Util;

/** Shared recipe diagram. Coordinates are relative to the viewer page origin. */
public final class RecipeLayout {
    private RecipeLayout() {}

    public static final int WIDTH=164, OUT_X=143, OUT_Y=36;
    public static final int STATION=-1;
    private static final int ARROW_WIDTH=22, EMPTY=0xff737373, FILLED=0xffffffff;

    // All coordinates refer to the top left of a 16px icon, excluding the viewer's slot border.
    public interface SlotConsumer {
        void add(int index,int x,int y);
    }

    public static void layout(boolean boiling,int count,SlotConsumer input,SlotConsumer block) {
        if (boiling) {
            input.add(0,15,36);
            block.add(STATION,73,28);
            block.add(1,73,44);
            return;
        }
        int columns=Math.max(3,(count+2)/3);
        int rows=(count+columns-1)/columns;
        int left=columns==5?2:41-columns*9;
        for (int i=0;i<count;i++) input.add(i,left+18*(i%columns),45-rows*9+18*(i/columns));
        block.add(STATION,columns==5?96:85,36);
    }

    public static void arrows(boolean boiling,int count,GuiGraphics g,int left,int top) {
        int x=left+(boiling?105:count>12?116:111);
        int y=top+36;
        if (boiling) arrow(g,left+39,y,0);
        int progress=(int)(Util.getMillis()%2500*(ARROW_WIDTH+1)/2500);
        arrow(g,x,y,progress);
    }

    // The furnace sprite includes an opaque GUI background. Draw only the silhouette,
    // splitting each column at the progress edge so the two colors never overlap.
    private static void arrow(GuiGraphics g,int x,int y,int progress) {
        span(g,x,y,0,14,6,progress);
        for (int start=14;start<ARROW_WIDTH;start+=2) {
            span(g,x,y,start,start+2,start-13,progress);
        }
    }

    private static void span(GuiGraphics g,int x,int y,int start,int end,int inset,int progress) {
        int split=Math.clamp(progress,start,end);
        if (split>start) g.fill(x+start,y+inset,x+split,y+16-inset,FILLED);
        if (split<end) g.fill(x+split,y+inset,x+end,y+16-inset,EMPTY);
    }
}
