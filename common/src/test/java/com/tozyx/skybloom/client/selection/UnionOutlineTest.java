package com.tozyx.skybloom.client.selection;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UnionOutlineTest {
    private static final String[] FACES={"west","east","down","up","north","south"};

    private static SelectionMesh box(Vec3 low,Vec3 high,Set<String> faces) {
        var mesh=new SelectionMesh();
        var v=new Vec3[8];
        for (int i=0;i<8;i++) v[i]=new Vec3((i&1)==0?low.x:high.x,(i&2)==0?low.y:high.y,(i&4)==0?low.z:high.z);
        for (int i=0;i<3;i++) {
            int a=1<<i,b=1<<((i+1)%3),c=1<<((i+2)%3);
            if (faces.contains(FACES[2*i])) mesh.quad(v[0],v[c],v[b+c],v[b]);
            if (faces.contains(FACES[2*i+1])) mesh.quad(v[a],v[a+b],v[7],v[a+c]);
        }
        return mesh;
    }

    private static SelectionMesh cube(double x,double y,double z,double w) {
        return box(new Vec3(x,y,z),new Vec3(x+w,y+w,z+w),Set.of(FACES));
    }

    @Test void hiddenBlockAndOverlappingFlushFacesHaveNoSeams() {
        var base=cube(0,0,0,1);
        base.append(cube(.1,.1,.1,.5),p->p);
        base.append(cube(.5,0,0,1),p->p);
        base.append(cube(1.5,0,0,1),p->p);
        var lines=base.lines();
        assertEquals(12,lines.size());
        assertEquals(18,lines.stream().mapToDouble(e->e.a().distanceTo(e.b())).sum(),1e-5);
    }

    @Test void penetratingPostCreatesFourNewCreasesAndNoBuriedEnds() {
        var base=cube(0,0,0,1);
        base.append(cube(.25,.75,.25,.5),p->p);
        var lines=base.lines();
        assertEquals(24,lines.size());
        assertEquals(4,lines.stream().filter(e->e.a().y==1 && e.b().y==1 &&
            e.a().x>0 && e.a().x<1).count());
        var tilted=new SelectionMesh();
        tilted.append(base,p->SelectionMesh.rotate(p,Vec3.ZERO,37,29));
        assertEquals(24,tilted.lines().size());
    }

    @Test void openStaveRotatesThroughStationaryBase() {
        var base=cube(0,0,0,1);
        var wall=box(new Vec3(.4,.7,.45),new Vec3(.6,1.4,.55),Set.of("down","up","north","south"));
        base.append(wall,p->SelectionMesh.rotate(p,new Vec3(.5,1,.5),37,30));
        var lines=base.lines();
        // No end faces on either narrow side. Only the two broad faces add creases.
        assertEquals(2,lines.stream().filter(e->Math.abs(e.a().y-1)<1e-5 &&
            Math.abs(e.b().y-1)<1e-5 && e.a().x>.1 && e.a().x<.9).count());
        for (var edge:lines) {
            Vec3 p=edge.a().add(edge.b()).scale(.5);
            if (p.x>.1 && p.x<.9 && p.z>.1 && p.z<.9)
                assertTrue(p.y>=1-1e-5,"Buried stave edge "+edge);
        }
    }

    @Test void paperIsClippedButNeverCutsIntoTheBlock() {
        var mesh=cube(0,0,0,1);
        mesh.quad(new Vec3(.5,.5,.5),new Vec3(1.5,.5,.5),new Vec3(1.5,.8,.5),new Vec3(.5,.8,.5));
        assertEquals(15,mesh.lines().size());
        assertTrue(mesh.lines().stream().noneMatch(e->e.a().x==.5 || e.b().x==.5));
    }

    private static Vec3 vector(JsonArray a) {
        return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble()).scale(1./16);
    }

    private static SelectionMesh model(String name) throws IOException {
        var mesh=new SelectionMesh();
        try (var in=UnionOutlineTest.class.getResourceAsStream("/assets/skybloom/models/block/"+name+".json");
             var reader=new InputStreamReader(in,StandardCharsets.UTF_8)) {
            for (var obj:JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements")) {
                var e=obj.getAsJsonObject();
                var part=box(vector(e.getAsJsonArray("from")),vector(e.getAsJsonArray("to")),e.getAsJsonObject("faces").keySet());
                var r=e.getAsJsonObject("rotation");
                if (r==null) mesh.append(part,p->p);
                else {
                    var pivot=vector(r.getAsJsonArray("origin"));
                    float angle=(float)Math.toRadians(r.get("angle").getAsDouble());
                    mesh.append(part,p->{
                        var v=p.subtract(pivot).toVector3f();
                        switch (r.get("axis").getAsString()) {
                            case "x" -> v.rotateX(angle);
                            case "y" -> v.rotateY(angle);
                            case "z" -> v.rotateZ(angle);
                        }
                        return pivot.add(v.x,v.y,v.z);
                    });
                }
            }
        }
        return mesh;
    }

    @Test void shippedModels() throws IOException {
        for (String name:List.of("firework_box","firework_table","launch_tube","launch_tube_loaded","tube_base")) {
            var mesh=model(name);
            if (name.equals("tube_base")) mesh.append(model("tube_barrel_loaded"),
                p->SelectionMesh.rotate(p,new Vec3(.5,3.5/16,.5),45,30));
            var lines=mesh.lines();
            System.out.println(name+" lines="+lines.size());
            assertFalse(lines.isEmpty());
            assertTrue(lines.stream().allMatch(e->e.a().distanceTo(e.b())>1e-6));
            if (name.equals("firework_box")) assertEquals(24,lines.size());
        }
    }
}
