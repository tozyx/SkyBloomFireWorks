package com.tozyx.skybloom.client.editor;

import com.google.gson.*;
import com.tozyx.skybloom.SkyBloom;
import com.tozyx.skybloom.engine.ShellDesign;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static com.tozyx.skybloom.client.UiText.tr;

/** Local snapshots. Inserted designs never refer back to a file. */
final class PresetLibrary {
    enum Kind {
        LAYER("templates","preset.layer"), COLORS("palettes","preset.colors");
        final String folder,label;
        Kind(String folder,String label) { this.folder=folder; this.label=label; }
    }
    private static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();
    private static final Set<String> LAYERS=Set.of("golden_willow","kamuro","silver_crown",
        "bees","color_chrysanthemum","stardust");
    private static final Map<String,List<String>> COLORS=Map.of(
        "gold",List.of("#FFFADA","#FFDB68","#FFAE32","#EB6220","#782809"),
        "moon",List.of("#FFFFFF","#D6F8FF","#A3BAFF","#6479BE"),
        "aurora",List.of("#E7FFFF","#35FFD6","#577CFF","#C77DFF"),
        "blossom",List.of("#FFF0F7","#FF91B8","#FD4968","#A51E53"),
        "rainbow",List.of("#FF3856","#FFCB49","#76FF90","#30DFFF","#926CFF"),
        "flame",List.of("#FFF4BC","#FF9D30","#ED3C26","#731828"));

    static final Path DIRECTORY=Path.of("schematics",SkyBloom.ID);
    private final Path root;
    PresetLibrary(Path gameDirectory) { this.root=gameDirectory.resolve(DIRECTORY); }

    private Path folder(Kind kind) { return root.resolve(kind.folder); }
    private static boolean valid(String name) {
        return name.matches("[a-zA-Z0-9_一-鿿-]{1,48}") &&
            !name.matches("(?i)con|aux|prn|nul|com[0-9]|lpt[0-9]");
    }
    Path path(Kind kind,String name) {
        if (!valid(name)) throw new IllegalArgumentException(tr("preset.invalid"));
        return folder(kind).resolve(name+".json");
    }

    List<String> names(Kind kind) throws IOException {
        List<String> result=new ArrayList<>();
        Path dir=folder(kind);
        Files.createDirectories(dir);
        try (var stream=Files.list(dir)) {
            stream.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
                .map(p->p.getFileName().toString()).filter(s->s.endsWith(".json"))
                .map(s->s.substring(0,s.length()-5)).filter(PresetLibrary::valid).sorted().forEach(result::add);
        }
        (kind==Kind.LAYER?LAYERS:COLORS.keySet()).stream().sorted().forEach(n->result.add("@"+n));
        return result;
    }

    void save(Kind kind,String name,ShellDesign.Layer layer,boolean replace) throws IOException {
        JsonObject obj=new JsonObject();
        if (kind==Kind.LAYER) obj.add("layer",JSON.toJsonTree(layer));
        else {
            obj.add("colors",JSON.toJsonTree(layer.colors()));
            if (layer.curves().gradient()!=null) obj.add("gradient",JSON.toJsonTree(layer.curves().gradient()));
        }
        DesignerFiles.writeText(path(kind,name),JSON.toJson(obj),replace);
    }

    private static JsonObject read(Path path) throws IOException {
        return JsonParser.parseString(DesignerFiles.readText(path)).getAsJsonObject();
    }

    ShellDesign.Layer layer(String name) throws IOException {
        if (!name.startsWith("@")) return layer(path(Kind.LAYER,name));
        String id=name.substring(1);
        if (!LAYERS.contains(id)) throw new IOException(tr("preset.unknown"));
        try (var in=PresetLibrary.class.getResourceAsStream("/assets/"+SkyBloom.ID+"/templates/"+id+".json")) {
            if (in==null) throw new IOException(tr("preset.missing"));
            return parseLayer(JsonParser.parseString(new String(in.readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject());
        }
    }

    static ShellDesign.Layer layer(Path path) throws IOException {
        return parseLayer(read(path));
    }

    private static ShellDesign.Layer parseLayer(JsonObject root) {
        var layer=root.get("layer");
        if (layer==null || !layer.isJsonObject()) throw new IllegalArgumentException(tr("preset.choose"));
        return ShellDesign.parseLayer(layer.getAsJsonObject());
    }

    ShellDesign.Curve gradient(String name) throws IOException {
        return name.startsWith("@")?null:gradient(read(path(Kind.COLORS,name)));
    }

    static ShellDesign.Curve gradient(JsonObject root) {
        return root.has("gradient")?ShellDesign.Curve.parse(root.getAsJsonObject("gradient")):null;
    }

    List<String> colors(String name) throws IOException {
        if (!name.startsWith("@")) return colors(path(Kind.COLORS,name));
        var colors=COLORS.get(name.substring(1));
        if (colors==null) throw new IOException(tr("preset.unknown_colors"));
        return colors;
    }

    static List<String> colors(Path path) throws IOException {
        var colors=read(path).getAsJsonArray("colors");
        if (colors==null || colors.size()<2 || colors.size()>16) throw new IllegalArgumentException(tr("preset.length"));
        List<String> list=new ArrayList<>();
        for (var color:colors) {
            String hex=color.getAsString();
            if (!hex.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException(tr("preset.hex"));
            list.add(hex);
        }
        return List.copyOf(list);
    }
}
