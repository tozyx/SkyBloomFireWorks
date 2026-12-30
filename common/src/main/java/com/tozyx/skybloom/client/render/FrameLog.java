package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.ParticleWorkers;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import org.lwjgl.opengl.GL;

import static org.lwjgl.opengl.GL33C.*;

/** Render-thread samples, non-blocking timestamp readback and a bounded background file writer. */
public final class FrameLog implements AutoCloseable {
    static final int MAIN = 0, MIRROR = 2, ENVIRONMENT = 4;
    private static final long BASELINE = 3_000_000_000L;
    private static final int LIMIT = 4096;
    private static final System.Logger LOG = System.getLogger("SkyBloomFireWorks.Performance");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    static final class Sample {
        long start, duration, tick, submit, pack, upload;
        boolean parallel;
        String uploadMode = "";
        int ranges;
        int target, level, reflection;
        int forecast, ahead, predicted, repeats;
        double measuredRate, targetRate;
        long sequence, age, pending, simulation, queue;
        Effect.Detail displayed;
        int slots;
        boolean expanded, slotBusy, slotReuse;
        String pipeline = "";
        String warmup = "";
        Effect.Detail detail;
        ParticleWorkers.Timing timing;
        long gcCount, gcTime, jit = -1;
        int ticks, shells, sparks, smoke, candidates, reflected, lights;
        String path = "idle";
        final long[] gpu = {-1,-1,-1};
        Timers timers;
    }

    private static final class Timers {
        final int[] ids = new int[6];
        int mask, last;
        Timers() { glGenQueries(ids); }
        void stamp(int i) {
            if ((i & 1) == 0 && (mask & (1<<i)) != 0) return;
            glQueryCounter(ids[i], GL_TIMESTAMP);
            mask |= 1<<i;
            last = i;
        }
        boolean read(Sample row) {
            if (mask != 0 && glGetQueryObjecti(ids[last],GL_QUERY_RESULT_AVAILABLE) == 0) return false;
            for (int i=0; i<6; i+=2) {
                if ((mask & (3<<i)) != (3<<i)) continue;
                long elapsed = glGetQueryObjectui64(ids[i+1],GL_QUERY_RESULT) - glGetQueryObjectui64(ids[i],GL_QUERY_RESULT);
                if (elapsed >= 0) row.gpu[i/2] = elapsed;
            }
            mask = 0;
            return true;
        }
    }

