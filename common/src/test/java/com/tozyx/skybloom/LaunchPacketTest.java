package com.tozyx.skybloom;

import com.tozyx.skybloom.item.BloomItem;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LaunchPacketTest {
    @Test void roundTripsFullSeedAndPosition() {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            for (long seed : new long[]{Long.MIN_VALUE, 0x1abcd12345678L, Long.MAX_VALUE}) {
                var launch = new BloomItem.Launch("willow",new Vec3(.125, 80, -105),-32.5f,seed);
                BloomItem.Launch.CODEC.encode(buf,launch);
                assertEquals(launch,BloomItem.Launch.CODEC.decode(buf));
                assertEquals(0,buf.readableBytes());
            }
        } finally {
            buf.release();
        }
    }
}
