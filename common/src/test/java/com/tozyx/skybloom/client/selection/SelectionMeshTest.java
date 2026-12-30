package com.tozyx.skybloom.client.selection;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SelectionMeshTest {
    @Test void flapHasTwoSidesAndNoDiagonal() {
        var mesh=new SelectionMesh();
        Vec3 a=new Vec3(0,.75,0), b=new Vec3(0,.75,1);
        Vec3 c=new Vec3(-.1435,.4035,1),d=new Vec3(-.1435,.4035,0);
        mesh.quad(a,b,c,d);
        mesh.quad(d,c,b,a);
        assertEquals(4,mesh.lines().size());
        var front=mesh.cast(new Vec3(-1,.57675,.5),new Vec3(2,0,0));
        var back=mesh.cast(new Vec3(1,.57675,.5),new Vec3(-2,0,0));
        assertEquals(1,front.fraction()+back.fraction(),1e-7);
        assertEquals(front.side(),back.side().getOpposite());
        assertNull(mesh.cast(new Vec3(-1,.8,.5),new Vec3(2,0,0)));
    }

    @Test void sharedSeamAndGap() {
        var mesh=new SelectionMesh();
        for (int i:new int[]{0,1,3})
            mesh.quad(new Vec3(i,0,0),new Vec3(i+1,0,0),new Vec3(i+1,1,0),new Vec3(i,1,0));
        assertEquals(10,mesh.lines().size());
        assertNull(mesh.cast(new Vec3(2.5,.5,-1),new Vec3(0,0,2)));
        assertNull(mesh.cast(new Vec3(.5,.5,-1),new Vec3(0,0,.5)));
    }

    @Test void barrelMatchesRendererAndLaunchAxis() {
        var pivot=new Vec3(.5,3.5/16,.5);
        for (int yaw:new int[]{0,45,90,180,270}) for (int tilt:new int[]{0,15,30,45}) {
            var v=SelectionMesh.rotate(pivot.add(0,1,0),pivot,yaw,tilt).subtract(pivot);
            double a=Math.toRadians(yaw),t=Math.toRadians(tilt);
            assertEquals(-Math.sin(a)*Math.sin(t),v.x,.001);
            assertEquals(Math.cos(t),v.y,.001);
            assertEquals(Math.cos(a)*Math.sin(t),v.z,.001);
        }
    }
}
