package com.tozyx.skybloom.engine;

import com.google.gson.*;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;

/** Versioned editor model. All lengths use blocks and all times use game ticks. */
public record ShellDesign(int version, String name, int seed, List<Layer> layers, Flash flash,
                          Launch launch, Smoke launchSmoke, Smoke burstSmoke, Casing casing, Paper paper) {
    public enum Casing {
        cylinder(0), round(6), square(7);

        public final int model;
        Casing(int model) { this.model = model; }
    }

    public enum Paper {
        natural(0,0xc78850), scarlet(10,0xe74335), gold(20,0xf2b72f), jade(30,0x31b887),
        azure(40,0x389ee7), violet(50,0x9666df), rose(60,0xef79a4), pearl(70,0xe8dfce);

        public final int rgb;
        private final int base;
        Paper(int base,int rgb) { this.base=base; this.rgb=rgb; }

        // Keep the original model IDs for unpainted shells.
        public int model(Casing casing) { return base+casing.model; }
    }

    private static Casing readCasing(String name) {
        return switch (name) {
            case "kraft","white","black","vermilion","rope" -> Casing.cylinder;
            default -> Casing.valueOf(name);
        };
    }

    public ShellDesign withAppearance(Casing style,Paper color) {
        return new ShellDesign(version,name,seed,layers,flash,launch,launchSmoke,burstSmoke,style,color);
    }

    public enum Path { straight, spiral, doubleHelix, sway }
    public record Launch(float height, float speed, String trailColor, float trailBrightness,
                         Path path,float radius,float turns) {
        public Launch(float height,float speed,String color,float brightness) {
            this(height,speed,color,brightness,Path.straight,2.5f,2);
        }
        public int strands() { return path==Path.doubleHelix?2:1; }
        public float offset(float t,boolean z) {
            if (path==Path.straight || t<=0 || t>=ticks()) return 0;
            double u=t/ticks(), angle=u*Math.TAU*turns;
            double envelope=radius*Math.sin(Math.PI*u);
            if (path==Path.sway) return (float)(envelope*Math.sin(angle*(z?1.7:1)));
            return (float)(envelope*(z?Math.sin(angle):Math.cos(angle)));
        }
        public static final Launch DEFAULT = new Launch(68,28.33f,"auto",1);
        public Launch {
            range("launch.height",height,8,256);
            range("launch.speed",speed,5,160);
            range("launch.trailBrightness",trailBrightness,0,8);
            checkColor(trailColor);
            if (path==null) throw new IllegalArgumentException("Missing path");
            range("launch.radius",radius,0,12);
            range("launch.turns",turns,.25,8);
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
        var first = layers.stream().filter(l->!l.hidden()).min(java.util.Comparator.comparingInt(Layer::delay)).orElse(layers.getFirst());
        if (first.shape==Shape.canopy && first.star==Star.willow && first.colors.equals(Palette.GOLD_STOPS))
            return 0xffaa4a;
        int rgb = Integer.parseInt(first.colors.getFirst().substring(1),16);
        return 0x404040 + ((rgb & 0xfcfcfc) >> 2) * 3;
    }
    public enum Shape { sphere, ring, cross, palm, fan, cluster, pinwheel, canopy, fountain, nebula }
    public enum Star { plain, willow, twinkle, bees, colorShift, crackle }
    public enum Distribution { uniform, random }
    public enum Placement { parent, sphere }
    // Keep the stride only for legacy designs so loading and saving preserves their exact stars.
    public record Split(int at, Integer every, Integer points, Distribution distribution, Placement placement,
                        float spinStep, List<Layer> layers) {
        public Split { layers = List.copyOf(layers); }
        public int pointCount(int stars) { return points!=null ? points : Math.ceilDiv(stars,every); }
    }
    public enum Blend { linear, smooth, step }
    public record Point(float time,float value) {
        public Point {
            range("point.time",time,0,1);
            range("point.value",value,0,2);
        }
    }
    public record Curve(Blend mode,List<Point> points) {
        public Curve {
            points=List.copyOf(points);
            range("curve.points",points.size(),2,16);
            if (mode==null || points.getFirst().time!=0 || points.getLast().time!=1)
                throw new IllegalArgumentException("Curve must span 0 to 1");
            for (int i=1;i<points.size();i++) if (points.get(i).time<=points.get(i-1).time)
                throw new IllegalArgumentException("Curve points must be strictly ordered");
        }
        public static Curve flat(int count) {
            var points=new ArrayList<Point>();
            for (int i=0;i<count;i++) points.add(new Point((float)i/(count-1),1));
            return new Curve(Blend.linear,points);
        }
        public static Curve parse(JsonObject o) {
            fields(o,"mode","points");
            var points=new ArrayList<Point>();
            for (var item:array(o,"points")) {
                var point=item.getAsJsonObject();
                fields(point,"time","value");
                points.add(new Point((float)number(point,"time",-1),(float)number(point,"value",-1)));
            }
            return new Curve(o.has("mode")?Blend.valueOf(text(o.get("mode"),"mode")):Blend.linear,points);
        }
        // The fractional stop index is shared by the RGB ramp and its brightness envelope.
        public float index(float time) {
            if (time<=0) return 0;
            if (time>=1) return points.size()-1;
            int i=0;
            while (points.get(i+1).time<=time) i++;
            float a=points.get(i).time,b=points.get(i+1).time;
            float f=(time-a)/(b-a);
            return i+switch(mode) {
                case linear -> f;
                case smooth -> f*f*(3-2*f);
                // Hold the nearest stop so the final color appears before the star expires.
                case step -> f<.5f?0f:1f;
            };
        }
        public float at(float time) {
            float index=index(time);
            int i=Math.min((int)index,points.size()-2);
            float a=points.get(i).value;
            return a+(points.get(i+1).value-a)*(index-i);
        }
    }
    public record Curves(Curve gradient,Curve size,Curve glow,Curve width,Curve trail,Curve twinkle) {
        public static final Curves EMPTY=new Curves(null,null,null,null,null,null);
        private static Curve read(JsonObject o,String key) {
            return o.has(key)?Curve.parse(o.getAsJsonObject(key)):null;
        }
        static Curves parse(JsonObject o) {
            fields(o,"gradient","size","glow","width","trail","twinkle");
            return new Curves(read(o,"gradient"),read(o,"size"),read(o,"glow"),
                read(o,"width"),read(o,"trail"),read(o,"twinkle"));
        }
        public static float sample(Curve curve,float t) { return curve==null?1:curve.at(t); }
    }

    public enum Flicker { off, head, trail, both }
    public record Accents(Flicker flicker, boolean mixed, boolean shed,
                          float density,
                          float hollow,
                          float noise,
                          float lifeScatter,
                          float flickerStart,
                          float frequency,
                          float depth,
                          float coverage,
                          float phase,
                          float spacing,
                          float grainSize,
                          float grainLight,
                          int interval,
                          int shedLife,
                          float inherit,
                          float scatter,
                          float fall,
                          float shedSize,
                          float shedLight) {
        public static final Accents DEFAULT=read(new JsonObject());
        public Accents {
            range("accents.density",density,0.2f,8f);
            range("accents.hollow",hollow,0f,1f);
            range("accents.noise",noise,0f,0.5f);
            range("accents.lifeScatter",lifeScatter,0f,0.8f);
            range("accents.flickerStart",flickerStart,0f,1f);
            range("accents.frequency",frequency,0.1f,12f);
            range("accents.depth",depth,0f,1f);
            range("accents.coverage",coverage,0f,1f);
            range("accents.phase",phase,0f,1f);
            range("accents.spacing",spacing,0.05f,5f);
            range("accents.grainSize",grainSize,0.05f,2f);
            range("accents.grainLight",grainLight,0f,4f);
            range("accents.interval",interval,1f,40f);
            range("accents.shedLife",shedLife,1f,60f);
            range("accents.inherit",inherit,0f,1f);
            range("accents.scatter",scatter,0f,1f);
            range("accents.fall",fall,0f,0.3f);
            range("accents.shedSize",shedSize,0.05f,2f);
            range("accents.shedLight",shedLight,0f,4f);
        }
        private static boolean flag(JsonObject o,String key) {
            if (!o.has(key)) return false;
            if (!o.get(key).isJsonPrimitive() || !o.getAsJsonPrimitive(key).isBoolean())
                throw new IllegalArgumentException(key+" must be boolean");
            return o.get(key).getAsBoolean();
        }
        static Accents read(JsonObject o) {
            fields(o,"flicker","mixed","shed","density","hollow","noise","lifeScatter","flickerStart","frequency","depth","coverage","phase","spacing","grainSize","grainLight","interval","shedLife","inherit","scatter","fall","shedSize","shedLight");
            return new Accents(o.has("flicker")?Flicker.valueOf(text(o.get("flicker"),"flicker")):Flicker.off,
                flag(o,"mixed"),flag(o,"shed"),
                (float)number(o,"density",2),
                (float)number(o,"hollow",0),
                (float)number(o,"noise",0.15),
                (float)number(o,"lifeScatter",0.18),
                (float)number(o,"flickerStart",0.65),
                (float)number(o,"frequency",7),
                (float)number(o,"depth",0.95),
                (float)number(o,"coverage",0.8),
                (float)number(o,"phase",1),
                (float)number(o,"spacing",0.65),
                (float)number(o,"grainSize",0.55),
                (float)number(o,"grainLight",1.3),
                integer(o,"interval",4),
                integer(o,"shedLife",14),
                (float)number(o,"inherit",0.18),
                (float)number(o,"scatter",0.09),
                (float)number(o,"fall",0.018),
                (float)number(o,"shedSize",0.42),
                (float)number(o,"shedLight",0.9));
        }
        public boolean shedding() { return shed && shedLight>0; }
        public boolean grains() { return mixed && grainLight>0; }
    }

    public record Layer(Shape shape, int count, float speed, List<String> colors, int delay,
                        int life, int trail, float drag, float gravity, float size,
                        float tilt, float roll, float jitter, float glowIntensity,
                        float trailBrightness, float afterglowDecay, Split child, Star star, int embers,
                        boolean hidden, float twinkleRate, float beeRange, float blendTime, float crackleRange, Curves curves, Accents accents) {
        public Layer {
            colors = List.copyOf(colors);
            if (curves.gradient()!=null && curves.gradient().points().size()!=colors.size())
                throw new IllegalArgumentException("Expected one gradient point per color");
        }

        public Accents effects() { return accents==null?Accents.DEFAULT:accents; }
        public int visibleTrail() { return trailBrightness>0 ? trail : 0; }
        public int tailDuration() {
            return effects().shedding()?Math.max(visibleTrail(),effects().shedLife()):visibleTrail();
        }
        public int instances() {
            int segments=visibleTrail();
            int extras=star==Star.willow && embers>0 ? segments : star==Star.crackle ? 4 : 0;
            var fx=effects();
            if (fx.grains()) extras+=segments;
            if (fx.shedding()) extras+=Math.ceilDiv(Math.min(life,fx.shedLife()),fx.interval());
            return count*(1+segments+extras);
        }
    }

    public ShellDesign {
        layers = List.copyOf(layers);
        if (version != 1 || name == null || name.isBlank() || name.length() > 80)
            throw new IllegalArgumentException("Expected version 1 and name (1..80 characters)");
        if (launch==null || launchSmoke==null || burstSmoke==null)
            throw new IllegalArgumentException("Missing launch or smoke");
        if (casing == null || paper == null) throw new IllegalArgumentException("Missing casing");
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
            if (l.star==null) throw new IllegalArgumentException("Missing star");
            range("embers",l.embers,0,100);
            range("twinkleRate",l.twinkleRate,.1f,4);
            range("beeRange",l.beeRange,0,4);
            range("blendTime",l.blendTime,0,1);
            range("crackleRange",l.crackleRange,0,4);
            // Hidden layers still participate in validation so showing them again stays safe.
            costs[0] += copies * l.instances();
            costs[1] += copies;
            range("expanded instances", costs[0], 1, 131072);
            range("expanded layers", costs[1], 1, 512);
            if (l.child != null) {
                range("child.at", l.child.at, 1, l.life);
                range("child.spinStep", l.child.spinStep, -360, 360);
                if (l.child.every!=null) range("child.every",l.child.every,1,l.count);
                else range("child.points",l.child.points,1,l.count);
                check(l.child.layers, depth + 1, copies * l.child.pointCount(l.count), costs);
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

    public static Layer parseLayer(JsonObject layer) {
        var entries=new JsonArray();
        entries.add(layer);
        var layers=readLayers(entries,1);
        check(layers,1,1,new long[2]);
        return layers.getFirst();
    }

    private static List<Layer> readLayers(JsonArray entries, int depth) {
        range("depth", depth, 1, 3);
        var result = new ArrayList<Layer>();
        for (JsonElement entry : entries) {
            JsonObject o = entry.getAsJsonObject();
            fields(o,"shape","count","speed","colors","delay","life","trail","drag","gravity",
                "size","tilt","roll","jitter","glowIntensity","trailBrightness","afterglowDecay","child","star","embers",
                "hidden","twinkleRate","beeRange","blendTime","crackleRange","curves","accents");
            if (o.has("hidden") && (!o.get("hidden").isJsonPrimitive() || !o.getAsJsonPrimitive("hidden").isBoolean()))
                throw new IllegalArgumentException("hidden must be boolean");
            var colors = new ArrayList<String>();
            for (var c : array(o,"colors")) colors.add(text(c,"colors"));
            Split split = null;
            if (o.has("child")) {
                var child = o.getAsJsonObject("child");
                fields(child,"at","every","points","distribution","placement","spinStep","layers");
                boolean modern=child.has("points");
                if (modern && child.has("every") || !modern && (child.has("distribution") || child.has("placement")))
                    throw new IllegalArgumentException("Use points instead of every for configurable splits");
                split = new Split(integer(child,"at",0),modern?null:integer(child,"every",1),
                    modern?integer(child,"points",0):null,
                    modern?(child.has("distribution")?Distribution.valueOf(text(child.get("distribution"),"distribution")):Distribution.uniform):null,
                    modern?(child.has("placement")?Placement.valueOf(text(child.get("placement"),"placement")):Placement.parent):null,
                    (float)number(child,"spinStep",0),readLayers(array(child,"layers"),depth+1));
            }
            String shape=text(o.get("shape"),"shape");
            Star star=o.has("star")?Star.valueOf(text(o.get("star"),"star")):Star.plain;
            result.add(new Layer(Shape.valueOf(shape), integer(o,"count",0),
                (float)number(o,"speed",0), colors, integer(o,"delay",0), integer(o,"life",55),
                integer(o,"trail",10), (float)number(o,"drag",.955), (float)number(o,"gravity",.018),
                (float)number(o,"size",.34), (float)number(o,"tilt",0), (float)number(o,"roll",0),
                (float)number(o,"jitter",.04), (float)number(o,"glowIntensity",1),
                (float)number(o,"trailBrightness",1), (float)number(o,"afterglowDecay",1), split, star, integer(o,"embers",100),
                o.has("hidden") && o.get("hidden").getAsBoolean(),(float)number(o,"twinkleRate",1),
                (float)number(o,"beeRange",1),(float)number(o,"blendTime",.2),(float)number(o,"crackleRange",1),
                o.has("curves")?Curves.parse(o.getAsJsonObject("curves")):Curves.EMPTY,
                o.has("accents")?Accents.read(o.getAsJsonObject("accents")):null));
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
        fields(o,"height","speed","trailColor","trailBrightness","path","radius","turns");
        var d=Launch.DEFAULT;
        return new Launch((float)number(o,"height",d.height),(float)number(o,"speed",d.speed),
            o.has("trailColor")?text(o.get("trailColor"),"trailColor"):d.trailColor,
            (float)number(o,"trailBrightness",d.trailBrightness),
            o.has("path")?Path.valueOf(text(o.get("path"),"launch.path")):d.path,
            (float)number(o,"radius",d.radius),(float)number(o,"turns",d.turns));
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
        fields(o,"version","name","seed","layers","flash","launch","launchSmoke","burstSmoke","casing","paper","band"); // Ignore the obsolete manual band setting.
        Flash flash = Flash.DEFAULT;
        if (o.has("flash")) {
            if (!o.get("flash").isJsonObject()) throw new IllegalArgumentException("Expected flash object");
            var f = o.getAsJsonObject("flash");
            fields(f,"color","brightness","duration");
            flash = new Flash(f.has("color") ? text(f.get("color"),"flash.color") : "auto",
                (float)number(f,"brightness",1),integer(f,"duration",16));
        }
        return new ShellDesign(integer(o,"version",0), text(o.get("name"),"name"),
            integer(o,"seed",42), readLayers(array(o,"layers"),1), flash, readLaunch(o),
            readSmoke(o,"launchSmoke",Smoke.LIFT), readSmoke(o,"burstSmoke",Smoke.BURST),
            o.has("casing") ? readCasing(text(o.get("casing"),"casing")) : Casing.cylinder,
            o.has("paper") ? Paper.valueOf(text(o.get("paper"),"paper")) : Paper.natural);
    }
}
