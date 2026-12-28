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
    @Test void mixedBoxesSkipHolesAndNeverRepeat() {
        for (var order:FiringOrder.values()) for (int mask=0;mask<512;mask++) {
            int[] plan=order.plan(mask,new Random(33));
            assertEquals(Integer.bitCount(mask),plan.length);
            assertEquals(mask,Arrays.stream(plan).map(i->1<<i).reduce(0,(a,b)->a|b));
            assertArrayEquals(plan,order.plan(mask,new Random(33)));
        }
        assertArrayEquals(new int[]{0,3,6,1,4,7,2,5,8},FiringOrder.COLUMN.plan(511,new Random()));
        assertArrayEquals(new int[]{0,2,3,5,6,8,1,7,4},FiringOrder.ALTERNATE.plan(511,new Random()));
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
