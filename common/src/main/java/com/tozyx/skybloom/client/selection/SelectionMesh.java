package com.tozyx.skybloom.client.selection;

import java.util.*;
import java.util.function.UnaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Block-local, double sided surfaces. No volume is needed for a paper flap. */
public final class SelectionMesh {
    private static final double EPS=1e-7;
    record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 normal) {}
    record Edge(Vec3 a,Vec3 b) {}
    public record Hit(double fraction,Direction side) {}
    final List<Face> faces=new ArrayList<>();
    private final Map<Edge,Vec3> normals=new LinkedHashMap<>();
    private final Set<Edge> seams=new HashSet<>();

    private static int compare(Vec3 a,Vec3 b) {
        int x=Double.compare(a.x,b.x), y=Double.compare(a.y,b.y);
        return x!=0?x:y!=0?y:Double.compare(a.z,b.z);
    }

    private void edge(Vec3 a,Vec3 b,Vec3 normal) {
        if (a.distanceToSqr(b)<EPS*EPS) return;
        Edge key=compare(a,b)<0?new Edge(a,b):new Edge(b,a);
        Vec3 old=normals.putIfAbsent(key,normal);
        if (old==null) return;
        // Opposite normals can be the two sides of a single paper sheet.
        double dot=old.dot(normal);
        if (dot>1-EPS) seams.add(key);
        else if (Math.abs(dot)<1-EPS) {
            seams.remove(key);
            normals.put(key,Vec3.ZERO);
        }
    }

    public void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d) {
        Vec3 n=b.subtract(a).cross(d.subtract(a));
        if (n.lengthSqr()<1e-18) return;
        n=n.scale(1/n.length());
        faces.add(new Face(a,b,c,d,n));
        edge(a,b,n); edge(b,c,n); edge(c,d,n); edge(d,a,n);
    }

    static Vec3 rotate(Vec3 point,Vec3 pivot,int yaw,int tilt) {
        // Same right-handed Y(-yaw) * X(tilt) transform as BoxCaps.
        var v=point.subtract(pivot).toVector3f()
            .rotateX((float)Math.toRadians(tilt)).rotateY((float)-Math.toRadians(yaw));
        return pivot.add(v.x,v.y,v.z);
    }

    void append(SelectionMesh source,UnaryOperator<Vec3> transform) {
        for (Face f:source.faces)
            quad(transform.apply(f.a),transform.apply(f.b),transform.apply(f.c),transform.apply(f.d));
    }

    public List<Edge> lines() {
        return UnionOutline.build(faces,normals.keySet().stream().filter(e->!seams.contains(e)).toList());
    }

    private static boolean inside(Vec3 p,Vec3 a,Vec3 b,Vec3 n) {
        return b.subtract(a).cross(p.subtract(a)).dot(n)>=-EPS;
    }

    public Hit cast(Vec3 origin,Vec3 delta) {
        double best=Double.POSITIVE_INFINITY;
        Direction side=null;
        for (Face f:faces) {
            double denom=delta.dot(f.normal);
            if (Math.abs(denom)<EPS) continue;
            double t=f.a.subtract(origin).dot(f.normal)/denom;
            if (t<0 || t>1 || t>=best) continue;
            Vec3 p=origin.add(delta.scale(t));
            if (!inside(p,f.a,f.b,f.normal) || !inside(p,f.b,f.c,f.normal)
                || !inside(p,f.c,f.d,f.normal) || !inside(p,f.d,f.a,f.normal)) continue;
            best=t;
            Vec3 n=denom>0?f.normal.reverse():f.normal;
            side=Direction.getNearest(n.x,n.y,n.z);
        }
        return side==null?null:new Hit(best,side);
    }
}
