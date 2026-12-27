package com.tozyx.skybloom.client;

import com.tozyx.skybloom.engine.ParticleWorkers;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import com.mojang.logging.LogUtils;
import com.tozyx.skybloom.engine.Burst;
import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.ShellDesign;
import com.tozyx.skybloom.engine.LayeredBurst;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import com.tozyx.skybloom.engine.WillowLaunch;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Client-only preview. One active shell per world, no entity or network traffic. */
public final class Preview {
    private static Preview active;
    private final ClientLevel level;
    private final Vec3 center;
    private final Effect burst;
    private static final SparkRenderer renderer = new SparkRenderer();
    private static ParticleWorkers workers;
    private static boolean fallback;
    private static final FlashRenderer lighting = new FlashRenderer();
    private static boolean lightingFailed;

    private record Frame(Matrix4f view, Matrix4f projection, Camera camera, float partial) {}
    private static Frame deferred;

    private static boolean hdrDrawn, hdrFailed, environmentFailed;
    private static final PhotonEnvironment environment = new PhotonEnvironment();

    private static void illuminatePhoton(Frame f, Vec3 offset) {
        if (environmentFailed || !(active.burst instanceof WillowLaunch shell)) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        try {
            environment.draw(active.level,f.camera,f.view,f.projection,offset,shell.flash(f.partial),shell.flashTint(), active.config,
                main.getDepthTextureId(),main.width,main.height,renderer);
        } catch (RuntimeException e) {
            environmentFailed = true;
            LogUtils.getLogger().warn("Disabling Photon environment lighting",e);
        }
    }

    public static void compositeScene() {
        Frame f = deferred;
        if (f == null || hdrFailed || hdrDrawn || !ShaderPack.photon() || fallback || active == null) return;
        Vec3 offset = active.center.subtract(f.camera.getPosition());
        var model = new Matrix4f(f.view).translate((float) offset.x, (float) offset.y, (float) offset.z);
        try {
            hdrDrawn = PhotonTarget.render(() ->
                renderer.drawHdr(active.burst, f.partial, model, f.projection), () -> illuminatePhoton(f,offset));
        } catch (RuntimeException e) {
            hdrFailed = true;
            LogUtils.getLogger().warn("Using post-composite sparks after HDR failure", e);
        }
    }

    public static void finishWorld() {
        Frame frame = deferred;
        deferred = null;
        boolean alreadyDrawn = hdrDrawn;
        hdrDrawn = false;
        if (frame == null) return;
        if (!alreadyDrawn) drawWorld(frame.view, frame.projection, frame.camera, frame.partial);
        if (!alreadyDrawn || environmentFailed) flash(frame.view, frame.projection, frame.camera, frame.partial);
    }

    public static void illuminate(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
        if (active != null && !ShaderPack.enabled()) flash(view, projection, camera, partial);
    }

    private static void flash(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
        if (lightingFailed || active == null || active.level != Minecraft.getInstance().level
            || !(active.burst instanceof WillowLaunch shell)) return;
        float energy = shell.flash(partial);
        if (energy <= 0) return;
        Vec3 delta = active.center.subtract(camera.getPosition());
        float clouds = active.level.effects().getCloudHeight() - (float) camera.getPosition().y;
        try {
            lighting.draw(view, projection, (float) delta.x, (float) delta.y, (float) delta.z, clouds, energy, shell.flashTint(), active.config);
        } catch (RuntimeException failure) {
            lightingFailed = true;
            LogUtils.getLogger().warn("Disabling fireworks lighting", failure);
        }
    }
    private final EnvironmentConfig config;
    private int blastDelay = -1;

    private void play(Vec3 source, SoundEvent event, float pitch) {
        var mc = Minecraft.getInstance();
        Vec3 listener = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 delta = source.subtract(listener);
        // Preserve bearing without clipping distant fireworks at the vanilla attenuation radius.
        Vec3 pos = listener.add(delta.normalize().scale(Math.min(9, delta.length() * .065)));
        mc.getSoundManager().play(new SimpleSoundInstance(event, SoundSource.AMBIENT,
            .95f, pitch, RandomSource.create(), pos.x, pos.y, pos.z));
    }

    private void advance() {
        burst.tick(workers);
        if (burst instanceof WillowLaunch shell && shell.breakingNow()) {
            double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(center);
            blastDelay = (int) Math.round(distance * 20 / 343);
        }
        if (blastDelay >= 0 && blastDelay-- == 0) {
            play(center, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, .82f);
        }
    }

