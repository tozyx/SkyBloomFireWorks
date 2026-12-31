package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.compat.iris.PhotonEnvironment;
import com.tozyx.skybloom.compat.iris.ShaderPack;

import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.client.BundledFireworks;
import com.tozyx.skybloom.client.config.EnvironmentConfig;
import com.tozyx.skybloom.client.config.PerformanceConfig;
import com.tozyx.skybloom.engine.Burst;
import com.tozyx.skybloom.engine.CrackerChain;
import com.tozyx.skybloom.engine.ContinuousSpray;
import com.tozyx.skybloom.launch.SprayBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.EffectBatch;
import com.tozyx.skybloom.engine.LayeredBurst;
import com.tozyx.skybloom.engine.ParticleWorkers;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.engine.WillowLaunch;
import com.tozyx.skybloom.item.BloomItem;
import com.tozyx.skybloom.item.ShellData;
import com.tozyx.skybloom.launch.LauncherEntity;
import java.util.ArrayList;
import java.util.Locale;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;

import static com.tozyx.skybloom.client.UiText.tr;

/** Shared client playback for commands, the designer and network launches. */
public final class Preview implements AsyncPacking.Source {
    private static final EffectBatch<Preview> batch = new EffectBatch<>();
    private static final CrackerLights localLights=new CrackerLights();
    private static final ArrayList<Preview> lights = new ArrayList<>();
    private static ClientLevel level;
    private static long tickNanos, drawNanos;
    static final FrameLog metrics = new FrameLog(Minecraft.getInstance().gameDirectory.toPath()
        .resolve("logs/skybloom"));
    private static ClientLevel recording;
    private static ClientLevel startupWorld;
    private static final AdaptiveQuality adaptive = new AdaptiveQuality();
    private static final AutoFrameTarget autoTarget = new AutoFrameTarget();
    private static int lastTarget;
    private static final boolean FORECAST_ENABLED = !Boolean.getBoolean("skybloom.disableForecast");
    private static final LoadForecast forecast = new LoadForecast();
    private static boolean forecastDirty = true, samplingThroughput;
    private static Effect.Detail baselineDetail;

    public static int automaticTarget() { return autoTarget.fps(); }
    private static final java.nio.file.Path settingsFile = Minecraft.getInstance().gameDirectory.toPath()
        .resolve("config/skybloom/performance.json");
    private static PerformanceConfig settings = loadSettings();
    private static boolean worldLoaded;
    private static RenderWarmup warmup = new RenderWarmup(settings.warmup());
    private static long lastFrame;
    private static int shaderMode = -1, appliedLevel = -1;
    private static boolean previousActive;

    private static PerformanceConfig loadSettings() {
        try { return PerformanceConfig.read(settingsFile); }
        catch (java.io.IOException | RuntimeException failure) {
            LogUtils.getLogger().warn("Using default SkyBloomFireWorks performance settings",failure);
            return new PerformanceConfig();
        }
    }

    public static PerformanceConfig settings() { return settings; }

    public static void applySettings(PerformanceConfig draft) throws java.io.IOException {
        draft.save(settingsFile);
        if (settings.diagnostics() != draft.diagnostics()) {
            metrics.startup.finish();
            hudHidden = false;
        }
        renderer.invalidate();
        settings = draft.copy();
        resetForecast();
        if (workers!=null) workers.diagnostics(settings.diagnostics());
        LauncherEntity.traceLaunches = settings.diagnostics();
        batch.limits(settings.maxShells(),settings.instances());
        appliedLevel = -1;
        resetRecording();
    }

    private static void resetForecast() {
        forecast.reset(settings.instances());
        baselineDetail=settings.detail(0);
        forecastDirty=true;
        samplingThroughput=false;
    }

    private static void resetRecording() {
        metrics.stop();
        lastFrame = 0;
        previousActive = false;
        adaptive.reset();
    }

    private static void ensureWorkers() {
        if (workers == null) {
            workers = new ParticleWorkers(Math.clamp(Runtime.getRuntime().availableProcessors()-1,1,6));
            workers.diagnostics(settings.diagnostics());
        }
        renderer.workers = workers;
    }

    private static void prepare(WarmupPlan.Action action) {
        if (action == WarmupPlan.Action.CPU) {
            ensureWorkers();
            warmup.startBatch(workers);
        }
        if (action == WarmupPlan.Action.SPARK_PROGRAM && !fallback && (GL.getCapabilities().OpenGL33 ||
            GL.getCapabilities().GL_ARB_instanced_arrays)) {
            try { renderer.prepareProgram(); }
            catch (RuntimeException e) {
                renderer.close();
                LogUtils.getLogger().warn("Will retry shader initialization on first draw",e);
            }
        }
        if (action == WarmupPlan.Action.ENVIRONMENT_PROGRAM) {
            try {
                if (shaderMode == 2 && !environmentFailed) environment.prepareProgram();
                else if (settings.flash() && !lightingFailed) lighting.prepareProgram();
            } catch (RuntimeException e) {
                if (shaderMode == 2) environment.close();
                else lighting.close();
                LogUtils.getLogger().warn("Will retry environment initialization on first draw",e);
            }
        }
    }

