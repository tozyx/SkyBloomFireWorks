package com.tozyx.skybloom;

import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.item.CustomShell;
import com.tozyx.skybloom.item.ShellData;

import com.tozyx.skybloom.engine.*;
import com.tozyx.skybloom.launch.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;

class LauncherTest {
    private ShellData sample() throws Exception {
        try (var input=getClass().getResourceAsStream("/assets/skybloom/fireworks/senrin.json")) {
            return ShellData.parse(new String(input.readAllBytes(),StandardCharsets.UTF_8));
        }
    }

    @Test void workbenchRecipesProduceLoadableSingleLayerShells() throws Exception {
        for (String id : java.util.List.of("red_peony","blue_ring","yellow_palm","green_cross","orange_fan","white_peony","purple_ring","cyan_cross")) {
            try (var input = getClass().getResourceAsStream("/data/skybloom/recipe/"+id+".json")) {
                assertNotNull(input);
                var recipe = com.google.gson.JsonParser.parseString(new String(input.readAllBytes(),
                    StandardCharsets.UTF_8)).getAsJsonObject();
                var result = recipe.getAsJsonObject("result");
                assertEquals("skybloom:custom_shell",result.get("id").getAsString());
                var data = result.getAsJsonObject("components").getAsJsonObject("minecraft:custom_data");
                var design = ShellData.design(data.get("design").getAsString());
                assertEquals(1,design.layers().size());
                var layer = design.layers().getFirst();
                assertEquals(ShellDesign.Star.plain,layer.star());
                assertFalse(layer.hidden());
                assertNull(layer.child());
            }
        }
    }

    @Test void validatedDataAndBothNetworkDirections() throws Exception {
        var data=sample();
        assertEquals(data,ShellData.parse(data.json()));
        assertThrows(IllegalArgumentException.class,()->ShellData.parse(" ".repeat(ShellData.LIMIT+1)));
        assertThrows(IllegalArgumentException.class,()->ShellData.parse("{}"));
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            var request=new CustomShell.Craft(data.json(),64);
            assertThrows(IllegalArgumentException.class,()->new CustomShell.Craft(data.json(),0));
            assertThrows(IllegalArgumentException.class,()->new CustomShell.Craft(data.json(),1));
            assertThrows(IllegalArgumentException.class,()->new CustomShell.Craft(data.json(),5));
            assertEquals(4,new CustomShell.Craft(data.json(),4).count());
            assertThrows(IllegalArgumentException.class,()->new CustomShell.Craft(data.json(),65));
            CustomShell.Craft.CODEC.encode(buf,request);
            assertEquals(request,CustomShell.Craft.CODEC.decode(buf));
            var launch=new BloomItem.Launch("custom",new Vec3(5,68,9),90,123456789L,45,data.json());
            BloomItem.Launch.CODEC.encode(buf,launch);
            assertEquals(launch,BloomItem.Launch.CODEC.decode(buf));
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }

    @Test void boxHasSixteenDistinctPositionsAndOrderedTimes() {
        var seen=new HashSet<Vec3>();
        for (int i=0;i<16;i++) {
            var cue=LaunchCue.slot(true,i,90,15,"shell");
            assertTrue(seen.add(cue.offset()));
            assertEquals(11+4*(i%4),(.5+cue.offset().x)*32);
            assertEquals(9+4*(i/4),(.5+cue.offset().z)*32);
            assertEquals(i*40,cue.delayTicks());
        }
        assertThrows(IllegalArgumentException.class,()->LaunchCue.slot(true,16,0,0,""));
        assertThrows(IllegalArgumentException.class,()->LaunchCue.slot(false,1,0,0,""));
        assertThrows(IllegalArgumentException.class,()->LaunchCue.slot(false,0,0,46,""));
    }

    @Test void tiltedLaunchStartsAtPadAndKeepsHeight() throws Exception {
        var design=ShellDesign.parse(sample().json());
        var shell=new WillowLaunch(design,new LayeredBurst(design,0,42),42);
        shell.aim(90,45);
        assertEquals(-shell.height(),shell.travelX(),.001);
        assertEquals(0,shell.travelZ(),.001);
        // The head precedes the trail embers, whose vertical scatter reaches 0.3 blocks.
        float[] head={Float.NaN,Float.NaN,Float.NaN};
        shell.sampleAt(0,(x,y,z,a,b,c,r,color,e)->{
            if (Float.isNaN(head[0])) { head[0]=x; head[1]=y; head[2]=z; }
        });
        assertEquals(0,head[0]+shell.travelX(),.001);
        assertEquals(0,head[1]+shell.height(),.001);
        assertEquals(0,head[2]+shell.travelZ(),.001);
        shell.aim(0,0);
        assertEquals(0,shell.travelZ(),.001);
        assertEquals(0,shell.travelX(),.001);
    }
}
