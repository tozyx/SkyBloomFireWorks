package com.tozyx.skybloom.client.render;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.concurrent.Executor;

/** Attribute the interval between two frame starts to the work submitted on the first. */
final class StartupLog {
    private static final long SECOND = 1_000_000_000L;
    private record Row(long time,boolean valid,int shader,String mode,String state,int done,int total,
                       WarmupPlan.Action action,long dispatch,long work,int shells) {}
    private final Path directory;
    private final Executor writer;
    private ArrayList<Row> rows;
    private String name;
    private long start;

    StartupLog(Path directory,Executor writer) {
        this.directory = directory;
        this.writer = writer;
    }

    void enter(long now) {
        finish();
        start = now;
        name = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").format(LocalDateTime.now());
        rows = new ArrayList<>();
    }

    void frame(long now,boolean valid,int shader,RenderWarmup warm,WarmupPlan.Action action,
               long dispatch,int shells) {
        if (rows==null) return;
        rows.add(new Row(now-start,valid,shader,warm.mode.name(),warm.state(),warm.completed,
            warm.mode.batches,action,dispatch,warm.workNanos,shells));
        if (now-start>=30*SECOND || rows.size()>=60001) finish();
    }

    void finish() {
        var samples = rows;
        rows = null;
        if (samples==null || samples.size()<2) return;
        String prefix = name;
        try {
            writer.execute(() -> {
                try { write(prefix,samples); }
                catch (IOException | RuntimeException e) { warn(e); }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) { warn(e); }
    }

    private static void warn(Exception e) {
        System.getLogger("SkyBloomFireWorks").log(System.Logger.Level.WARNING,"Cannot save startup data",e);
    }

    private void write(String prefix,ArrayList<Row> samples) throws IOException {
        Files.createDirectories(directory);
        try (var frames = Files.newBufferedWriter(directory.resolve(prefix+"-startup.csv"));
             var seconds = Files.newBufferedWriter(directory.resolve(prefix+"-seconds.csv"))) {
            frames.write("elapsed_ms,frame_ms,valid,shader,mode,warmup,done,total,action,dispatch_ms,work_ms,shells\n");
            seconds.write("second,valid_frames,excluded,fps,max_ms,over_50ms,mode,warmup,done,work_ms\n");
            int i = 0;
            while (i+1<samples.size()) {
                Row a = samples.get(i);
                long second = a.time/SECOND, sum = 0, max = 0;
                int count = 0, excluded = 0, slow = 0;
                do {
                    a = samples.get(i++);
                    Row b = samples.get(i);
                    long dt = b.time-a.time;
                    boolean valid = a.valid && b.valid && a.shader==b.shader && dt>0;
                    if (valid) {
                        count++;
                        sum += dt;
                        max = Math.max(max,dt);
                        if (dt>50_000_000L) slow++;
                    } else excluded++;
                    frames.write(a.time/1e6+","+dt/1e6+","+valid+","+a.shader+","+a.mode+","+a.state+
                        ","+a.done+","+a.total+","+a.action+","+a.dispatch/1e6+","+a.work/1e6+","+a.shells+"\n");
                } while (i+1<samples.size() && samples.get(i).time/SECOND==second);
                seconds.write(second+","+count+","+excluded+","+(sum==0 ? "" : count*1e9/sum)+","+
                    max/1e6+","+slow+","+a.mode+","+a.state+","+a.done+","+a.work/1e6+"\n");
            }
        }
    }
}
