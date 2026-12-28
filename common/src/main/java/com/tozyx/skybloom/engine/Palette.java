package com.tozyx.skybloom.engine;

/** Evenly spaced sRGB stops, sampled over normalized burn time. */
public final class Palette {
    public static final Palette GOLD = new Palette(0xfffada, 0xffdb68, 0xffae32, 0xeb6220, 0x782809);
    private final int[] stops;
    private final int[] dr, dg, db;

    public Palette(int... colors) {
        if (colors.length < 2) throw new IllegalArgumentException("At least two colors required");
        stops = colors.clone();
        int n = colors.length - 1;
        dr = new int[n];
        dg = new int[n];
        db = new int[n];
        for (int i=0; i<n; i++) {
            int a = stops[i], b = stops[i+1];
            dr[i] = ((b >> 16) & 255) - ((a >> 16) & 255);
            dg[i] = ((b >> 8) & 255) - ((a >> 8) & 255);
            db[i] = (b & 255) - (a & 255);
        }
    }

    public int at(float time) {
        float index = Math.clamp(time, 0f, 1f) * (stops.length - 1);
        int left = Math.min((int) index, stops.length - 2);
        int a = stops[left];
        float t = index - left;
        return (Math.round(((a >> 16) & 255) + dr[left]*t) << 16)
            | (Math.round(((a >> 8) & 255) + dg[left]*t) << 8)
            | Math.round((a & 255) + db[left]*t);
    }
}
