package com.tozyx.skybloom.item;

import com.tozyx.skybloom.gameplay.DesignProfile;
import com.tozyx.skybloom.engine.ShellDesign;

/** Bound the request, then serialize the validated model instead of storing client input. */
public record ShellData(String name,String json) {
    private static final com.google.gson.Gson JSON=new com.google.gson.Gson();
    public static final int LIMIT = 16384;

    private static final class Entry {
        final ShellDesign design;
        final ShellData data;
        DesignProfile profile;

        Entry(ShellDesign design, ShellData data) {
            this.design=design;
            this.data=data;
        }
    }

    public static synchronized DesignProfile profile(String json) {
        Entry entry=get(json);
        if (entry.profile==null) entry.profile=new DesignProfile(entry.design);
        return entry.profile;
    }
    private static final java.util.Map<String,Entry> CACHE =
        new java.util.LinkedHashMap<>(32,.75f,true) {
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<String,Entry> entry) {
                return size()>64;
            }
        };

    private static synchronized Entry get(String json) {
        checkSize(json);
        return CACHE.computeIfAbsent(json,key->{
            ShellDesign design=ShellDesign.parse(key);
            return new Entry(design,of(design));
        });
    }

    public static ShellDesign design(String json) { return get(json).design; }
    public static ShellData parse(String json) { return get(json).data; }

    public static ShellData of(ShellDesign design) {
        String compact=JSON.toJson(design);
        checkSize(compact);
        return new ShellData(design.name(),compact);
    }

    private static void checkSize(String json) {
        if (json.length()>LIMIT) throw new IllegalArgumentException("Design too large");
    }
}
