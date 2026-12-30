package com.tozyx.skybloom.client.editor;

import com.google.gson.Gson;
import com.tozyx.skybloom.engine.DesignSession;
import com.tozyx.skybloom.engine.Palette;
import com.tozyx.skybloom.engine.ShellDesign.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

/** Mutable handles for one channel. Only validated, immutable snapshots leave this editor. */
final class CurveDraft {
    private static final Gson JSON=new Gson();
    final ArrayList<String> colors=new ArrayList<>();
    final ArrayList<Point> points=new ArrayList<>();
    final String channel;
    Blend mode;
    int selected;
    boolean dirty, reset;

    CurveDraft(Layer layer,String channel) {
        this.channel=channel;
        colors.addAll(layer.colors());
        var c=layer.curves();
        Curve curve=switch(channel) {
            case "gradient" -> c.gradient();
            case "size" -> c.size();
            case "glow" -> c.glow();
            case "width" -> c.width();
            case "trail" -> c.trail();
            case "twinkle" -> c.twinkle();
            default -> throw new IllegalArgumentException(channel);
        };
        set(curve==null?Curve.flat(gradient()?colors.size():2):curve);
    }

    boolean gradient() { return channel.equals("gradient"); }
    Point point() { return points.get(selected); }
    Curve curve() { return new Curve(mode,points); }
    boolean interior() { return selected>0 && selected<points.size()-1; }
    void changed() { dirty=true; reset=false; }

    private void set(Curve curve) {
        points.clear();
        points.addAll(curve.points());
        mode=curve.mode();
        selected=0;
    }

    void reset() {
        set(Curve.flat(gradient()?colors.size():2));
        dirty=reset=true;
    }

    void move(float time,float value) {
        if (!interior()) time=point().time();
        else {
            float lo=Math.min(point().time(),points.get(selected-1).time()+.005f);
            float hi=Math.max(point().time(),points.get(selected+1).time()-.005f);
            time=Math.clamp(time,lo,hi);
        }
        var next=new Point(time,Math.clamp(value,0f,2f));
        if (!next.equals(point())) {
            points.set(selected,next);
            changed();
        }
    }

    void add() {
        if (points.size()>=16) return;
        int gap=1;
        for (int i=2;i<points.size();i++)
            if (points.get(i).time()-points.get(i-1).time()>points.get(gap).time()-points.get(gap-1).time()) gap=i;
        float t=(points.get(gap).time()+points.get(gap-1).time())*.5f;
        insert(t,curve().at(t));
    }

    boolean insert(float t,float value) {
        if (points.size()>=16 || t<=0 || t>=1) return false;
        int gap=1;
        while (points.get(gap).time()<t) gap++;
        if (t-points.get(gap-1).time()<.005f || points.get(gap).time()-t<.005f) return false;
        var before=curve();
        if (gradient()) colors.add(gap,String.format(Locale.ROOT,"#%06X",Palette.from(colors).at(t,before)));
        points.add(gap,new Point(t,gradient()?before.at(t):Math.clamp(value,0f,2f)));
        selected=gap;
        changed();
        return true;
    }

    void remove() {
        if (points.size()<=2) return;
        points.remove(selected);
        if (gradient()) colors.remove(selected);
        selected=Math.min(selected,points.size()-1);
        if (!interior()) points.set(selected,new Point(selected==0?0:1,point().value()));
        changed();
    }

    void reverse() {
        var reversed=new ArrayList<Point>();
        for (int i=points.size()-1;i>=0;i--) {
            var p=points.get(i);
            reversed.add(new Point(1-p.time(),p.value()));
        }
        var result=new Curve(mode,reversed);
        int index=points.size()-1-selected;
        set(result);
        selected=index;
        if (gradient()) Collections.reverse(colors);
        changed();
    }

    void publish(DesignSession session) {
        if (!dirty) return;
        if (gradient()) session.applyColors(colors,reset?null:curve());
        else session.change(layer->{
            var curves=layer.getAsJsonObject("curves");
            if (reset) curves.remove(channel);
            else curves.add(channel,JSON.toJsonTree(curve()));
        });
        dirty=false;
    }
}
