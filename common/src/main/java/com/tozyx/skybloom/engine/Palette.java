package com.tozyx.skybloom.engine;

/** Evenly spaced sRGB stops, sampled over normalized burn time. */
public final class Palette {
    static final java.util.List<String> GOLD_STOPS = java.util.List.of("#FFFADA","#FFDB68","#FFAE32","#EB6220","#782809");
    public static final Palette GOLD = from(GOLD_STOPS);

    public static Palette from(java.util.List<String> colors) {
        return new Palette(colors.stream().mapToInt(c->Integer.parseInt(c.substring(1),16)).toArray());
    }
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

    public int at(float time) { return at(time,null); }

    public int at(float time,ShellDesign.Curve gradient) {
        float index = gradient==null ? Math.clamp(time,0f,1f)*(stops.length-1) : gradient.index(time);
        int left = Math.min((int) index, stops.length - 2);
        int a = stops[left];
        float t = index - left;
        return (Math.round(((a >> 16) & 255) + dr[left]*t) << 16)
            | (Math.round(((a >> 8) & 255) + dg[left]*t) << 8)
            | Math.round((a & 255) + db[left]*t);
    }
}
