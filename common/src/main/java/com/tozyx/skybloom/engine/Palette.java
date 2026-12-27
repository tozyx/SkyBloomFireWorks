package com.tozyx.skybloom.engine;

/** Evenly spaced sRGB stops, sampled over normalized burn time. */
public final class Palette {
    public static final Palette GOLD = new Palette(0xfffada, 0xffdb68, 0xffae32, 0xeb6220, 0x782809);
    private final int[] stops;

    public Palette(int... colors) {
        if (colors.length < 2) throw new IllegalArgumentException("At least two colors required");
        stops = colors.clone();
    }

    public int at(float time) {
        float index = Math.clamp(time, 0f, 1f) * (stops.length - 1);
        int left = Math.min((int) index, stops.length - 2);
        int a = stops[left], b = stops[left + 1], rgb = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int start = (a >> shift) & 255;
            int end = (b >> shift) & 255;
            rgb |= Math.round(start + (end - start) * (index - left)) << shift;
        }
        return rgb;
    }
}
