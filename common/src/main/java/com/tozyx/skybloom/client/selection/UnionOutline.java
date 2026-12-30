package com.tozyx.skybloom.client.selection;

import com.tozyx.skybloom.client.selection.SelectionMesh.Edge;
import com.tozyx.skybloom.client.selection.SelectionMesh.Face;
import java.util.*;
import net.minecraft.world.phys.Vec3;

/** Build boundary edges once per cached model pose. All distances are in block units. */
final class UnionOutline {
    private static final double EPS=2e-5;
    private static final int MAX_FACES=384, MAX_LINES=4096;
    private final List<Box> solids=new ArrayList<>();
    private final List<Face> sheets=new ArrayList<>();
    private final List<Edge> result=new ArrayList<>();
    private final double[] interval=new double[2];
    private double[] cuts;

    // A pair of opposite rectangles defines a possible oriented box. Require a second
    // pair of side faces too. Blockbench often omits both end faces of a barrel stave.
    private record Box(Vec3 center,Vec3[] axes,double[] half,List<Face> sides) {
        static Box between(Face a,Face b) {
            if (a.normal().dot(b.normal())>-1+EPS) return null;
            Vec3 ac=a.a().add(a.c()).scale(.5), bc=b.a().add(b.c()).scale(.5);
            Vec3 delta=ac.subtract(bc);
            double depth=delta.dot(a.normal());
            if (depth<EPS || delta.subtract(a.normal().scale(depth)).lengthSqr()>EPS*EPS) return null;
            Vec3 x=a.b().subtract(a.a()), y=a.d().subtract(a.a());
            Box box=new Box(ac.add(bc).scale(.5),new Vec3[]{x.normalize(),y.normalize(),a.normal()},
                new double[]{x.length()/2,y.length()/2,depth/2},new ArrayList<>());
            return box.side(b)>=0 ? box:null;
        }

        int side(Face f) {
            Vec3 offset=f.a().add(f.c()).scale(.5).subtract(center);
            for (int i=0;i<3;i++) {
                double dot=axes[i].dot(f.normal());
                if (Math.abs(dot)<1-EPS) continue;
                if (offset.subtract(axes[i].scale(Math.copySign(half[i],dot))).lengthSqr()>EPS*EPS) return -1;
                if (!corner(f.a()) || !corner(f.b()) || !corner(f.c()) || !corner(f.d())) return -1;
                return i*2+(dot>0?1:0);
            }
            return -1;
        }

        boolean corner(Vec3 point) {
            Vec3 v=point.subtract(center);
            for (int i=0;i<3;i++) if (Math.abs(Math.abs(v.dot(axes[i]))-half[i])>EPS) return false;
            return true;
        }

        boolean clip(Vec3 p,Vec3 d,double[] range) {
            Vec3 v=p.subtract(center);
            for (int i=0;i<3;i++) {
                double a=v.dot(axes[i]), b=d.dot(axes[i]);
                if (Math.abs(b)<EPS) {
                    if (Math.abs(a)>half[i]+EPS) return false;
                } else {
                    double t=-a/b,r=half[i]/Math.abs(b);
                    range[0]=Math.max(range[0],t-r);
                    range[1]=Math.min(range[1],t+r);
                    if (range[0]>range[1]+EPS) return false;
                }
            }
            return true;
        }
    }

    private void recover(List<Face> faces) {
        var remaining=new LinkedHashSet<>(faces);
        for (Face a:faces) {
            if (!remaining.contains(a)) continue;
            Box best=null;
            for (Face b:remaining) {
                Box box=Box.between(a,b);
                if (box==null) continue;
                int mask=0;
                for (Face f:remaining) {
                    int side=box.side(f);
                    if (side<0) continue;
                    mask|=1<<side;
                    box.sides.add(f);
                }
                if (Integer.bitCount(mask & (mask>>1) & 21)<2) continue;
                if (best==null || box.sides.size()>best.sides.size()) best=box;
                if (mask==63) break;
            }
            if (best!=null) {
                solids.add(best);
                remaining.removeAll(best.sides);
            }
        }
        sheets.addAll(remaining);
    }

    static List<Edge> build(List<Face> faces,List<Edge> fallback) {
        if (faces.size()>MAX_FACES) return fallback;
        var builder=new UnionOutline();
        builder.recover(faces);
        if (builder.solids.isEmpty()) return fallback;
        builder.cuts=new double[2+2*builder.solids.size()];
        for (int i=0;i<builder.solids.size();i++) {
            Box a=builder.solids.get(i);
            for (Face f:a.sides) builder.perimeter(f,false);
            for (int j=0;j<i;j++) {
                Box b=builder.solids.get(j);
                for (Face f:a.sides) for (Face g:b.sides) builder.intersection(a,b,f,g);
                if (builder.result.size()>MAX_LINES) return fallback;
            }
        }
        for (Face f:builder.sheets) builder.perimeter(f,true);
        return builder.result.isEmpty()?fallback:List.copyOf(builder.result);
    }

    private void perimeter(Face f,boolean sheet) {
        segment(f.a(),f.b(),sheet);
        segment(f.b(),f.c(),sheet);
        segment(f.c(),f.d(),sheet);
        segment(f.d(),f.a(),sheet);
    }

