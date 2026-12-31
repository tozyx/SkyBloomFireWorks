package com.tozyx.skybloom.engine;

import com.google.gson.*;
import java.util.*;
import java.util.function.Consumer;

/** Only validated snapshots are published to the viewport, undo stack and serializer. */
public final class DesignSession {
    public record Row(List<Integer> path, ShellDesign.Layer layer, int start) {
        public int depth() { return path.size()-1; }
    }
    private record State(ShellDesign design, List<Integer> path) {}
    private static final Gson CLIPBOARD_JSON=new Gson();
    private State state;
    private final Deque<State> past = new ArrayDeque<>(), future = new ArrayDeque<>();
    private List<Row> rows;
    private int selected;
    private LayeredBurst burst;
    private WillowLaunch preview;
    public WillowLaunch preview() { return preview; }

    public DesignSession(ShellDesign design) { apply(new State(design, List.of(0))); }
    public ShellDesign design() { return state.design; }
    public LayeredBurst burst() { return burst; }
    public List<Row> rows() { return rows; }
    public int index() { return selected; }
    public Row row() { return rows.get(selected); }
    public void select(int n) {
        state = new State(design(), rows.get(n).path);
        selected = n;
    }

    private static void flatten(List<Row> rows, List<ShellDesign.Layer> layers, List<Integer> parent, int base) {
        for (int i=0; i<layers.size(); i++) {
            var path = new ArrayList<>(parent);
            path.add(i);
            var layer = layers.get(i);
            int start = base + layer.delay();
            rows.add(new Row(List.copyOf(path), layer, start));
            if (layer.child()!=null) flatten(rows, layer.child().layers(), path, start + layer.child().at());
        }
    }

    public void appearance(ShellDesign.Casing style,ShellDesign.Paper paper) {
        if (style!=design().casing() || paper!=design().paper())
            commit(new State(design().withAppearance(style,paper),state.path));
    }

    private void apply(State next) {
        // Casing changes reuse all immutable simulation inputs, including during undo/redo.
        if (state!=null && state.path.equals(next.path) && state.design.layers()==next.design.layers()
                && state.design.seed()==next.design.seed() && state.design.launch()==next.design.launch()
                && state.design.flash()==next.design.flash() && state.design.launchSmoke()==next.design.launchSmoke()
                && state.design.burstSmoke()==next.design.burstSmoke()) {
            state=next;
            return;
        }
        var tree = new ArrayList<Row>();
        flatten(tree, next.design.layers(), List.of(), 0);
        int n=0;
        while (!tree.get(n).path.equals(next.path)) n++;
        burst = new LayeredBurst(next.design, 0);
        preview = new WillowLaunch(next.design,burst);
        state = next;
        rows = List.copyOf(tree);
        selected = n;
    }

    private State gestureStart;

    public void beginGesture() {
        gestureStart=state;
    }

    public void endGesture(boolean cancel) {
        var start=gestureStart;
        gestureStart=null;
        if (start==null || start.equals(state)) return;
        if (cancel) apply(start);
        else remember(start);
    }

    private void commit(State next) {
        if (state.equals(next)) return;
        var old = state;
        apply(next);
        if (gestureStart==null) remember(old);
    }

    private void remember(State old) {
        past.push(old);
        if (past.size()>48) past.removeLast();
        future.clear();
    }
    public void load(ShellDesign design) { commit(new State(design, List.of(0))); }
    public boolean canUndo() { return !past.isEmpty(); }
    public boolean canRedo() { return !future.isEmpty(); }
    public void undo() { if (canUndo()) { future.push(state); apply(past.pop()); } }
    public void redo() { if (canRedo()) { past.push(state); apply(future.pop()); } }

    private JsonObject json() { return JsonParser.parseString(design().toJson()).getAsJsonObject(); }
    private static JsonObject node(JsonObject root, List<Integer> path) {
        JsonObject current = root;
        for (int i=0; i<path.size(); i++) {
            if (i>0) current = current.getAsJsonObject("child");
            current = current.getAsJsonArray("layers").get(path.get(i)).getAsJsonObject();
        }
        return current;
    }
    private void save(JsonObject root, List<Integer> path) {
        commit(new State(ShellDesign.parse(root.toString()), List.copyOf(path)));
    }
    public void change(Consumer<JsonObject> edit) {
        var root = json();
        edit.accept(node(root,state.path));
        save(root,state.path);
    }
    public void splitSetting(String key,String value) {
        var layer=row().layer();
        change(o -> {
            var child=o.getAsJsonObject("child");
            child.remove("every");
            child.addProperty("points",layer.child().pointCount(layer.count()));
            if (key.equals("points")) child.addProperty(key,new java.math.BigDecimal(value).intValueExact());
            else child.addProperty(key,value);
        });
    }

    public void changeSection(String key,Consumer<JsonObject> edit) {
        var root=json();
        edit.accept(root.getAsJsonObject(key));
        save(root,state.path);
    }

    public void flash(ShellDesign.Flash flash) {
        var d = design();
        commit(new State(new ShellDesign(d.version(), d.name(), d.seed(), d.layers(), flash,d.launch(),d.launchSmoke(),d.burstSmoke(),d.casing(),d.paper()),state.path));
    }

    public void metadata(String name, int seed) {
        var d=design();
        commit(new State(new ShellDesign(1,name,seed,d.layers(),d.flash(),d.launch(),d.launchSmoke(),d.burstSmoke(),d.casing(),d.paper()),state.path));
    }

