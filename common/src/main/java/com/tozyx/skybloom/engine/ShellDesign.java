package com.tozyx.skybloom.engine;

import com.google.gson.*;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;

/** Versioned editor model. All lengths use blocks and all times use game ticks. */
public record ShellDesign(int version, String name, int seed, List<Layer> layers, Flash flash,
                          Launch launch, Smoke launchSmoke, Smoke burstSmoke) {
    public record Launch(float height, float speed, String trailColor, float trailBrightness) {
        public static final Launch DEFAULT = new Launch(68,28.33f,"auto",1);
        public Launch {
            range("launch.height",height,8,256);
            range("launch.speed",speed,5,160);
            range("launch.trailBrightness",trailBrightness,0,8);
            checkColor(trailColor);
        }
        public int ticks() { return Math.round(20f*height/speed); }
        public float position(float t) {
            float remaining=1-Math.clamp(t/ticks(),0f,1f);
            return -height*remaining*(.21f+.79f*remaining);
        }
    }

    public record Smoke(int count, String color, float size, float opacity, int lifetime,
                        float spread, float rise, float drift) {
        public static final Smoke LIFT = new Smoke(48,"auto",1,.35f,78,1,.041f,.062f);
        public static final Smoke BURST = new Smoke(144,"auto",1,.17f,155,1,.041f,.062f);
        public Smoke {
            range("smoke.count",count,0,2048);
            checkColor(color);
            range("smoke.size",size,.1f,8);
            range("smoke.opacity",opacity,0,1);
            range("smoke.lifetime",lifetime,1,600);
            range("smoke.spread",spread,0,8);
            range("smoke.rise",rise,-1,1);
            range("smoke.drift",drift,-1,1);
        }
        public int duration() { return count==0 || opacity==0 ? 0 : lifetime; }
    }

    private static void checkColor(String s) {
        if (s==null || !(s.equals("auto") || s.matches("#[A-Fa-f0-9]{6}")))
            throw new IllegalArgumentException("Expected auto or #RRGGBB");
    }

    public record Flash(String color, float brightness, int duration) {
        public static final Flash DEFAULT = new Flash("auto",1,16);

        public Flash {
            if (color == null || !(color.equals("auto") || color.matches("#[a-fA-F0-9]{6}")))
                throw new IllegalArgumentException("flash.color: auto or #RRGGBB");
            range("flash.brightness",brightness,0,8);
            range("flash.duration",duration,1,100);
        }

        public float energy(float age) {
            if (age < 0 || age >= duration) return 0;
            float fade = Math.min(1,(duration-age)/(duration * (13f/16f)));
            return brightness * fade * fade;
        }
    }

    public int flashRgb() {
        if (!flash.color.equals("auto")) return Integer.parseInt(flash.color.substring(1),16);
        var first = layers.stream().min(java.util.Comparator.comparingInt(Layer::delay)).orElseThrow();
        int rgb = Integer.parseInt(first.colors.getFirst().substring(1),16);
        return 0x404040 + ((rgb & 0xfcfcfc) >> 2) * 3;
    }
    public enum Shape { sphere, ring, cross, palm }
    public record Split(int at, int every, float spinStep, List<Layer> layers) {
        public Split { layers = List.copyOf(layers); }
    }
    public record Layer(Shape shape, int count, float speed, List<String> colors, int delay,
                        int life, int trail, float drag, float gravity, float size,
                        float tilt, float roll, float jitter, float glowIntensity,
                        float trailBrightness, float afterglowDecay, Split child) {
        public Layer { colors = List.copyOf(colors); }
    }

    public ShellDesign {
        layers = List.copyOf(layers);
        if (version != 1 || name == null || name.isBlank() || name.length() > 80)
            throw new IllegalArgumentException("Expected version 1 and name (1..80 characters)");
        if (launch==null || launchSmoke==null || burstSmoke==null)
            throw new IllegalArgumentException("Missing launch or smoke");
        if (flash == null) throw new IllegalArgumentException("Missing flash");
        check(layers, 1, 1, new long[2]);
    }

    private static void range(String key, double v, double min, double max) {
        if (!(v >= min && v <= max))
            throw new IllegalArgumentException(key + " outside " + min + ".." + max);
    }

    // Check expanded costs before allocating the trajectory arrays, including every nested copy.
    private static void check(List<Layer> layers, int depth, long copies, long[] costs) {
        range("depth", depth, 1, 3);
        range("layers", layers.size(), 1, 12);
        for (Layer l : layers) {
            if (l.shape == null) throw new IllegalArgumentException("Missing shape");
            range("count", l.count, 1, 4096);
            range("speed", l.speed, .01f, 5);
            range("delay", l.delay, 0, 200);
            range("life", l.life, 2, 200);
            range("trail", l.trail, 0, 60);
            range("drag", l.drag, .5, 1);
            range("gravity", l.gravity, 0, .5);
            range("size", l.size, .02f, 2);
            range("tilt", l.tilt, -360, 360);
            range("roll", l.roll, -360, 360);
            range("jitter", l.jitter, 0, 1);
            range("glowIntensity", l.glowIntensity, 0, 8);
            range("trailBrightness", l.trailBrightness, 0, 8);
            range("afterglowDecay", l.afterglowDecay, .1f, 5);
            range("colors", l.colors.size(), 2, 16);
            for (String c : l.colors)
                if (!c.matches("#[a-fA-F0-9]{6}")) throw new IllegalArgumentException("Expected #RRGGBB: " + c);
            costs[0] += copies * l.count * (l.trail + 1);
            costs[1] += copies;
            range("expanded instances", costs[0], 1, 131072);
            range("expanded layers", costs[1], 1, 512);
            if (l.child != null) {
                range("child.at", l.child.at, 1, l.life);
                range("child.spinStep", l.child.spinStep, -360, 360);
                range("child.every", l.child.every, 1, l.count);
                check(l.child.layers, depth + 1, copies * ((l.count - 1) / l.child.every + 1), costs);
            }
        }
    }

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    public String toJson() { return JSON.toJson(this); }

    private static void fields(JsonObject obj, String... keys) {
        var allowed = Set.of(keys);
        for (String k : obj.keySet())
            if (!allowed.contains(k)) throw new IllegalArgumentException("Unknown field: " + k);
    }

    private static String text(JsonElement e, String key) {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Expected string: " + key);
        return e.getAsString();
    }

    private static double number(JsonObject obj, String key, double fallback) {
        if (!obj.has(key)) return fallback;
        JsonElement v = obj.get(key);
        if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Expected number: " + key);
        return v.getAsDouble();
    }

    private static int integer(JsonObject obj, String key, int fallback) {
        double n = number(obj, key, fallback);
        if ((int)n != n) throw new IllegalArgumentException("Expected integer: " + key);
        return (int)n;
    }

    private static JsonArray array(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonArray())
            throw new IllegalArgumentException("Expected array: " + key);
        return obj.getAsJsonArray(key);
    }

    private static List<Layer> readLayers(JsonObject parent, int depth) {
        range("depth", depth, 1, 3);
        var result = new ArrayList<Layer>();
        for (JsonElement entry : array(parent, "layers")) {
            JsonObject o = entry.getAsJsonObject();
            fields(o,"shape","count","speed","colors","delay","life","trail","drag","gravity",
                "size","tilt","roll","jitter","glowIntensity","trailBrightness","afterglowDecay","child");
            var colors = new ArrayList<String>();
            for (var c : array(o,"colors")) colors.add(text(c,"colors"));
            Split split = null;
            if (o.has("child")) {
                var child = o.getAsJsonObject("child");
                fields(child,"at","every","spinStep","layers");
                split = new Split(integer(child,"at",0), integer(child,"every",1), (float) number(child,"spinStep",0), readLayers(child,depth+1));
            }
            result.add(new Layer(Shape.valueOf(text(o.get("shape"),"shape")), integer(o,"count",0),
                (float)number(o,"speed",0), colors, integer(o,"delay",0), integer(o,"life",55),
                integer(o,"trail",10), (float)number(o,"drag",.955), (float)number(o,"gravity",.018),
                (float)number(o,"size",.34), (float)number(o,"tilt",0), (float)number(o,"roll",0),
                (float)number(o,"jitter",.04), (float)number(o,"glowIntensity",1),
                (float)number(o,"trailBrightness",1), (float)number(o,"afterglowDecay",1), split));
        }
        return result;
    }

    private static JsonObject section(JsonObject root,String key) {
        if (!root.has(key)) return new JsonObject();
        if (!root.get(key).isJsonObject()) throw new IllegalArgumentException("Expected object: "+key);
        return root.getAsJsonObject(key);
    }

    private static Launch readLaunch(JsonObject root) {
        var o=section(root,"launch");
        fields(o,"height","speed","trailColor","trailBrightness");
        var d=Launch.DEFAULT;
        return new Launch((float)number(o,"height",d.height),(float)number(o,"speed",d.speed),
            o.has("trailColor")?text(o.get("trailColor"),"trailColor"):d.trailColor,
            (float)number(o,"trailBrightness",d.trailBrightness));
    }

    private static Smoke readSmoke(JsonObject root,String key,Smoke d) {
        var o=section(root,key);
        fields(o,"count","color","size","opacity","lifetime","spread","rise","drift");
        return new Smoke(integer(o,"count",d.count),o.has("color")?text(o.get("color"),"color"):d.color,
            (float)number(o,"size",d.size),(float)number(o,"opacity",d.opacity),
            integer(o,"lifetime",d.lifetime),(float)number(o,"spread",d.spread),
            (float)number(o,"rise",d.rise),(float)number(o,"drift",d.drift));
    }

    public static ShellDesign parse(String json) {
        var o = JsonParser.parseString(json).getAsJsonObject();
        fields(o,"version","name","seed","layers","flash","launch","launchSmoke","burstSmoke");
        Flash flash = Flash.DEFAULT;
        if (o.has("flash")) {
            if (!o.get("flash").isJsonObject()) throw new IllegalArgumentException("Expected flash object");
            var f = o.getAsJsonObject("flash");
            fields(f,"color","brightness","duration");
            flash = new Flash(f.has("color") ? text(f.get("color"),"flash.color") : "auto",
                (float)number(f,"brightness",1),integer(f,"duration",16));
        }
        return new ShellDesign(integer(o,"version",0), text(o.get("name"),"name"),
            integer(o,"seed",42), readLayers(o,1), flash, readLaunch(o),
            readSmoke(o,"launchSmoke",Smoke.LIFT), readSmoke(o,"burstSmoke",Smoke.BURST));
    }
}
