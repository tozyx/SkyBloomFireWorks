package com.tozyx.skybloom.gameplay;

import com.tozyx.skybloom.engine.ShellDesign;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;

/** Ordinals are the persisted bits for additional administrator grants. */
public enum Research {
    LAYERS_3(2), LAYERS_6(3), LAYERS_12(4),
    SPLIT(3), DOUBLE_SPLIT(4),
    WILLOW(2), TWINKLE(2), BEES(3), COLOR_SHIFT(3), CRACKLE(2),
    SPIRAL(3), DOUBLE_HELIX(4), SWAY(2),
    CLUSTER(3), PINWHEEL(3), CANOPY(2), FOUNTAIN(3);

    private static final Research[] ENTRIES = values();
    private static final int[] BY_RANK = new int[5];
    static {
        for (var tech : ENTRIES)
            for (int rank=tech.rank; rank<=4; rank++) BY_RANK[rank] |= tech.bit();
    }

    private final int rank;
    Research(int rank) { this.rank=rank; }

    public static int earned(int rank) { return BY_RANK[rank]; }

    /** Only pass missing bits, so a manual grant can lower the remaining requirement. */
    public static int minimumRank(int missing) {
        int rank=1;
        while (rank<4 && (missing & ~BY_RANK[rank])!=0) rank++;
        return rank;
    }

    public static final int ALL = (1 << values().length) - 1;
    public int bit() { return 1 << ordinal(); }
    public String id() { return name().toLowerCase(Locale.ROOT); }
    public Component label() { return Component.translatable("research.skybloom."+id()); }

    public static Component names(int mask) {
        var text = Component.empty();
        for (var entry : ENTRIES) if ((mask & entry.bit()) != 0) {
            if (!text.getSiblings().isEmpty()) text.append(", ");
            text.append(entry.label());
        }
        return text;
    }

    public static int required(ShellDesign design) {
        return layers(design.layers(),0) | path(design.launch().path());
    }

    public static int path(ShellDesign.Path path) {
        return switch (path) {
            case straight -> 0;
            case spiral -> SPIRAL.bit();
            case doubleHelix -> DOUBLE_HELIX.bit();
            case sway -> SWAY.bit();
        };
    }

    public static int star(ShellDesign.Star star) {
        return switch (star) {
            case plain -> 0;
            case willow -> WILLOW.bit();
            case twinkle -> TWINKLE.bit();
            case bees -> BEES.bit();
            case colorShift -> COLOR_SHIFT.bit();
            case crackle -> CRACKLE.bit();
        };
    }

    public static int shape(ShellDesign.Shape shape) {
        return switch (shape) {
            case cluster,nebula -> CLUSTER.bit();
            case pinwheel -> PINWHEEL.bit();
            case canopy -> CANOPY.bit();
            case fountain -> FOUNTAIN.bit();
            default -> 0;
        };
    }

    private static int layers(List<ShellDesign.Layer> group, int depth) {
        int count = 0, mask = 0;
        for (var layer : group) {
            int children = layer.child() == null ? 0 : layers(layer.child().layers(),depth+1);
            mask |= children;
            if (layer.hidden() && children == 0) continue;
            count++;
            if (depth > 0) mask |= depth == 1 ? SPLIT.bit() : DOUBLE_SPLIT.bit();
            if (layer.hidden()) continue;
            mask |= star(layer.star());
            if (layer.effects().flicker()!=ShellDesign.Flicker.off) mask |= TWINKLE.bit();
            mask |= shape(layer.shape());
        }
        if (count > 1) mask |= LAYERS_3.bit();
        if (count > 3) mask |= LAYERS_6.bit();
        if (count > 6) mask |= LAYERS_12.bit();
        return mask;
    }
}
