package com.tozyx.skybloom.crafting;

import com.tozyx.skybloom.engine.ShellDesign;
import java.util.List;

/** Gameplay palette. Ignore pale ignition flashes and dark fading embers. */
public enum FlameColor {
    RED, ORANGE, YELLOW, GREEN, CYAN, BLUE, PURPLE, WHITE;

    public static FlameColor primary(List<String> stops) {
        return classify(primaryRgb(stops));
    }

    private static int primaryRgb(List<String> stops) {
        int end = Math.max(2, Math.ceilDiv(stops.size(), 2));
        for (int i = 0; i < Math.min(end, stops.size()); i++) {
            int rgb = Integer.parseInt(stops.get(i).substring(1),16);
            if (classify(rgb) != WHITE) return rgb;
        }
        return 0xffffff;
    }

    public static int bandRgb(ShellDesign design) {
        var dominant = new Dominant();
        dominant.scan(design.layers(),1);
        var layer = dominant.layer;
        if (layer == null) return 0xffffff;
        return layer.star()==ShellDesign.Star.colorShift
            ? Integer.parseInt(layer.colors().getFirst().substring(1),16) : primaryRgb(layer.colors());
    }

    private static final class Dominant {
        private ShellDesign.Layer layer;
        private int stars;

        void scan(List<ShellDesign.Layer> layers,int copies) {
            for (var candidate : layers) {
                int count = candidate.count()*copies;
                if (!candidate.hidden() && count > stars) {
                    stars = count;
                    layer = candidate;
                }
                var child = candidate.child();
                if (child != null)
                    scan(child.layers(), copies * Math.ceilDiv(candidate.count(),child.every()));
            }
        }
    }

    public static FlameColor of(String stop) {
        return classify(Integer.parseInt(stop.substring(1),16));
    }

    private static FlameColor classify(int rgb) {
        int r = rgb >> 16, g = (rgb >> 8) & 255, b = rgb & 255;
        int peak = Math.max(r, Math.max(g, b));
        int span = peak - Math.min(r, Math.min(g, b));
        if (peak < 48 || span < peak * .35) return WHITE;
        double hue = 60 * (peak == r ? (g-b)/(double)span :
            peak == g ? 2 + (b-r)/(double)span : 4 + (r-g)/(double)span);
        if (hue < 0) hue += 360;
        if (hue < 16 || hue >= 330) return RED;
        if (hue < 42) return ORANGE;
        if (hue < 75) return YELLOW;
        if (hue < 165) return GREEN;
        if (hue < 190) return CYAN;
        if (hue < 255) return BLUE;
        return PURPLE;
    }
}
