package com.tozyx.skybloom.client.editor;

import com.tozyx.skybloom.engine.Palette;
import com.tozyx.skybloom.engine.ShellDesign;
import java.awt.Color;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;

final class ColorPicker {
    private float hue,saturation,light;
    private final float[] hsv=new float[3];
    private List<String> stops=List.of();
    private Palette palette;

    void read(String hex) {
        int rgb=Integer.parseInt(hex.substring(1),16);
        Color.RGBtoHSB(rgb>>16&255,rgb>>8&255,rgb&255,hsv);
        if (hsv[1]>0) hue=hsv[0];
        saturation=hsv[1];
        light=hsv[2];
    }

    int rgb() { return Color.HSBtoRGB(hue,saturation,light); }
    int degrees() { return Math.round(hue*360); }
    int saturation() { return Math.round(saturation*100); }
    int brightness() { return Math.round(light*100); }

    String drag(boolean hueBar,double px,double py,int w) {
        float vertical=(float)Math.clamp((py-70)/59,0,1);
        if (hueBar) hue=vertical;
        else {
            saturation=(float)Math.clamp(px/(w-93),0,1);
            light=1-vertical;
        }
        return String.format(Locale.ROOT,"#%06X",rgb()&0xffffff);
    }

    void ramp(GuiGraphics g,int x,int y,int w,int h,List<String> colors,ShellDesign.Curve curve) {
        if (palette==null || !stops.equals(colors)) {
            stops=List.copyOf(colors);
            palette=Palette.from(stops);
        }
        for (int i=0;i<w;i++) {
            float t=(float)i/Math.max(1,w-1);
            g.fill(x+i,y,x+i+1,y+h,0xff000000|palette.at(t,curve));
        }
    }

    void draw(GuiGraphics g,int x,int y,int w) {
        int side=w-92;
        for (int i=0;i<side;i++)
            g.fillGradient(x+i,y+70,x+i+1,y+130,java.awt.Color.HSBtoRGB(hue,(float)i/(side-1),1),0xff000000);
        for (int i=0;i<60;i++)
            g.fill(x+side+4,y+70+i,x+side+17,y+71+i,java.awt.Color.HSBtoRGB(i/59f,1,1));
        int a=x+Math.round(saturation*(side-1)), b=y+70+Math.round((1-light)*59);
        g.renderOutline(a-3,b-3,7,7,0xff000000);
        g.renderOutline(a-2,b-2,5,5,0xffffffff);
        g.renderOutline(x+side+3,y+69+Math.round(hue*59),15,3,0xffffffff);
    }
}