    public static void shutdown() {
        active = null;
        deferred = null;
        environment.close();
        PhotonTarget.close();
        lighting.close();
        renderer.close();
        if (workers != null) workers.close();
        workers = null;
    }

    private Preview(ClientLevel level, Vec3 center, Effect effect) {
        config = EnvironmentConfig.load();
        burst = effect;
        this.level = level;
        this.center = center;
    }

    public static int launch(int count) {
        return launch(new Burst(count, 42L), 32);
    }

    public static int willow() {
        return launchDesign(null);
    }

    public static int launchDesign(ShellDesign design) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        Vec3 ahead = mc.player.position().add(Vec3.directionFromRotation(0, mc.player.getYRot()).scale(88));
        int x = (int) Math.floor(ahead.x), z = (int) Math.floor(ahead.z);
        double ground = mc.level.hasChunk(x >> 4, z >> 4)
            ? mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) : ahead.y;
        if (ground <= mc.level.getMinBuildHeight()) ground = ahead.y;
        Vec3 pad = new Vec3(ahead.x, ground + .5, ahead.z);
        return launchAt(design, pad, mc.player.getYRot());
    }

    public static void receive(com.tozyx.skybloom.BloomItem.Launch event) {
        String id = event.preset();
        if (id.equals("willow")) {
            launchAt(null, event.pad(), event.yaw());
            return;
        }
        if (!DesignLibrary.EXAMPLES.contains(id)) return;
        // Bundled presets keep the same appearance across clients with different editor files.
        try (var stream = Preview.class.getResourceAsStream("/assets/skybloom/shells/" + id + ".json")) {
            if (stream == null) throw new java.io.IOException("Missing preset " + id);
            launchAt(ShellDesign.parse(new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)),
                event.pad(), event.yaw());
        } catch (java.io.IOException | RuntimeException e) {
            LogUtils.getLogger().warn("Cannot play preset {}", id, e);
        }
    }

    private static int launchAt(ShellDesign design, Vec3 pad, float yaw) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return 0;
        var shell = design == null ? new WillowLaunch(42L)
            : new WillowLaunch(design, new LayeredBurst(design, yaw));
        start(mc.level, pad.add(0, shell.height(), 0), shell);
        active.play(pad, SoundEvents.FIREWORK_ROCKET_LAUNCH, .78f);
        return 1;
    }

    private static int launch(Effect effect, double distance) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return 0;
        start(mc.level, mc.player.getEyePosition().add(mc.player.getLookAngle().scale(distance)), effect);
        return 1;
    }

    private static void start(ClientLevel level, Vec3 center, Effect effect) {
        if (workers == null) workers = new ParticleWorkers(Math.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, 6));
        active = new Preview(level, center, effect);
    }

    public static void tick() {
        if (active == null) return;
        var mc = Minecraft.getInstance();
        if (active.level != mc.level) {
            active = null;
            return;
        }
        if (!mc.isPaused()) active.advance();
        if (!active.burst.alive()) active = null;
    }


    public static void render(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
        if (active == null) return;
        if (ShaderPack.enabled()) {
            if (!ShaderPack.shadow()) deferred = new Frame(new Matrix4f(view), new Matrix4f(projection), camera, partial);
            return;
        }
        drawWorld(view, projection, camera, partial);
    }

    private static void drawWorld(Matrix4f view, Matrix4f projection, Camera camera, float partial) {
        var mc = Minecraft.getInstance();
        if (active == null || active.level != mc.level) return;
        Vec3 offset = active.center.subtract(camera.getPosition());
        if (!fallback) {
            try {
                if (!GL.getCapabilities().OpenGL33 && !GL.getCapabilities().GL_ARB_instanced_arrays)
                    throw new IllegalStateException("No instanced arrays support");
                var model = new Matrix4f(view).translate((float) offset.x, (float) offset.y, (float) offset.z);
                renderer.draw(active.burst, partial, model, projection);
                return;
            } catch (RuntimeException failure) {
                renderer.close();
                fallback = true;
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
        active.burst.emit(partial, (x, y, z, ex, ey, ez, radius, rgb, intensity) -> {
            float scale = .55f * radius / .095f;
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, blue = rgb & 255;
            x += (float) offset.x;
            y += (float) offset.y;
            z += (float) offset.z;
            int alpha = (int) (255 * Math.clamp(intensity, 0f, 1f));
            if (x != ex + (float) offset.x || y != ey + (float) offset.y || z != ez + (float) offset.z) {
                ex += (float) offset.x;
                ey += (float) offset.y;
                ez += (float) offset.z;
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
    }
}