    private static JsonObject fresh(boolean child) {
        var layer = new JsonObject();
        layer.addProperty("shape","sphere");
        layer.addProperty("speed",child ? .48 : 1.7);
        layer.addProperty("count",child ? 32 : 160);
        layer.addProperty("life",child ? 35 : 55);
        layer.add("colors",JsonParser.parseString("[\"#FFF6D1\",\"#FF9933\"]"));
        return layer;
    }
    private static final class Defaults {
        static final JsonObject ROOT=JsonParser.parseString(blank().toJson()).getAsJsonObject();
        static final JsonObject LAYER=ROOT.getAsJsonArray("layers").get(0).getAsJsonObject();
        static final JsonObject CHILD=fresh(true);
        static final JsonObject ACCENTS=CLIPBOARD_JSON.toJsonTree(ShellDesign.Accents.DEFAULT).getAsJsonObject();
    }

    /** Match the defaults used when creating a layer or attaching its first child. */
    public String numericDefault(String key) {
        var layer=row().layer();
        if (key.startsWith("accents.")) return Defaults.ACCENTS.get(key.substring(8)).getAsString();
        int dot=key.indexOf('.');
        if (dot>=0) return Defaults.ROOT.getAsJsonObject(key.substring(0,dot)).get(key.substring(dot+1)).getAsString();
        return switch (key) {
            case "seed" -> Defaults.ROOT.get(key).getAsString();
            case "duration","brightness" -> Defaults.ROOT.getAsJsonObject("flash").get(key).getAsString();
            case "at" -> Integer.toString(Math.min(20,layer.life()));
            case "points" -> Integer.toString(Math.min(layer.count(),10));
            case "spinStep" -> "0";
            default -> (row().depth()>0 && Defaults.CHILD.has(key) ? Defaults.CHILD : Defaults.LAYER).get(key).getAsString();
        };
    }

    public static ShellDesign blank() {
        return blank("Untitled");
    }

    public static ShellDesign blank(String name) {
        return ShellDesign.parse("{\"version\":1,\"name\":"+CLIPBOARD_JSON.toJson(name)+",\"layers\":["+fresh(false)+"]}");
    }
    public enum Action { ADD, CHILD, COPY, DELETE, UP, DOWN }
    /** Insert an immutable snapshot beside the selected layer, preserving its entire subtree. */
    public void insertLayer(ShellDesign.Layer snapshot) {
        JsonObject root=json();
        var path=new ArrayList<>(state.path);
        int index=path.removeLast()+1;
        JsonObject parent=node(root,path);
        JsonArray group=(path.isEmpty()?root:parent.getAsJsonObject("child")).getAsJsonArray("layers");
        group.asList().add(index,CLIPBOARD_JSON.toJsonTree(snapshot));
        path.add(index);
        save(root,path);
    }

    public enum Placement { AFTER, CHILD, REPLACE }
    public void applyTemplate(ShellDesign.Layer snapshot,Placement placement) {
        if (placement==Placement.AFTER) { insertLayer(snapshot); return; }
        var root=json();
        var path=new ArrayList<>(state.path);
        JsonObject target=node(root,path);
        var copy=CLIPBOARD_JSON.toJsonTree(snapshot).getAsJsonObject();
        if (placement==Placement.REPLACE) {
            target.entrySet().clear();
            copy.entrySet().forEach(e->target.add(e.getKey(),e.getValue()));
        } else {
            JsonArray children=childrenOf(target,1);
            path.add(children.size());
            children.add(copy);
        }
        save(root,path);
    }

    private JsonArray childrenOf(JsonObject layer,int points) {
        if (!layer.has("child")) {
            var split=new JsonObject();
            split.addProperty("at",Math.min(20,row().layer.life()));
            split.addProperty("points",points);
            split.add("layers",new JsonArray());
            layer.add("child",split);
        }
        return layer.getAsJsonObject("child").getAsJsonArray("layers");
    }

    public void toggleHidden(int index) {
        var root=json();
        Row target=rows.get(index);
        node(root,target.path()).addProperty("hidden",!target.layer.hidden());
        save(root,state.path);
    }

    public void applyColors(List<String> colors) {
        applyColors(colors,null);
    }

    public void applyColors(List<String> colors,ShellDesign.Curve gradient) {
        change(layer->{
            layer.add("colors",CLIPBOARD_JSON.toJsonTree(colors));
            var curves=layer.getAsJsonObject("curves");
            if (gradient==null) curves.remove("gradient");
            else curves.add("gradient",CLIPBOARD_JSON.toJsonTree(gradient));
        });
    }

    public void edit(Action action) {
        JsonObject root = json();
        var path = new ArrayList<>(state.path);
        int i = path.removeLast();
        JsonObject parent = node(root,path);
        JsonArray group = (path.isEmpty()?root:parent.getAsJsonObject("child")).getAsJsonArray("layers");
        JsonObject layer = group.get(i).getAsJsonObject();
        switch (action) {
            case CHILD -> {
                var children = childrenOf(layer,Math.min(row().layer.count(),10));
                path.add(i);
                path.add(children.size());
                children.add(fresh(true));
            }
            case ADD, COPY -> {
                path.add(group.size());
                group.add(action==Action.COPY ? layer.deepCopy() : fresh(!state.path.subList(0,state.path.size()-1).isEmpty()));
            }
            case DELETE -> {
                group.remove(i);
                if (group.isEmpty()) {
                    if (path.isEmpty()) throw new IllegalArgumentException("Keep one root layer");
                    parent.remove("child");
                } else path.add(Math.min(i, group.size()-1));
            }
            case UP, DOWN -> {
                int target = i + (action==Action.UP ? -1 : 1);
                if (target<0 || target>=group.size()) return;
                group.set(i,group.get(target));
                group.set(target,layer);
                path.add(target);
            }
        }
        save(root,path);
    }
}
