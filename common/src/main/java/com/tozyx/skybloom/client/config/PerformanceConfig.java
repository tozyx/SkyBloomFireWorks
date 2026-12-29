package com.tozyx.skybloom.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tozyx.skybloom.engine.Effect;
import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;

/** Only the editor draft is mutable. Save and apply it together on the client thread. */
public final class PerformanceConfig {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int AUTO = 0;
    static final int[] TARGETS = {AUTO, 30, 45, 60, 75, 90, 120, 144, 165, 240};
    static final int[] SHELLS = {16,32,48,64,96,128};
    static final int[] BUDGETS = {131072,262144,524288,786432,1048576};
    static final int[] DENSITY = {0,25,50,75,100};
    static final String[] NAMES = {"quality.low","quality.medium","quality.high","quality.ultra","quality.custom"};
    int maxShells = 64, instances = 524288, target = AUTO;
    int embers = 100, smoke = 100, trailStep = 1, reflection = 2;
    public enum Warmup {
        OFF("quality.off",0,0,0,0), LIGHT("quality.light",2,8,5000,100),
        SMART("quality.smart",3,64,5000,75), FULL("quality.full",8,32,0,12);
        public final String label;
        public final int shells, batches;
        public final long delay, interval;
        Warmup(String label,int shells,int batches,int delayMs,int intervalMs) {
            this.label = label;
            this.shells = shells;
            this.batches = batches;
            delay = delayMs*1000000L;
            interval = intervalMs*1000000L;
        }
        Warmup next() { return values()[(ordinal()+1)%values().length]; }
    }
    Warmup warmup = Warmup.OFF;
    Boolean debug;

    public Warmup warmup() { return warmup; }
    public int maxShells() { return maxShells; }
    public int instances() { return instances; }
    public int target() { return target; }
    public boolean adaptive() { return adaptive; }
    public boolean flash() { return flash; }

    public boolean diagnostics() { return ClientDiagnostics.enabled(debug); }

    boolean adaptive = true, flash = true;

    // External settings screens bind a draft and keep their own copies of the allowed values.
    public static int[] shellOptions() { return SHELLS.clone(); }
    public static int[] budgetOptions() { return BUDGETS.clone(); }
    public static int[] targetOptions() { return TARGETS.clone(); }
    public static int[] densityOptions() { return DENSITY.clone(); }
    public static String presetName(int index) { return NAMES[index]; }

    public void setMaxShells(int value) { maxShells = value; }
    public void setInstances(int value) { instances = value; }
    public void setAdaptive(boolean value) { adaptive = value; }
    public void setTarget(int value) { target = value; }
    public int embers() { return embers; }
    public void setEmbers(int value) { embers = value; }
    public int smoke() { return smoke; }
    public void setSmoke(int value) { smoke = value; }
    public int trailStep() { return trailStep; }
    public void setTrailStep(int value) { trailStep = value; }
    public int reflection() { return reflection; }
    public void setReflection(int value) { reflection = value; }
    public void setFlash(boolean value) { flash = value; }
    public void setDebug(boolean value) { debug = value; }
    public void setWarmup(Warmup value) { warmup = value; }

    public PerformanceConfig copy() {
        return JSON.fromJson(JSON.toJson(this), PerformanceConfig.class);
    }

    public void preset(int index) {
        maxShells = new int[]{32,48,64,128}[index];
        instances = new int[]{131072,262144,524288,1048576}[index];
        embers = index == 0 ? 50 : index == 1 ? 75 : 100;
        smoke = embers;
        trailStep = index == 0 ? 2 : 1;
        reflection = Math.min(2,index);
        flash = true;
    }

    public int preset() {
        var other = new PerformanceConfig();
        for (int i=0; i<4; i++) {
            other.preset(i);
            if (maxShells==other.maxShells && instances==other.instances && embers==other.embers &&
                smoke==other.smoke && trailStep==other.trailStep && reflection==other.reflection && flash) return i;
        }
        return 4;
    }

    public Effect.Detail detail(int level) {
        int scale = 100 - 25*level;
        return new Effect.Detail(embers*scale/100, smoke*(100-15*level)/100,
            level>=3 ? Math.max(trailStep,2) : trailStep);
    }

    public int reflection(int level) { return level>=2 ? Math.min(1,reflection) : reflection; }

    private void validate() throws IOException {
        if (warmup==null || Arrays.binarySearch(TARGETS,target)<0 || Arrays.binarySearch(SHELLS,maxShells)<0 ||
            Arrays.binarySearch(BUDGETS,instances)<0 || Arrays.binarySearch(DENSITY,embers)<0 ||
            Arrays.binarySearch(DENSITY,smoke)<0 || trailStep<1 || trailStep>3 ||
            reflection<0 || reflection>2) throw new IOException("Unsupported SkyBloomFireWorks performance option");
    }

    public static PerformanceConfig read(Path file) throws IOException {
        if (Files.notExists(file)) return new PerformanceConfig();
        var config = JSON.fromJson(Files.readString(file),PerformanceConfig.class);
        if (config==null) throw new IOException("Empty performance config");
        config.validate();
        return config;
    }

    public void save(Path file) throws IOException {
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