    public static boolean selectReflections(SparkRenderer renderer, Matrix4f model, Matrix4f projection, int height) {
        int visible = renderer.mirror.select(model, projection, height);
        metrics.mirror(renderer.mirror.total, visible);
        return visible > 0;
    }

    public static void mirrorPass(boolean finished) { metrics.stamp(FrameLog.MIRROR + (finished ? 1 : 0)); }
    public static void environmentPass(boolean finished) { metrics.stamp(FrameLog.ENVIRONMENT + (finished ? 1 : 0)); }
    public static int reflection() { return settings.reflection(adaptive.level()); }

    public static void beginFrame() {
        terrain.reset();
        vanilla = null;
        var mc = Minecraft.getInstance();
        if (mc.level!=null) worldLoaded=true;
        long now = System.nanoTime();
        if (startupWorld != mc.level) {
            autoTarget.reset(now);
            resetForecast();
            LauncherEntity.traceLaunches = settings.diagnostics();
            startupWorld = mc.level;
            if (startupWorld == null) metrics.startup.finish();
            else {
                if (settings.diagnostics()) metrics.startup.enter(now);
                warmup.plan.enter(now,warmup.mode);
            }
        }
        var world = mc.isPaused() || !mc.isWindowActive() ? null : mc.level;
        int mode = world == null ? -1 : !ShaderPack.enabled() ? 0 : ShaderPack.photon() ? 2 : 1;
        boolean switched = shaderMode>=0 && mode>=0 && mode!=shaderMode;
        if (switched) {
            renderer.invalidate();
            resetForecast();
        }
        if (world != recording || mode != shaderMode) {
            resetRecording();
            recording = world;
            shaderMode = mode;
        }
        if (startupWorld == null) return;
        boolean active = world != null && ready();
        boolean visible = world != null && mc.screen == null && mc.getOverlay() == null;
        var action = warmup.finished() ? WarmupPlan.Action.NONE :
            warmup.plan.step(now,warmup.mode,visible && !active,switched,warmup.busy());
        long dispatch = 0;
        if (action != WarmupPlan.Action.NONE) {
            long start = System.nanoTime();
            prepare(action);
            dispatch = System.nanoTime()-start;
        }
        metrics.startup.frame(now,visible,mode,warmup,action,dispatch,active ? batch.entries().size() : 0);
        if (world == null) {
            samplingThroughput=false;
            autoTarget.interrupt();
            return;
        }
        int limit = mc.options.framerateLimit().get();
        if (limit >= net.minecraft.client.Options.UNLIMITED_FRAMERATE_CUTOFF) limit = 0;
        var window = mc.getWindow();
        // Sample independently of diagnostics and of the selected mode, so switching to
        // Auto can use a recent measurement. Never sample a menu, warmup or active batch.
        autoTarget.sample(now, visible && !active && action == WarmupPlan.Action.NONE && !warmup.busy(),
            limit, mc.options.enableVsync().get(), mode, window.getWidth(), window.getHeight());
        int target = settings.target() == PerformanceConfig.AUTO ? autoTarget.fps() : settings.target();
        if (target != lastTarget) {
            adaptive.reset();
            lastTarget = target;
        }
        boolean predictive=FORECAST_ENABLED && settings.adaptive() && !fallback;
        samplingThroughput=active && visible && predictive && !warmup.busy();
        if (active && forecastDirty && (settings.diagnostics() || predictive)) {
            forecast.refresh(batch.entries(),baselineDetail);
            forecastDirty=false;
        }
        int predicted=active && predictive ? forecast.level(target) : 0;
        adaptive.sample(now-lastFrame,target,settings.adaptive() && active && previousActive);
        if (active && settings.adaptive()) adaptive.anticipate(predicted);
        previousActive = active;
        lastFrame = now;
        if (appliedLevel != adaptive.level()) {
            appliedLevel = adaptive.level();
            batch.detail(settings.detail(appliedLevel));
        }
        if (!settings.diagnostics()) return;
        metrics.begin(active ? batch.entries().size() : 0);
        if (active) metrics.forecast(forecast.peak,forecast.ahead,predicted,forecast.measured,forecast.targetRate);
        if (active) metrics.quality(settings.adaptive() ? target : 0, appliedLevel,
            batch.detail(),reflection(),warmup.state());
    }

    private static void submitted(String path, long start) {
        drawNanos = System.nanoTime() - start;
        if (samplingThroughput && !fallback && renderer.packNanos>0) {
            var pipe=renderer.pipeline;
            // Reused and discarded frames have no completed packing job.
            if (pipe==null || "fresh".equals(pipe.state)) {
                long nanos=renderer.packNanos+(pipe==null ? 0 : pipe.simulation);
                forecast.sample(batch.drawn()+batch.clouds(),nanos,pipe!=null);
            }
        }
        if (!settings.diagnostics()) return;
        metrics.drawn(path, batch.drawn(), batch.clouds(), drawNanos);
        if (!fallback) metrics.packing(renderer.packNanos, renderer.uploadNanos, renderer.parallel,
            renderer.uploadMode(), renderer.drawRanges());
        if (!fallback) {
            metrics.workers(renderer.timing());
            metrics.pipeline(renderer.pipeline);
        }
    }
    private static boolean hudHidden;
    private static int ticks;
    private static int launches, nearbyLaunches, blasts, accents;
    private static final int LAUNCH_SOUND_RANGE=16;
    private FireworkAudio audio;
    private boolean box;
    private float energy;
    private Vec3 center;
    private long launchSeed;
    private boolean tracked;
    private final Effect burst;
    private final AsyncPacking.Replay replay;
    private int age;
    @Override public int age() { return age; }
    @Override public AsyncPacking.Replay replay() { return replay; }
    private static final SparkRenderer renderer = new SparkRenderer();
    private static ParticleWorkers workers;
    private static boolean fallback;
    private static final FlashRenderer lighting = new FlashRenderer();
    private static boolean lightingFailed;

