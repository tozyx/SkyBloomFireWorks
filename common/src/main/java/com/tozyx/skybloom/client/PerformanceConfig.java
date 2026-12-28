package com.tozyx.skybloom.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tozyx.skybloom.engine.Effect;
import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;

/** Only the editor draft is mutable. Save and apply it together on the client thread. */
final class PerformanceConfig {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    static final int[] TARGETS = {30, 45, 60, 75, 90, 120, 144, 165, 240};
    static final int[] SHELLS = {16,32,48,64,96,128};
    static final int[] BUDGETS = {131072,262144,524288,786432,1048576};
    static final int[] DENSITY = {0,25,50,75,100};
    static final String[] NAMES = {"低","中","高","极致","自定义"};
    int maxShells = 64, instances = 524288, target = 60;
    int embers = 100, smoke = 100, trailStep = 1, reflection = 2;
    enum Warmup {
        OFF("关闭",0,0,0,0), LIGHT("轻量",2,8,5000,100),
        SMART("智能",3,64,5000,75), FULL("完整",8,32,0,12);
        final String label;
        final int shells, batches;
        final long delay, interval;
        Warmup(String label,int shells,int batches,int delayMs,int intervalMs) {
            this.label = label;
            this.shells = shells;
            this.batches = batches;
            delay = delayMs*1000000L;
            interval = intervalMs*1000000L;
        }
        Warmup next() { return values()[(ordinal()+1)%values().length]; }
    }
    Warmup warmup = Warmup.SMART;
    Boolean debug;
    boolean diagnostics() { return ClientDiagnostics.enabled(debug); }

    boolean adaptive, flash = true;

    PerformanceConfig copy() {
        return JSON.fromJson(JSON.toJson(this), PerformanceConfig.class);
    }

    void preset(int index) {
        maxShells = new int[]{32,48,64,128}[index];
        instances = new int[]{131072,262144,524288,1048576}[index];
        embers = index == 0 ? 50 : index == 1 ? 75 : 100;
        smoke = embers;
        trailStep = index == 0 ? 2 : 1;
        reflection = Math.min(2,index);
        flash = true;
    }

    int preset() {
        var other = new PerformanceConfig();
        for (int i=0; i<4; i++) {
            other.preset(i);
            if (maxShells==other.maxShells && instances==other.instances && embers==other.embers &&
                smoke==other.smoke && trailStep==other.trailStep && reflection==other.reflection && flash) return i;
        }
        return 4;
    }

    Effect.Detail detail(int level) {
        int scale = 100 - 25*level;
        return new Effect.Detail(embers*scale/100, smoke*(100-15*level)/100,
            level>=3 ? Math.max(trailStep,2) : trailStep);
    }

    int reflection(int level) { return level>=2 ? Math.min(1,reflection) : reflection; }

    private void validate() throws IOException {
        if (warmup==null || Arrays.binarySearch(TARGETS,target)<0 || Arrays.binarySearch(SHELLS,maxShells)<0 ||
            Arrays.binarySearch(BUDGETS,instances)<0 || Arrays.binarySearch(DENSITY,embers)<0 ||
            Arrays.binarySearch(DENSITY,smoke)<0 || trailStep<1 || trailStep>3 ||
            reflection<0 || reflection>2) throw new IOException("Unsupported SkyBloom performance option");
    }

    static PerformanceConfig read(Path file) throws IOException {
        if (Files.notExists(file)) return new PerformanceConfig();
        var config = JSON.fromJson(Files.readString(file),PerformanceConfig.class);
        if (config==null) throw new IOException("Empty performance config");
        config.validate();
        return config;
    }

    void save(Path file) throws IOException {
        validate();
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(),"performance-",".tmp");
        try {
            Files.writeString(temp,JSON.toJson(this)+"\n");
            try {
                Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
