package com.tozyx.skybloom.client.selection;

import com.google.gson.*;
import com.tozyx.skybloom.SkyBloom;
import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Optional visual geometry only. Never substituted for the picked or physical shape. */
final class OutlineModel {
    private static final String[] SIDES={"west","east","down","up","north","south"};
    private static final Map<String,Optional<SelectionMesh>> MODELS=new HashMap<>();
    private static final double MIN_LENGTH=.125/16;

    static void clear() { MODELS.clear(); }

    static List<SelectionMesh.Edge> filtered(SelectionMesh outline) {
        var lines=outline.lines();
        var kept=lines.stream().filter(e->e.a().distanceToSqr(e.b())>=MIN_LENGTH*MIN_LENGTH).toList();
        return kept.isEmpty()?lines:kept;
    }

    static SelectionMesh find(String name,boolean loaded) {
        var general=MODELS.computeIfAbsent(name,OutlineModel::load);
        if (!loaded || general.isPresent()) return general.orElse(null);
        return MODELS.computeIfAbsent(name+"_loaded",OutlineModel::load).orElse(null);
    }

    private static Optional<SelectionMesh> load(String name) {
        var id=ResourceLocation.fromNamespaceAndPath(SkyBloom.ID,"models/block/"+name+"_outline.json");
        var resource=Minecraft.getInstance().getResourceManager().getResource(id);
        if (resource.isEmpty()) return Optional.empty();
        try (var reader=resource.get().openAsReader()) {
            return Optional.of(read(reader));
        } catch (IOException | RuntimeException error) {
            System.getLogger("SkyBloom").log(System.Logger.Level.WARNING,"Invalid outline "+id,error);
            return Optional.empty();
        }
    }

    private static Vec3 point(JsonElement element) {
        var a=element.getAsJsonArray();
        if (a.size()!=3) throw new IllegalArgumentException("Expected three coordinates");
        var p=new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
        if (!(p.lengthSqr()<=128*128)) throw new IllegalArgumentException("Invalid outline coordinate");
        return p.scale(1./16);
    }

    static SelectionMesh read(Reader reader) {
        var mesh=new SelectionMesh();
        var elements=JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements");
        if (elements.size()>128) throw new IllegalArgumentException("Too many outline elements");
        for (var element:elements) {
            var e=element.getAsJsonObject();
            var low=point(e.get("from"));
            var high=point(e.get("to"));
            var faces=e.getAsJsonObject("faces");
            Vec3[] vertices=new Vec3[8];
            for (int i=0;i<8;i++) vertices[i]=new Vec3((i&1)==0?low.x:high.x,
                (i&2)==0?low.y:high.y,(i&4)==0?low.z:high.z);
            if (e.has("rotation")) rotate(vertices,e.getAsJsonObject("rotation"));
            for (int i=0;i<3;i++) {
                int a=1<<i,b=1<<((i+1)%3),c=1<<((i+2)%3);
                if (faces==null || faces.has(SIDES[2*i]))
                    mesh.quad(vertices[0],vertices[c],vertices[b+c],vertices[b]);
                if (faces==null || faces.has(SIDES[2*i+1]))
                    mesh.quad(vertices[a],vertices[a+b],vertices[7],vertices[a+c]);
            }
        }
        if (mesh.faces.isEmpty()) throw new IllegalArgumentException("Empty outline");
        return mesh;
    }

    private static void rotate(Vec3[] points,JsonObject rotation) {
        var pivot=point(rotation.get("origin"));
        double angle=Math.toRadians(rotation.get("angle").getAsDouble());
        boolean rescale=rotation.has("rescale") && rotation.get("rescale").getAsBoolean();
        if (!Double.isFinite(angle) || (rescale && Math.abs(Math.cos(angle))<.01))
            throw new IllegalArgumentException("Invalid outline rotation");
        double scale=rescale?1/Math.abs(Math.cos(angle)):1;
        double s=Math.sin(angle)*scale,c=Math.cos(angle)*scale;
        for (int i=0;i<8;i++) {
            Vec3 p=points[i].subtract(pivot);
            points[i]=pivot.add(switch (rotation.get("axis").getAsString()) {
                case "x" -> new Vec3(p.x,c*p.y-s*p.z,s*p.y+c*p.z);
                case "y" -> new Vec3(c*p.x+s*p.z,p.y,c*p.z-s*p.x);
                case "z" -> new Vec3(c*p.x-s*p.y,s*p.x+c*p.y,p.z);
                default -> throw new IllegalArgumentException("Invalid rotation axis");
            });
        }
    }
}