    private record Frame(Matrix4f view, Matrix4f projection, Camera camera, float partial) {}
    private static Frame deferred, vanilla;
    private static final CloudDepth terrain = new CloudDepth();

    public static void beforeClouds() {
        if (!ready() || ShaderPack.enabled() || fallback) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        terrain.capture(main.frameBufferId,main.width,main.height);
    }

    private static boolean hdrDrawn, hdrFailed, environmentFailed;
    private static final PhotonEnvironment environment = new PhotonEnvironment();

    // Bound full-screen lighting work independently from the number of shells.
    private static void selectLights(float partial,Camera camera) {
        lights.clear();
        if (!settings.flash()) { localLights.collect(batch,camera.getPosition(),partial,0); return; }
        for (Preview item : batch.entries()) {
            if (!(item.burst instanceof WillowLaunch shell)) continue;
            item.energy = shell.flash(partial);
            if (item.energy <= 0) continue;
            int i = 0;
            while (i < lights.size() && lights.get(i).energy >= item.energy) i++;
            if (i < 4) {
                lights.add(i, item);
                if (lights.size() > 4) lights.remove(4);
            }
        }
        localLights.collect(batch,camera.getPosition(),partial,lights.size()<4 ? config.groundLightRadius() : 0);
    }

    private static void illuminatePhoton(Frame f) {
        if (environmentFailed) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        // Reuse the selection made before rendering the casings for this deferred frame.
        metrics.lights(lights.size()+localLights.size());
        int passes=lights.size()+(localLights.size()>0 ? 1 : 0);
        if (passes==0 && reflection()==0) return;
        try {
            // The first pass also composites the entire mirror, even without flashes.
            for (int i=0;i<Math.max(1,passes);i++) {
                Preview item=i<lights.size() ? lights.get(i) : null;
                var local=item==null && localLights.size()>0 ? localLights : null;
                environment.draw(level,f.camera,f.view,f.projection,
                    item==null ? Vec3.ZERO : item.center.subtract(f.camera.getPosition()),
                    item!=null ? item.energy : local!=null ? 1 : 0,
                    item==null ? CrackerLights.TINT : ((WillowLaunch)item.burst).flashTint(),
                    config,main.getDepthTextureId(),main.width,main.height,renderer,i==0,
                    local==null ? lights.size() : 1,local);
            }
        } catch (RuntimeException e) {
            environmentFailed = true;
            LogUtils.getLogger().warn("Disabling Photon environment lighting",e);
        }
    }

    public static void compositeScene() {
        Frame f = deferred;
        if (f == null || hdrFailed || hdrDrawn || !ShaderPack.photon() || fallback || !ready()) return;
        prepare(f.camera);
        long start = System.nanoTime();
        try {
            hdrDrawn = PhotonTarget.render(() -> {
                metrics.stamp(FrameLog.MAIN);
                renderer.drawWorld(batch, f.partial, f.view, f.projection, true, f.camera.getPosition());
                metrics.stamp(FrameLog.MAIN+1);
            }, () -> illuminatePhoton(f));
            if (hdrDrawn) submitted("photon", start);
        } catch (RuntimeException e) {
            hdrFailed = true;
            LogUtils.getLogger().warn("Using post-composite sparks after HDR failure", e);
        }
    }

    public static void finishWorld() {
        Frame v = vanilla;
        vanilla = null;
        if (v != null) {
            var main = Minecraft.getInstance().getMainRenderTarget();
            Runnable draw = () -> drawWorld(v.view,v.projection,v.camera,v.partial);
            if (!terrain.draw(main.frameBufferId,main.getColorTextureId(),main.width,main.height,draw)) draw.run();
            return;
        }
        Frame frame = deferred;
        deferred = null;
        boolean alreadyDrawn = hdrDrawn;
        hdrDrawn = false;
        if (frame == null) return;
        if (!alreadyDrawn) drawWorld(frame.view, frame.projection, frame.camera, frame.partial);
        if (!alreadyDrawn || environmentFailed) flash(frame.view, frame.projection, frame.camera, frame.partial);
    }

    public static void illuminate(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
        if (!ShaderPack.enabled()) flash(view, projection, camera, partial);
    }

