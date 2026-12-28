package com.tozyx.skybloom.network;

import com.tozyx.skybloom.item.ShellData;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.*;
import net.minecraft.network.FriendlyByteBuf;

/** Each message stands alone so observers entering halfway through a sequence can play it. */
public final class DesignWire {
    private static final int MAX_BYTES=ShellData.LIMIT*3;
    private static final ThreadLocal<byte[]> SCRATCH=ThreadLocal.withInitial(()->new byte[MAX_BYTES+1]);
    private static final Map<String,byte[]> CACHE=new LinkedHashMap<>(32,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,byte[]> e) { return size()>64; }
    };

    private DesignWire() {}

    private static byte[] pack(String json) {
        var zip=new Deflater(Deflater.BEST_SPEED);
        try {
            zip.setInput(json.getBytes(StandardCharsets.UTF_8));
            zip.finish();
            byte[] output=new byte[MAX_BYTES+256];
            int size=zip.deflate(output);
            if (!zip.finished()) throw new IllegalArgumentException("Design exceeds packet budget");
            return java.util.Arrays.copyOf(output,size);
        } finally { zip.end(); }
    }

    public static void write(FriendlyByteBuf buf,String json) {
        if (json.isEmpty()) { buf.writeVarInt(0); return; }
        if (json.length()>ShellData.LIMIT) throw new IllegalArgumentException("Oversized design");
        byte[] encoded;
        synchronized (CACHE) { encoded=CACHE.computeIfAbsent(json,DesignWire::pack); }
        buf.writeByteArray(encoded);
    }

    public static String read(FriendlyByteBuf buf) {
        byte[] payload=buf.readByteArray(MAX_BYTES+256);
        if (payload.length==0) return "";
        var zip=new Inflater();
        try {
            zip.setInput(payload);
            byte[] data=SCRATCH.get();
            int length=zip.inflate(data);
            if (length>MAX_BYTES || !zip.finished() || zip.getRemaining()!=0)
                throw new IllegalArgumentException("Invalid compressed shell");
            String json=new String(data,0,length,StandardCharsets.UTF_8);
            if (json.length()>ShellData.LIMIT) throw new IllegalArgumentException("Oversized design");
            return json;
        } catch (DataFormatException invalid) {
            throw new IllegalArgumentException("Invalid compressed shell",invalid);
        } finally { zip.end(); }
    }
}
