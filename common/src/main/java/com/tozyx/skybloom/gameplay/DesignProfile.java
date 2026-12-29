package com.tozyx.skybloom.gameplay;

import com.tozyx.skybloom.crafting.FlameColor;
import com.tozyx.skybloom.engine.ShellDesign;
import java.util.EnumSet;
import java.util.List;

/** One occurrence per category per shell, even when a child is repeated many times. */
public final class DesignProfile {
    final EnumSet<FlameColor> colors = EnumSet.noneOf(FlameColor.class);
    final EnumSet<ShellDesign.Shape> shapes = EnumSet.noneOf(ShellDesign.Shape.class);
    final EnumSet<ShellDesign.Star> stars = EnumSet.noneOf(ShellDesign.Star.class);
    final ShellDesign.Path path;
    final int height;
    int layers, depth;
    private long signature = 17;

    public DesignProfile(ShellDesign design) {
        path = design.launch().path();
        height = Math.round(design.launch().height());
        mix(path.ordinal());
        scan(design.layers(),0);
    }

    long signature() { return signature; }
    private void mix(int value) { signature = signature * 1000003L + value + 1; }

    private void scan(List<ShellDesign.Layer> group, int level) {
        for (var layer : group) {
            if (!layer.hidden()) {
                layers++;
                depth = Math.max(depth,level);
                shapes.add(layer.shape());
                stars.add(layer.star());
                mix(level);
                mix(layer.shape().ordinal());
                mix(layer.star().ordinal());
                if (layer.star() == ShellDesign.Star.colorShift) {
                    color(FlameColor.of(layer.colors().getFirst()));
                    color(FlameColor.of(layer.colors().getLast()));
                } else color(FlameColor.primary(layer.colors()));
            }
            if (layer.child()!=null) scan(layer.child().layers(),level+1);
        }
    }

    private void color(FlameColor color) {
        colors.add(color);
        mix(color.ordinal());
    }
}