    private static void flash(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
        if (lightingFailed || !ready()) return;
        if (!ShaderPack.enabled()) selectLights(partial,camera);
        metrics.lights(lights.size()+localLights.size());
        if (lights.isEmpty() && localLights.size()==0) return;
        metrics.stamp(FrameLog.ENVIRONMENT);
        float clouds = level.effects().getCloudHeight() - (float) camera.getPosition().y;
        try {
            for (Preview item : lights) {
                Vec3 delta = item.center.subtract(camera.getPosition());
                lighting.draw(view, projection, (float) delta.x, (float) delta.y, (float) delta.z, clouds,
                    item.energy, ((WillowLaunch)item.burst).flashTint(), config,null);
            }
            if (localLights.size()>0)
                lighting.draw(view,projection,0,0,0,clouds,1,CrackerLights.TINT,config,localLights);
        } catch (RuntimeException failure) {
            lightingFailed = true;
            LogUtils.getLogger().warn("Disabling fireworks lighting", failure);
        } finally {
            metrics.stamp(FrameLog.ENVIRONMENT+1);
        }
    }
    private static EnvironmentConfig config;
    private int blastDelay = -1;
    private double blastDistance;
    private SoundEvent spraySound;

    private void scheduleBlast() {
        blastDistance=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(center);
        blastDelay=(int)Math.round(blastDistance*20/343);
    }

