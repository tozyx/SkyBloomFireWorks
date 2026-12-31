package com.tozyx.skybloom;

import com.tozyx.skybloom.item.ShellData;
import com.tozyx.skybloom.network.DesignWire;

import com.tozyx.skybloom.engine.*;
import com.tozyx.skybloom.launch.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class LaunchSequenceTest {
    @Test void impactPreservesWorldSpaceLiftAndStartsBurstAtContact() {
        var shell=new WillowLaunch(41);
        shell.aim(90,30);
        shell.enableMuzzle(41);
        for (int i=0;i<4;i++) shell.tick(null);
        int capacity=shell.capacity();
        var before=new ArrayList<float[]>();
        Effect.Sink capture=(x,y,z,a,h,c,size,rgb,energy)->before.add(new float[]{x,y,z});
        shell.emit(.25f,capture);
        shell.emitSmoke(.25f,capture);
        assertFalse(before.isEmpty());
        var hit=new WillowLaunch.Impact(6,5.8f,-30,52,0);
        shell.impact(hit);
        int[] index={0};
        Effect.Sink compare=(x,y,z,a,h,c,size,rgb,energy)->{
            var p=before.get(index[0]++);
            assertEquals(p[0]+hit.x(),x,.0001f);
            assertEquals(p[1]+hit.y(),y,.0001f);
            assertEquals(p[2]+hit.z(),z,.0001f);
        };
        shell.emit(.25f,compare);
        shell.emitSmoke(.25f,compare);
        assertEquals(before.size(),index[0]);
        assertEquals(capacity,shell.capacity());
        shell.tick(null);
        assertFalse(shell.breakingNow());
        shell.tick(null);
        assertTrue(shell.breakingNow());
        assertTrue(shell.flash(.25f)>0);
    }

    @Test void mixedBoxesKeepHolesAndNeverRepeat() {
        for (var order:FiringOrder.values()) for (int mask:new int[]{0,1,5,0x8000,0x5555,0xffff}) {
            int[] plan=order.plan(mask,new Random(33));
            int[] full=order.plan(0xffff,new Random(33));
            assertEquals(16,Arrays.stream(full).distinct().count());
            if (order==FiringOrder.RANDOM) {
                assertEquals(Integer.bitCount(mask),plan.length);
                assertEquals(plan.length,Arrays.stream(plan).distinct().count());
            } else assertArrayEquals(Arrays.copyOf(full,plan.length),plan);
            assertEquals(mask,Arrays.stream(plan).map(i->1<<i).reduce(0,(a,b)->a|b)&mask);
            if (plan.length>0) assertTrue((mask & (1<<plan[plan.length-1]))!=0);
            assertArrayEquals(plan,order.plan(mask,new Random(33)));
        }
        assertArrayEquals(new int[]{0},FiringOrder.ROW.plan(1,new Random()));
        assertArrayEquals(new int[]{0,1,2},FiringOrder.ROW.plan(5,new Random()));
        assertArrayEquals(new int[]{0,4,8,12,1,5,9,13,2,6,10,14,3,7},FiringOrder.COLUMN.plan(511,new Random()));
        assertArrayEquals(new int[]{0,3,1,2,4,7,5,6,8},FiringOrder.ALTERNATE.plan(511,new Random()));
    }

    private ShellData example(String name) throws Exception {
        try (var stream=getClass().getResourceAsStream("/assets/skybloom/fireworks/"+name+".json")) {
            return ShellData.parse(new String(stream.readAllBytes(),StandardCharsets.UTF_8));
        }
    }

    @Test void compressedDesignsRemainIndependent() throws Exception {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var id:List.of("aurora","sunburst","stardust","senrin","aurora")) {
                String json=example(id).json();
                DesignWire.write(buf,json);
                assertTrue(buf.readableBytes()<json.getBytes(StandardCharsets.UTF_8).length);
                assertEquals(json,DesignWire.read(buf));
                assertSame(ShellData.design(json),ShellData.design(json));
                assertEquals(0,buf.readableBytes());
            }
            buf.writeByteArray(new byte[]{1,2,3});
            assertThrows(IllegalArgumentException.class,()->DesignWire.read(buf));
        } finally { buf.release(); }
    }

    @Test void spiralEndpointsAndBounds() {
        for (var path:ShellDesign.Path.values()) {
            var l=new ShellDesign.Launch(68,28,"auto",1,path,3,2);
            for (var z:new boolean[]{false,true}) {
                assertEquals(0,l.offset(0,z));
                assertEquals(0,l.offset(l.ticks(),z));
                for (float t=0;t<l.ticks();t+=.1f) assertTrue(Math.abs(l.offset(t,z))<=3);
            }
            assertEquals(path==ShellDesign.Path.doubleHelix?2:1,l.strands());
        }
        assertThrows(IllegalArgumentException.class,()->new ShellDesign.Launch(68,28,"auto",1,ShellDesign.Path.spiral,13,1));
    }

    private static void collectShapes(List<ShellDesign.Layer> layers,Set<ShellDesign.Shape> shapes) {
        for (var layer:layers) {
            shapes.add(layer.shape());
            if (layer.child()!=null) collectShapes(layer.child().layers(),shapes);
        }
    }

    @Test void newShapesMatchRealtimeAndSeekWithinBudget() throws Exception {
        var shapes=EnumSet.noneOf(ShellDesign.Shape.class);
        for (var name:List.of("aurora","sunburst","stardust")) {
            var design=ShellData.design(example(name).json());
            collectShapes(design.layers(),shapes);
            var shell=new WillowLaunch(design,new LayeredBurst(design,0));
            shell.aim(45,30);
            long[] hash={0,0};
            Effect.Sink sink=(x,y,z,a,b,c,r,rgb,power)->{
                assertTrue(Float.isFinite(x+y+z+a+b+c+r+power));
                hash[0]++;
                hash[1]=hash[1]*31+Float.floatToIntBits(x+y+z+a+b+c+r+power)+rgb;
            };
            for (int tick=0;tick<shell.tailEnd();tick++) {
                hash[0]=hash[1]=0;
                shell.emit(.5f,sink);
                assertTrue(hash[0]<=shell.capacity());
                long[] expected=hash.clone();
                hash[0]=hash[1]=0;
                shell.sampleAt(tick+.5f,sink);
                assertArrayEquals(expected,hash);
                shell.tick(null);
            }
        }
        assertEquals(EnumSet.of(ShellDesign.Shape.pinwheel,ShellDesign.Shape.sphere,
            ShellDesign.Shape.cluster,ShellDesign.Shape.fan,ShellDesign.Shape.fountain),shapes);
    }
}
