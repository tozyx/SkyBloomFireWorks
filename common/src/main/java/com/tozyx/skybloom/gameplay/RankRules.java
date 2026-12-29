package com.tozyx.skybloom.gameplay;

import net.minecraft.network.chat.Component;

/** Counts come exclusively from completed, eligible vanilla advancements. */
public record RankRules(int artisan, int designer, int master) {
    public static final RankRules DEFAULT = new RankRules(4,10,16);

    public RankRules {
        // Five effects require rank II or III. Three remain inaccessible at rank II.
        if (artisan < 1 || artisan > 18 || designer <= artisan || designer > 20
                || master <= designer || master > 23)
            throw new IllegalArgumentException("Expected ascending rank requirements with maxima 18 / 20 / 23");
    }

    public int rank(int count) {
        return count >= master ? 4 : count >= designer ? 3 : count >= artisan ? 2 : 1;
    }

    public int threshold(int rank) {
        return switch (rank) {
            case 1 -> 0;
            case 2 -> artisan;
            case 3 -> designer;
            case 4 -> master;
            default -> throw new IllegalArgumentException("Unknown rank "+rank);
        };
    }

    public static Component label(int rank) {
        return Component.translatable("rank.skybloom."+rank);
    }
}