    private void playLaunch(Vec3 pad) {
        var mc=Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(pad)>=LAUNCH_SOUND_RANGE*LAUNCH_SOUND_RANGE
                || nearbyLaunches>=4) return;
        var device=box?FireworkAudio.BOX:FireworkAudio.TUBE;
        var cue=FireworkAudio.available(device)?device:audio.lift;
        boolean custom=FireworkAudio.available(cue);
        float volume=custom?.83f/(1+.55f*nearbyLaunches):.95f;
        nearbyLaunches++;
        // Keep the real muzzle position so the sound engine attenuates it locally.
        mc.getSoundManager().play(new SimpleSoundInstance(custom?cue:SoundEvents.FIREWORK_ROCKET_LAUNCH,
            SoundSource.AMBIENT,volume,custom?audio.pitch:.78f,RandomSource.create(),pad.x,pad.y,pad.z));
    }

    private void playBlast() {
        if (++blasts>4) return;
        var cue=audio.burst(blastDistance,false);
        if (FireworkAudio.available(cue)) play(center,cue,.94f/(1+.55f*(blasts-1)),audio.burstPitch);
        else play(center,SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR,.95f,.82f);
    }

    private void accent(SoundEvent cue) {
        if (accents>=3 || !FireworkAudio.available(cue)) return;
        play(center,cue,.68f/(1+.5f*accents++),audio.pitch);
    }

    private static final java.util.List<SimpleSoundInstance> crackleVoices=new java.util.ArrayList<>(2);
    private static Preview pendingCrackle;
    private static int crackleCooldown;

    private static void mixCrackles() {
        var mc=Minecraft.getInstance();
        var item=pendingCrackle;
        pendingCrackle=null;
        if (!crackleVoices.isEmpty()) crackleVoices.removeIf(sound->!mc.getSoundManager().isActive(sound));
        if (crackleCooldown>0) {
            crackleCooldown--;
            return;
        }
        if (item==null || crackleVoices.size()>=2) return;
        var cue=FireworkAudio.crackle(item.blastDistance);
        if (!FireworkAudio.available(cue)) return;
        float gain=crackleVoices.isEmpty()?.18f:.08f;
        crackleVoices.add(item.play(item.center,cue,gain,item.audio.pitch));
        crackleCooldown=9;
    }

    private SimpleSoundInstance play(Vec3 source, SoundEvent event, float volume,float pitch) {
        var mc = Minecraft.getInstance();
        Vec3 listener = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 delta = source.subtract(listener);
        // Preserve bearing without clipping distant fireworks at the vanilla attenuation radius.
        Vec3 pos = listener.add(delta.normalize().scale(Math.min(9, delta.length() * .065)));
        var sound=new SimpleSoundInstance(event, SoundSource.AMBIENT,
            volume, pitch, RandomSource.create(), pos.x, pos.y, pos.z);
        mc.getSoundManager().play(sound);
        return sound;
    }

    public Effect effect() { return burst; }
    public double x() { return center.x; }
    public double y() { return center.y; }
    public double z() { return center.z; }

    private static int crackerSounds, spraySounds;
    private BlockPos sprayOrigin;
    private SprayCollision sprayCollision;

    @Override public void afterTick() {
        age++;
        if (sprayCollision!=null && level.hasChunkAt(sprayOrigin)) sprayCollision.refresh(level,age);
        if (burst instanceof ContinuousSpray spray && spray.emitting()) {
            if (!level.hasChunkAt(sprayOrigin) || (age>2 && !SprayBlock.burning(level.getBlockState(sprayOrigin)))) {
                spray.stop();
            } else if (FireworkAudio.available(FireworkAudio.SPRAY_LOOP)) {
                BurnSound.spray(this,center,spray.soundVolume());
            } else if (age%14==1 && spraySounds<2 &&
                    Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(center)<18*18) {
                spraySounds++;
                boolean custom=FireworkAudio.available(spraySound);
                level.playLocalSound(center.x,center.y,center.z,custom?spraySound:SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.BLOCKS,spray.soundVolume()*(custom?2.4f:1),custom?1:1.45f+(age%5)*.04f,false);
            }
        }
        if (burst instanceof CrackerChain chain && crackerSounds<8) {
            var level=Minecraft.getInstance().level;
            if (level!=null) chain.playPops((x,y,z,pitch)->{
                if (crackerSounds>=8) return;
                crackerSounds++;
                boolean custom=FireworkAudio.available(FireworkAudio.POP);
                level.playLocalSound(center.x+x,center.y+y,center.z+z,custom?FireworkAudio.POP:SoundEvents.FIREWORK_ROCKET_BLAST,
                    SoundSource.BLOCKS,custom?.55f:.45f,custom?pitch*.59f:pitch,false);
            });
        }
        if (burst instanceof WillowLaunch shell && shell.breakingNow()) scheduleBlast();
        if (blastDelay>=0 && audio!=null && burst instanceof WillowLaunch shell) {
            int elapsed=age-shell.flight()-blastDelay;
            if (elapsed==0) playBlast();
            if (audio.splitAt(elapsed)) {
                var cue=audio.burst(blastDistance,true);
                accent(FireworkAudio.available(cue)?cue:SoundEvents.FIREWORK_ROCKET_BLAST);
            }
            if (audio.crackleAt(elapsed) && (pendingCrackle==null || blastDistance<pendingCrackle.blastDistance))
                pendingCrackle=this;
        }
    }

    public static void shutdown() {
        releaseWorld();
        metrics.close();
    }

    // Run on the client thread with a current GL context. A paused world still owns its buffers.
    private static void releaseWorld() {
        BurnSound.clear();
        SparklerRenderer.clear();
        worldLoaded=false;
        LauncherEntity.traceLaunches=false;
        warmup.close();
        metrics.startup.finish();
        metrics.releaseTimers();
        lastFrame=0;
        adaptive.reset();
        startupWorld=recording=null;
        shaderMode=-1;
        clear();
        // SparkRenderer joins the producer before destroying its mapped buffers.
        renderer.close();
        renderer.workers=null;
        if (workers!=null) workers.close();
        workers=null;
        environment.close();
        PhotonTarget.close();
        terrain.close();
        lighting.close();
    }

    private Preview(Vec3 center, Effect effect, java.util.function.Supplier<Effect> factory) {
        replay = new AsyncPacking.Replay(factory,center.x,center.y,center.z);
        burst = effect;
        this.center = center;
    }

    public static int stress(int count) {
        return launch(() -> new Burst(count, 42L), 32);
    }

    // Local commands only. Editor playback and network launches have their own seeds.
    private static boolean fixedSeed;

    public static int seedMode(boolean fixed) {
        fixedSeed = fixed;
        var player = Minecraft.getInstance().player;
        if (player != null) player.displayClientMessage(
            Component.literal(tr(fixed ? "preview.fixed" : "preview.random")), false);
        return 1;
    }

    private static long commandSeed(ShellDesign design) {
        if (!fixedSeed) return java.util.concurrent.ThreadLocalRandom.current().nextLong();
        return design == null ? 42L : design.seed();
    }

    public static int fire(ShellDesign design) {
        return launchDesign(design, commandSeed(design));
    }

    public static int launchDesign(ShellDesign design) {
        return launchDesign(design, design.seed());
    }

    private static int launchDesign(ShellDesign design, long seed) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        float yaw = mc.player.getYRot();
        return launchAhead(design, mc.player.position(), yaw, seed);
    }

    public static int salvo(int count) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        int launched = 0;
        float step = 72f / Math.max(1, count - 1);
        for (int i = 0; i < count; i++) {
            float yaw = mc.player.getYRot() + (i - (count - 1) * .5f) * step;
            launched += launchAhead(null, mc.player.position(), yaw, commandSeed(null));
        }
        return launched;
    }

    private static int launchAhead(ShellDesign design, Vec3 origin, float yaw, long seed) {
        var mc = Minecraft.getInstance();
        Vec3 ahead = origin.add(Vec3.directionFromRotation(0, yaw).scale(88));
        int x = (int) Math.floor(ahead.x), z = (int) Math.floor(ahead.z);
        double ground = mc.level.hasChunk(x >> 4, z >> 4)
            ? mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) : ahead.y;
        if (ground <= mc.level.getMinBuildHeight()) ground = ahead.y;
        Vec3 pad = new Vec3(ahead.x, ground + .5, ahead.z);
        return launchAt(design, pad, yaw, seed);
    }

    private static int muzzleCount;

    private static void spray(BloomItem.Launch event,ContinuousSpray.Profile profile) {
        var mc=Minecraft.getInstance();
        var world=mc.level;
        if (world==null || mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(event.pad())>96*96) return;
        BlockPos origin=BlockPos.containing(event.pad());
        if (!world.hasChunkAt(origin)) return;
        var source=new ContinuousSpray.Source(profile,event.seed(),event.yaw()==90,-20,20);
        Vec3 nozzle=Vec3.atBottomCenterOf(origin).add(0,profile.nozzle(),0);
        var item=new Preview(nozzle,new ContinuousSpray(source),()->new ContinuousSpray(source));
        item.sprayOrigin=origin;
        item.spraySound=profile==ContinuousSpray.VOLCANO?FireworkAudio.FOUNTAIN:FireworkAudio.WATERFALL;
        item.sprayCollision=new SprayCollision(origin,nozzle,source,profile==ContinuousSpray.VOLCANO,event.yaw()==90);
        item.sprayCollision.refresh(world,0);
        start(world,item);
    }

    public static void impact(com.tozyx.skybloom.launch.ShellFlights.Impact event) {
        if (!ready()) return;
        for (var item:batch.entries()) {
            if (!item.tracked || item.launchSeed!=event.seed() || !(item.burst instanceof WillowLaunch shell)) continue;
            item.tracked=false;
            var delta=item.center.subtract(event.point());
            int old=shell.flight();
            // A delayed correction never restarts an already visible burst.
            int tick=Math.min(old,Math.max(item.age,(int)Math.ceil(event.time())));
            var hit=new WillowLaunch.Impact(tick,event.time(),(float)delta.x,(float)delta.y,(float)delta.z);
            item.center=event.point();
            shell.impact(hit);
            item.replay.correct(hit);
            if (item.age==tick && tick<old) {
                item.scheduleBlast();
                if (item.blastDelay==0) item.playBlast();
            }
            forecastDirty=true;
            return;
        }
    }

    public static void receive(BloomItem.Launch event) {
        String id = event.preset();
        if (id.equals(ContinuousSpray.VOLCANO.id())) {
            spray(event,ContinuousSpray.VOLCANO);
            return;
        }
        if (id.equals(ContinuousSpray.WATERFALL.id())) {
            spray(event,ContinuousSpray.WATERFALL);
            return;
        }
        if (id.equals("firecracker") || id.equals("firecracker_joined")) {
            var mc=Minecraft.getInstance();
            if (mc.level!=null && mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(event.pad())<=96*96) {
                // Cache only columns crossed by scraps. The plan retains no level reference.
                var origin=BlockPos.containing(event.pad());
                var level=mc.level;
                float[] heights=new float[9*9];
                java.util.Arrays.fill(heights,Float.NaN);
                CrackerChain.Ground ground=(x,z)->{
                    if (Math.abs(x)>4 || Math.abs(z)>4) return Float.NEGATIVE_INFINITY;
                    int index=(x+4)*9+z+4;
                    if (!Float.isNaN(heights[index])) return heights[index];
                    for (int depth=1;depth<=12;depth++) {
                        var below=origin.offset(x,-depth,z);
                        var shape=level.getBlockState(below).getCollisionShape(level,below);
                        if (!shape.isEmpty())
                            return heights[index]=(float)shape.max(Direction.Axis.Y)-depth;
                    }
                    return heights[index]=Float.NEGATIVE_INFINITY;
                };
                var plan=new CrackerChain.Plan(event.seed(),id.equals("firecracker_joined"),ground);
                java.util.function.Supplier<Effect> factory=()->new CrackerChain(plan);
                start(mc.level,new Preview(event.pad(),factory.get(),factory));
            }
            return;
        }
        if (id.equals("custom")) {
            try {
                int accepted = launchAt(ShellData.design(event.design()),event.pad(),event.yaw(),event.seed(),event.tilt(),true,true);
                if (settings.diagnostics() && accepted==0) LogUtils.getLogger().info("SkyBloomFireWorks launch rejected at {}",event.pad());
            }
            catch (RuntimeException e) { LogUtils.getLogger().warn("Invalid custom launch",e); }
            return;
        }
        if (id.equals("willow")) {
            launchAt(null, event.pad(), event.yaw(), event.seed(),0,false,true);
            return;
        }
        if (!BundledFireworks.IDS.contains(id)) return;
        // Bundled presets keep the same appearance across clients with different editor files.
        try {
            launchAt(BundledFireworks.read(id), event.pad(), event.yaw(), event.seed(),0,false,true);
        } catch (java.io.IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Cannot play preset {}", id, e);
        }
    }

    private static int launchAt(ShellDesign design, Vec3 pad, float yaw, long seed) {
        return launchAt(design,pad,yaw,seed,0,false,false);
    }

    private static int launchAt(ShellDesign design, Vec3 pad, float yaw, long seed,int tilt,boolean fromTube,boolean tracked) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return 0;
        boolean muzzle=fromTube && muzzleCount<16
            && mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(pad)<=96*96;
        java.util.function.Supplier<WillowLaunch> factory = () -> {
            var shell = design == null ? new WillowLaunch(seed)
                : new WillowLaunch(design, new LayeredBurst(design, yaw, seed), seed);
            shell.aim(yaw,tilt);
            if (muzzle) shell.enableMuzzle(seed);
            return shell;
        };
        var shell = factory.get();
        Preview item = new Preview(pad.add(shell.travelX(),shell.height(),shell.travelZ()),shell,factory::get);
        item.launchSeed=seed;
        item.tracked=tracked;
        if (!start(mc.level, item)) return 0;
        if (muzzle) muzzleCount++;
        item.audio=new FireworkAudio(design,seed);
        item.box=fromTube && mc.level.getBlockState(BlockPos.containing(pad)).getBlock()
            instanceof com.tozyx.skybloom.launch.LauncherBlock launcher && launcher.isBox();
        item.playLaunch(pad);
        if (++launches<=4 && shell.flight()>=6 && FireworkAudio.available(FireworkAudio.FLIGHT)
                && batch.entries().stream().filter(p -> p.whistle!=null && !p.whistle.isStopped()).count()<4) {
            item.whistle=item.new Whistle(shell,pad,design==null?null:design.launch());
            mc.getSoundManager().play(item.whistle);
        }
        return 1;
    }

    private Whistle whistle;

    private final class Whistle extends net.minecraft.client.resources.sounds.AbstractTickableSoundInstance {
        private final WillowLaunch shell;
        private final Vec3 pad;
        private final ShellDesign.Launch lift;

        Whistle(WillowLaunch shell,Vec3 pad,ShellDesign.Launch lift) {
            super(FireworkAudio.FLIGHT,SoundSource.AMBIENT,RandomSource.create());
            this.shell=shell;
            this.pad=pad;
            this.lift=lift;
            looping=true;
            tick();
        }

        @Override public void tick() {
            int remaining=shell.flight()-age;
            if (remaining<=0 || !batch.entries().contains(Preview.this)) {
                stop();
                return;
            }
            float t=(float)age/shell.flight();
            float rise=1-(1-t)*(1-.79f*t);
            Vec3 point=pad.lerp(center,rise);
            float bend=0;
            if (lift!=null) {
                point=point.add(lift.offset(age,false),0,lift.offset(age,true));
                float depth=switch (lift.path()) {
                    case straight -> 0;
                    case sway -> .04f;
                    case spiral -> .075f;
                    case doubleHelix -> .1f;
                };
                bend=depth*(float)Math.sin(t*Math.TAU*lift.turns());
            }
            Vec3 eye=Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Vec3 delta=point.subtract(eye);
            Vec3 pos=eye.add(delta.normalize().scale(Math.min(9,delta.length()*.065)));
            x=pos.x;
            y=pos.y;
            z=pos.z;
            pitch=audio.pitch*(.86f-.22f*t+bend+(box?.08f:0));
            volume=(box?.16f:.24f)*Math.min(1,(age+1)/4f)*Math.min(1,remaining/5f);
        }
    }

    private static int launch(java.util.function.Supplier<Effect> factory, double distance) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        Vec3 center = mc.player.getEyePosition().add(mc.player.getLookAngle().scale(distance));
        return start(mc.level, new Preview(center, factory.get(), factory)) ? 1 : 0;
    }

    private static boolean start(ClientLevel world, Preview item) {
        if (world != level) {
            clear();
            level = world;
        }
        warmup.cancel();
        ensureWorkers();
        batch.limits(settings.maxShells(),settings.instances());
        if (!batch.alive()) {
            renderer.invalidate();
            config = EnvironmentConfig.load();
            previousActive = false;
        }
        boolean accepted=batch.add(item);
        if (accepted) forecastDirty=true;
        return accepted;
    }

    public static int clear() {
        pendingCrackle=null;
        crackleCooldown=0;
        for (var sound:crackleVoices) Minecraft.getInstance().getSoundManager().stop(sound);
        crackleVoices.clear();
        spraySounds = crackerSounds = launches = nearbyLaunches = blasts = accents = muzzleCount = 0;
        renderer.invalidate();
        forecastDirty=true;
        batch.clear();
        previousActive = false;
        lights.clear();
        level = null;
        deferred = vanilla = null;
        hdrDrawn = false;
        tickNanos = drawNanos = 0;
        return 1;
    }

    private static boolean ready() {
        return batch.alive() && level == Minecraft.getInstance().level;
    }

    public static int toggleHud() {
        if (!settings.diagnostics()) {
            var player = Minecraft.getInstance().player;
            if (player != null) player.displayClientMessage(Component.literal(tr("preview.debug")),false);
            return 0;
        }
        hudHidden = !hudHidden;
        report();
        return 1;
    }

    private static String stats, timing;

    public static void drawDiagnostics(net.minecraft.client.gui.GuiGraphics g) {
        var mc = Minecraft.getInstance();
        if (!settings.diagnostics() || hudHidden || stats==null || mc.player==null ||
            mc.options.hideGui || mc.screen!=null || mc.getDebugOverlay().showDebugScreen()) return;
        g.drawString(mc.font,stats,5,5,0xfff8da95);
        g.drawString(mc.font,timing,5,16,0xffc1eaff);
    }

    private static void report() {
        stats = String.format(Locale.ROOT,
            "%s | FX %d | %s %d + %s %d",
            fallback ? tr("preview.compat") : settings.adaptive() ? tr("preview.auto")+" "+adaptive.level() : renderer.uploadMode(), batch.entries().size(),
            tr("preview.sparks"),batch.drawn(),tr("preview.smoke"),batch.clouds());
        timing = String.format(Locale.ROOT,"%d/%d | %s %d | CPU %.2f/%.2f ms",
            batch.capacity() + batch.smokeCapacity(), settings.instances(), tr("preview.skip"),batch.rejected(),
            tickNanos / 1e6, drawNanos / 1e6);
    }

    public static void tick() {
        spraySounds = crackerSounds = launches = nearbyLaunches = blasts = accents = muzzleCount = 0;
        var mc = Minecraft.getInstance();
        if (mc.level==null) {
            if (worldLoaded) {
                releaseWorld();
                warmup=new RenderWarmup(settings.warmup());
            }
            return;
        }
        worldLoaded=true;
        SparklerRenderer.tick(mc.level);
        if (startupWorld != null && startupWorld != mc.level) {
            metrics.startup.finish();
            startupWorld = null;
        }
        if (recording != null && recording != mc.level) {
            resetRecording();
            recording = null;
        }
        if (level != null && level != mc.level) clear();
        if (batch.alive() && !mc.isPaused()) {
            long start = System.nanoTime();
            batch.tick(workers);
            forecastDirty=true;
            tickNanos = System.nanoTime() - start;
            metrics.tick(tickNanos);
            if (!batch.alive()) {
                lights.clear();
                drawNanos = 0;
            }
        }
        if (!mc.isPaused()) {
            mixCrackles();
            BurnSound.finishTick(mc.level);
        }
        if (settings.diagnostics() && !hudHidden && ++ticks % 10 == 0) report();
    }

    private static void prepare(Camera camera) {
        Vec3 eye = camera.getPosition();
        batch.camera(eye.x, eye.y, eye.z);
    }

    public static void render(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
        if (!ready()) return;
        if (!ShaderPack.shadow()) {
            if (ShaderPack.enabled() || lightingFailed) selectLights(partial,camera);
            CrackerRenderer.draw(batch,camera.getPosition(),partial,localLights);
        }
        if (ShaderPack.enabled()) {
            if (!ShaderPack.shadow()) deferred = new Frame(new Matrix4f(view), new Matrix4f(projection), camera, partial);
            return;
        }
        if (!fallback && Minecraft.getInstance().options.getCloudsType()!=net.minecraft.client.CloudStatus.OFF) {
            vanilla = new Frame(new Matrix4f(view),new Matrix4f(projection),camera,partial);
        } else drawWorld(view, projection, camera, partial);
    }

    private static void drawWorld(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
        var mc = Minecraft.getInstance();
        if (!ready()) return;
        prepare(camera);
        long start = System.nanoTime();
        metrics.stamp(FrameLog.MAIN);
        if (!fallback) {
            try {
                if (!GL.getCapabilities().OpenGL33 && !GL.getCapabilities().GL_ARB_instanced_arrays)
                    throw new IllegalStateException("No instanced arrays support");
                renderer.drawWorld(batch, partial, view, projection, false, camera.getPosition());
                metrics.stamp(FrameLog.MAIN+1);
                submitted("instanced", start);
                return;
            } catch (RuntimeException failure) {
                renderer.close();
                fallback = true;
                prepare(camera);
                LogUtils.getLogger().warn("Using compatibility spark renderer", failure);
            }
        }
        var right = new Vector3f(0.095f, 0, 0).rotate(camera.rotation());
        var up = new Vector3f(0, 0.095f, 0).rotate(camera.rotation());
        var buffers = mc.renderBuffers().bufferSource();
        var type = RenderType.lightning();
        var vertices = buffers.getBuffer(type);
        var matrix = new Matrix4f();
        var a = new Vector3f(right).add(up);
        var b = new Vector3f(right).sub(up);
        var normal = new Vector3f();
        batch.emit(partial, (x, y, z, ex, ey, ez, radius, rgb, intensity) -> {
            float scale = .55f * radius / .095f;
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, blue = rgb & 255;
            int alpha = (int) (255 * Math.clamp(intensity, 0f, 1f));
            if (x != ex || y != ey || z != ez) {
                normal.set(ex-x, ey-y, ez-z).cross(x, y, z);
                if (normal.lengthSquared() < 1e-10f) return;
                normal.normalize(radius);
                vertices.addVertex(matrix, x-normal.x, y-normal.y, z-normal.z).setColor(r,g,blue,alpha);
                vertices.addVertex(matrix, ex-normal.x, ey-normal.y, ez-normal.z).setColor(r,g,blue,alpha);
                vertices.addVertex(matrix, ex+normal.x, ey+normal.y, ez+normal.z).setColor(r,g,blue,alpha);
                vertices.addVertex(matrix, x+normal.x, y+normal.y, z+normal.z).setColor(r,g,blue,alpha);
                return;
            }
            vertices.addVertex(matrix, x+a.x*scale, y+a.y*scale, z+a.z*scale).setColor(r, g, blue, alpha);
            vertices.addVertex(matrix, x-b.x*scale, y-b.y*scale, z-b.z*scale).setColor(r, g, blue, alpha);
            vertices.addVertex(matrix, x-a.x*scale, y-a.y*scale, z-a.z*scale).setColor(r, g, blue, alpha);
            vertices.addVertex(matrix, x+b.x*scale, y+b.y*scale, z+b.z*scale).setColor(r, g, blue, alpha);
        });
        buffers.endBatch(type);
        metrics.stamp(FrameLog.MAIN+1);
        submitted("compat", start);
    }
}