    private final Deque<Timers> free = new ArrayDeque<>();
    private final Deque<Sample> pending = new ArrayDeque<>(), idle = new ArrayDeque<>();
    private final ArrayList<Sample> rows = new ArrayList<>();
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(8), Thread.ofPlatform().daemon().name("SkyBloomFireWorks CSV").factory());
    private final Path directory;
    private Sample current;
    private final java.lang.management.GarbageCollectorMXBean[] collectors =
        ManagementFactory.getGarbageCollectorMXBeans().toArray(java.lang.management.GarbageCollectorMXBean[]::new);
    private final java.lang.management.CompilationMXBean compiler = ManagementFactory.getCompilationMXBean();
    private long lastCount, lastTime, lastCompilation;
    private boolean samplingGc;

    void quality(int target,int level,Effect.Detail detail,int reflection,String warmup) {
        if (current==null) return;
        current.target = target;
        current.level = level;
        current.detail = detail;
        current.reflection = reflection;
        current.warmup = warmup;
    }

    void forecast(int count,int ahead,int predicted,double measuredRate,double targetRate) {
        if (current==null) return;
        current.forecast=count;
        current.ahead=ahead;
        current.predicted=predicted;
        current.measuredRate=measuredRate;
        current.targetRate=targetRate;
    }

    void pipeline(AsyncPacking pipe) {
        if (current==null) return;
        if (pipe==null) {
            current.pipeline="sync";
            current.displayed=current.detail;
            return;
        }
        current.pipeline=pipe.state;
        current.slots=pipe.slots;
        current.expanded=pipe.expanded;
        current.slotBusy=pipe.slotBusy;
        current.slotReuse=pipe.slotReuse;
        current.sequence=pipe.seq;
        current.age=pipe.ageNanos;
        current.pending=pipe.waitNanos;
        current.repeats=pipe.consecutive;
        current.displayed=pipe.displayed;
        current.simulation=pipe.simulation;
        current.queue=pipe.queue;
    }

    void workers(ParticleWorkers.Timing timing) {
        if (current != null) current.timing = timing;
    }

    private void gc() {
        long count = 0, time = 0;
        for (var bean : collectors) {
            count += Math.max(0,bean.getCollectionCount());
            time += Math.max(0,bean.getCollectionTime());
        }
        if (samplingGc && current != null) {
            current.gcCount = count-lastCount;
            current.gcTime = time-lastTime;
        }
        if (compiler!=null && compiler.isCompilationTimeMonitoringSupported()) {
            long total=compiler.getTotalCompilationTime();
            if (samplingGc && current!=null) current.jit=Math.max(0,total-lastCompilation);
            lastCompilation=total;
        }
        lastCount = count;
        lastTime = time;
    }
    private int allocated, sequence;
    private String run;
    private boolean gpuChecked, gpu;

    final StartupLog startup;

    public FrameLog(Path directory) {
        this.directory = directory;
        startup = new StartupLog(directory.resolve("startup"),writer);
    }

    public void begin(int shells) {
        long now = System.nanoTime();
        if (shells>0 || samplingGc) gc();
        samplingGc = shells>0;
        finish(now);
        current = new Sample();
        current.start = now;
        current.shells = shells;
        if (shells == 0) return;
        current.path = "unsubmitted";
        if (!gpuChecked) {
            gpuChecked = true;
            var caps = GL.getCapabilities();
            gpu = (caps.OpenGL33 || caps.GL_ARB_timer_query) && glGetQueryi(GL_TIMESTAMP, GL_QUERY_COUNTER_BITS) > 0;
        }
        if (gpu) {
            if (free.isEmpty() && allocated < 12) {
                free.add(new Timers());
                allocated++;
            }
            current.timers = free.poll();
        }
    }

    void stamp(int point) {
        if (current != null && current.timers != null) current.timers.stamp(point);
    }

    void tick(long nanos) {
        if (current != null) {
            current.tick += nanos;
            current.ticks++;
        }
    }

    void drawn(String path, int sparks, int smoke, long submit) {
        if (current == null) return;
        current.path = path;
        current.sparks = sparks;
        current.smoke = smoke;
        current.submit = submit;
    }

    void packing(long pack, long upload, boolean parallel, String mode, int ranges) {
        if (current == null) return;
        current.pack = pack;
        current.upload = upload;
        current.parallel = parallel;
        current.uploadMode = mode;
        current.ranges = ranges;
    }

    void mirror(int total, int visible) {
        if (current == null) return;
        current.candidates = total;
        current.reflected = visible;
    }

    void lights(int count) {
        if (current != null) current.lights = count;
    }

    private void finish(long now) {
        if (current != null) {
            current.duration = now - current.start;
            pending.add(current);
            current = null;
        }
        while (!pending.isEmpty()) {
            Sample row = pending.getFirst();
            if (row.timers != null) {
                if (!row.timers.read(row)) break;
                free.add(row.timers);
                row.timers = null;
            }
            accept(pending.removeFirst());
        }
        if (pending.size() > 32) drain();
    }

    // On pause, disconnect or slow GPU, preserve CPU samples without blocking for a result.
    private void drain() {
        while (!pending.isEmpty()) {
            Sample row = pending.removeFirst();
            if (row.timers != null) {
                row.timers.mask = 0;
                free.add(row.timers);
                row.timers = null;
            }
            accept(row);
        }
    }

    void accept(Sample row) {
        if (row.shells == 0) {
            if (run != null) {
                flush();
                run = null;
            }
            while (!idle.isEmpty() && (idle.size() >= LIMIT || row.start-idle.getFirst().start > BASELINE))
                idle.removeFirst();
            idle.add(row);
            return;
        }
        if (run == null) {
            while (!idle.isEmpty() && row.start-idle.getFirst().start > BASELINE) idle.removeFirst();
            run = DATE.format(LocalDateTime.now());
            rows.addAll(idle);
            idle.clear();
        }
        rows.add(row);
        if (rows.size() >= LIMIT) flush();
    }

    public void stop() {
        samplingGc = false;
        // There is no next world frame on pause/focus loss. Discard the incomplete interval.
        if (current != null && current.timers != null) {
            current.timers.mask = 0;
            free.add(current.timers);
        }
        current = null;
        finish(System.nanoTime());
        drain();
        flush();
        idle.clear();
        run = null;
    }

    private void flush() {
        if (rows.isEmpty()) return;
        var copy = List.copyOf(rows);
        rows.clear();
        String name = run + "-" + (++sequence);
        try {
            writer.execute(() -> {
                try {
                    Files.createDirectories(directory);
                    Files.writeString(directory.resolve(name+"-frames.csv"), frames(copy));
                    Files.writeString(directory.resolve(name+"-summary.csv"), summary(copy));
                    LOG.log(System.Logger.Level.INFO, "SkyBloomFireWorks performance: " + directory.resolve(name+"-summary.csv"));
                } catch (IOException | RuntimeException e) {
                    LOG.log(System.Logger.Level.WARNING, "Cannot write SkyBloomFireWorks performance CSV", e);
                }
            });
        } catch (RejectedExecutionException busy) {
            LOG.log(System.Logger.Level.WARNING, "SkyBloomFireWorks performance queue full, skipped " + name);
        }
    }

    private static String frames(List<Sample> rows) {
        var out = new StringBuilder("elapsed_ms,frame_ms,over_33ms,path,shells,sparks,smoke,mirror_candidates,mirror_drawn,lights,ticks,cpu_tick_ms,cpu_submit_ms,gpu_main_ms,gpu_mirror_ms,gpu_environment_ms,cpu_pack_ms,cpu_upload_ms,parallel_pack,upload_mode,spark_draws,adaptive_target,adaptive_level,ember_pct,smoke_pct,trail_step,reflection_quality,warmup,gc_count,gc_ms,join_ms,job_ms,forecast_peak,forecast_ticks,predicted_level,pack_state,display_seq,display_age_ms,reuse_streak,pending_ms,replay_ms,queue_ms,shown_ember_pct,shown_smoke_pct,shown_trail_step,jit_ms,job_cpu_ms,vbo_slots,vbo_expanded,vbo_busy,vbo_reuse,pack_instances_per_sec,target_instances_per_sec\n");
        long origin = rows.getFirst().start;
        for (Sample r : rows) {
            out.append((r.start-origin)/1e6).append(',').append(r.duration/1e6).append(',')
                .append(r.duration>33_333_333 ? 1 : 0).append(',').append(r.path).append(',')
                .append(r.shells).append(',').append(r.sparks).append(',').append(r.smoke).append(',')
                .append(r.candidates).append(',').append(r.reflected).append(',').append(r.lights).append(',')
                .append(r.ticks).append(',').append(r.tick/1e6).append(',').append(r.submit/1e6);
            for (long nanos : r.gpu) {
                out.append(',');
                if (nanos>=0) out.append(nanos/1e6);
            }
            if (r.pack == 0) out.append(",,,");
            else out.append(',').append(r.pack/1e6).append(',').append(r.upload/1e6).append(',').append(r.parallel ? 1 : 0);
            out.append(',').append(r.uploadMode).append(',');
            if (!r.uploadMode.isEmpty()) out.append(r.ranges);
            if (r.detail == null) out.append(",,,,,,,,,");
            else out.append(',').append(r.target).append(',').append(r.level).append(',')
                .append(r.detail.embers()).append(',').append(r.detail.smoke()).append(',')
                .append(r.detail.trailStep()).append(',').append(r.reflection).append(',')
                .append(r.warmup).append(',').append(r.gcCount).append(',').append(r.gcTime);
            if (r.timing == null) out.append(",,");
            else {
                out.append(',').append(r.timing.joinNanos()/1e6).append(',');
                for (int i=0; i<r.timing.jobs().length; i++) {
                    if (i>0) out.append('|');
                    out.append(r.timing.jobs()[i]/1e6);
                }
            }
            out.append(',').append(r.forecast).append(',').append(r.ahead).append(',').append(r.predicted)
                .append(',').append(r.pipeline).append(',').append(r.sequence).append(',').append(r.age/1e6)
                .append(',').append(r.repeats).append(',').append(r.pending/1e6)
                .append(',').append(r.simulation/1e6).append(',').append(r.queue/1e6);
            if (r.displayed==null) out.append(",,,");
            else out.append(',').append(r.displayed.embers()).append(',').append(r.displayed.smoke())
                .append(',').append(r.displayed.trailStep());
            out.append(',');
            if (r.jit>=0) out.append(r.jit);
            out.append(',');
            if (r.timing!=null && r.timing.cpu()!=null) {
                for (int i=0; i<r.timing.cpu().length; i++) {
                    if (i>0) out.append('|');
                    out.append(r.timing.cpu()[i]/1e6);
                }
            }
            out.append(',').append(r.slots).append(',').append(r.expanded ? 1 : 0)
                .append(',').append(r.slotBusy ? 1 : 0).append(',').append(r.slotReuse ? 1 : 0)
                .append(',').append(Math.round(r.measuredRate)).append(',').append(Math.round(r.targetRate)).append('\n');
        }
        return out.toString();
    }

    static String summary(List<Sample> rows) {
        var out = new StringBuilder("phase,frames,avg_fps,low_1pct_fps,low_0.1pct_fps,max_frame_ms,over_33ms,peak_shells,peak_sparks,peak_smoke,mirror_candidates,mirror_drawn,fresh_frames,reused_frames,waiting_frames,max_reuse_streak,max_display_age_ms,peak_forecast,peak_vbo_slots,vbo_expansions,vbo_busy_frames,vbo_reused_frames,busy_stream_frames,peak_upload_ms\n");
        for (boolean active : new boolean[]{false,true}) {
            var group = rows.stream().filter(r -> (r.shells>0)==active).toList();
            if (group.isEmpty()) continue;
            long[] times = group.stream().mapToLong(r -> r.duration).sorted().toArray();
            out.append(active ? "active" : "baseline").append(',').append(times.length).append(',')
                .append(fps(times,times.length)).append(',').append(fps(times,(times.length+99)/100)).append(',')
                .append(fps(times,(times.length+999)/1000)).append(',').append(times[times.length-1]/1e6).append(',')
                .append(Arrays.stream(times).filter(t -> t>33_333_333).count()).append(',')
                .append(group.stream().mapToInt(r -> r.shells).max().orElse(0)).append(',')
                .append(group.stream().mapToInt(r -> r.sparks).max().orElse(0)).append(',')
                .append(group.stream().mapToInt(r -> r.smoke).max().orElse(0)).append(',')
                .append(group.stream().mapToLong(r -> r.candidates).sum()).append(',')
                .append(group.stream().mapToLong(r -> r.reflected).sum()).append(',')
                .append(group.stream().filter(r -> "fresh".equals(r.pipeline)).count()).append(',')
                .append(group.stream().filter(r -> r.repeats>0).count()).append(',')
                .append(group.stream().filter(r -> "startup".equals(r.pipeline) || "discard".equals(r.pipeline)).count()).append(',')
                .append(group.stream().mapToInt(r -> r.repeats).max().orElse(0)).append(',')
                .append(group.stream().mapToLong(r -> r.age).max().orElse(0)/1e6).append(',')
                .append(group.stream().mapToInt(r -> r.forecast).max().orElse(0)).append(',')
                .append(group.stream().mapToInt(r -> r.slots).max().orElse(0)).append(',')
                .append(group.stream().filter(r -> r.expanded).count()).append(',')
                .append(group.stream().filter(r -> r.slotBusy).count()).append(',')
                .append(group.stream().filter(r -> r.slotReuse).count()).append(',')
                .append(group.stream().filter(r -> "busy_stream".equals(r.uploadMode)).count()).append(',')
                .append(group.stream().mapToLong(r -> r.upload).max().orElse(0)/1e6).append('\n');
        }
        return out.toString();
    }

    private static String fps(long[] times, int n) {
        long total = 0;
        for (int i=times.length-n; i<times.length; i++) total += times[i];
        return String.format(Locale.ROOT,"%.2f",1e9*n/Math.max(1,total));
    }

    void releaseTimers() {
        stop();
        for (Timers t : free) glDeleteQueries(t.ids);
        free.clear();
    }

    @Override public void close() {
        releaseTimers();
        startup.finish();
        writer.shutdown();
        try {
            writer.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