    // The concave crease where two faces cross need not coincide with any source edge.
    private void intersection(Box a,Box b,Face f,Face g) {
        Vec3 n=f.normal(),m=g.normal(),cross=n.cross(m);
        double sq=cross.lengthSqr();
        if (sq<EPS*EPS) return;
        Vec3 p=f.a().add(cross.cross(n).scale(m.dot(g.a().subtract(f.a()))/sq));
        Vec3 d=cross.scale(1/Math.sqrt(sq));
        interval[0]=Double.NEGATIVE_INFINITY;
        interval[1]=Double.POSITIVE_INFINITY;
        if (a.clip(p,d,interval) && b.clip(p,d,interval) && interval[1]-interval[0]>EPS)
            segment(p.add(d.scale(interval[0])),p.add(d.scale(interval[1])),false);
    }

    private void segment(Vec3 a,Vec3 b,boolean sheet) {
        double length=a.distanceTo(b);
        if (length<EPS) return;
        Vec3 d=b.subtract(a).scale(1/length);
        int count=2;
        cuts[0]=0;
        cuts[1]=length;
        for (Box box:solids) {
            interval[0]=0;
            interval[1]=length;
            if (!box.clip(a,d,interval)) continue;
            cuts[count++]=interval[0];
            cuts[count++]=interval[1];
        }
        Arrays.sort(cuts,0,count);
        double start=0;
        for (int i=1;i<count;i++) {
            double end=cuts[i];
            if (end-start<EPS) continue;
            if (visible(a.add(d.scale((start+end)*.5)),d,sheet))
                merge(a.add(d.scale(start)),a.add(d.scale(end)),d);
            start=end;
        }
    }

    // Intersect the local solid with a plane normal to the candidate edge. A smooth
    // patch has just two opposite boundary rays. A buried edge has none.
    private boolean visible(Vec3 p,Vec3 dir,boolean sheet) {
        List<List<Vec3>> wedges=new ArrayList<>();
        List<Double> angles=new ArrayList<>();
        Vec3 u=dir.cross(Math.abs(dir.x)<.8?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
        Vec3 v=dir.cross(u);
        outer: for (Box box:solids) {
            Vec3 offset=p.subtract(box.center);
            List<Vec3> walls=null;
            for (int i=0;i<3;i++) {
                double k=offset.dot(box.axes[i]),gap=box.half[i]-Math.abs(k);
                if (gap < -EPS) continue outer;
                if (gap<=EPS) {
                    if (walls==null) walls=new ArrayList<>(2);
                    walls.add(k<0?box.axes[i].reverse():box.axes[i]);
                }
            }
            if (walls==null) return false;
            wedges.add(walls);
            for (Vec3 wall:walls) {
                double angle=Math.atan2(wall.dot(v),wall.dot(u))+Math.PI/2;
                if (angle<0) angle+=Math.TAU;
                angles.add(angle);
                angles.add(angle<Math.PI?angle+Math.PI:angle-Math.PI);
            }
        }
        if (angles.isEmpty()) return sheet;
        angles.sort(null);
        boolean first=false,last=false,anyOutside=false,started=false;
        double firstAngle=0;
        List<Double> transitions=new ArrayList<>(2);
        for (int i=0;i<angles.size();i++) {
            double a=angles.get(i),b=i+1<angles.size()?angles.get(i+1):angles.getFirst()+Math.TAU;
            if (b-a<EPS) continue;
            Vec3 sample=u.scale(Math.cos((a+b)/2)).add(v.scale(Math.sin((a+b)/2)));
            boolean in=inside(wedges,sample);
            if (!in) anyOutside=true;
            if (!started) {
                first=in;
                firstAngle=a;
                started=true;
            } else if (in!=last) transitions.add(a);
            last=in;
        }
        if (first!=last) transitions.add(firstAngle);
        if (sheet) return anyOutside;
        return transitions.size()>2 || (transitions.size()==2 &&
            Math.abs(transitions.get(1)-transitions.get(0)-Math.PI)>EPS);
    }

    private static boolean inside(List<List<Vec3>> wedges,Vec3 sample) {
        outer: for (var wedge:wedges) {
            for (var n:wedge) if (sample.dot(n)>0) continue outer;
            return true;
        }
        return false;
    }

    private void merge(Vec3 a,Vec3 b,Vec3 dir) {
        double lo=0,hi=a.distanceTo(b);
        for (int i=result.size()-1;i>=0;i--) {
            Edge e=result.get(i);
            Vec3 x=e.a().subtract(a),y=e.b().subtract(a);
            double s=x.dot(dir),t=y.dot(dir);
            if (Math.max(s,t)<lo-EPS || Math.min(s,t)>hi+EPS) continue;
            if (x.cross(dir).lengthSqr()>EPS*EPS || y.cross(dir).lengthSqr()>EPS*EPS) continue;
            lo=Math.min(lo,Math.min(s,t));
            hi=Math.max(hi,Math.max(s,t));
            result.remove(i);
        }
        result.add(new Edge(a.add(dir.scale(lo)),a.add(dir.scale(hi))));
    }
}
