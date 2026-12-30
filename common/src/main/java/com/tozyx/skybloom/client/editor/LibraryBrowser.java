package com.tozyx.skybloom.client.editor;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One file listing and its visible palette previews. */
final class LibraryBrowser {
    private final Map<String,int[]> previews=new HashMap<>();
    private final PresetLibrary library;
    List<String> names=List.of();
    int offset;

    LibraryBrowser(PresetLibrary library) { this.library=library; }

    void show(List<String> files) {
        names=files;
        offset=0;
        previews.clear();
    }

    void scroll(int delta) {
        offset=Math.clamp(offset+delta,0,Math.max(0,names.size()-6));
    }

    int[] swatches(String name) {
        return previews.computeIfAbsent(name,key->{
            try {
                return library.colors(key).stops().stream()
                    .mapToInt(hex->0xff000000 | Integer.parseInt(hex.substring(1),16)).toArray();
            } catch (IOException | RuntimeException bad) {
                return new int[0];
            }
        });
    }
}
