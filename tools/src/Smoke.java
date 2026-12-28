import com.tozyx.skybloom.client.render.SparkRenderer;
import com.tozyx.skybloom.engine.Burst;
import com.tozyx.skybloom.engine.Effect;
import com.tozyx.skybloom.engine.EffectBatch;
import com.tozyx.skybloom.engine.ParticleWorkers;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

/** Standalone driver check. Requires a desktop OpenGL context, no Minecraft client. */
public class Smoke {
    private static void capture(SparkRenderer gpu, String dir) throws Exception {
        var willow = new com.tozyx.skybloom.engine.Willow(42L, com.tozyx.skybloom.engine.Palette.GOLD);
        var view = new Matrix4f().translation(0, 14, -106);
        var proj = new Matrix4f().perspective(1.1f, 1.25f, .1f, 300);
        var pixels = java.nio.ByteBuffer.allocateDirect(900 * 720 * 3);
        byte[] frame = new byte[pixels.capacity()];
        glViewport(0,0,900,720);
        glClearColor(.026f,.044f,.095f,1);
        for (int tick = 0; willow.alive(); tick++) {
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            gpu.draw(willow, .5f, view, proj);
            pixels.clear();
            glReadPixels(0,0,900,720,GL_RGB,GL_UNSIGNED_BYTE,pixels);
            pixels.get(frame);
            if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error");
            java.nio.file.Files.write(java.nio.file.Path.of(dir, tick + ".rgb"), frame);
            willow.tick(null);
        }
    }

    public static void main(String[] args) throws Exception {
        if (!glfwInit()) throw new AssertionError("GLFW init");
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
        glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
        long window = glfwCreateWindow(900, 720, "SkyBloomFireWorks smoke", 0, 0);
        if (window == 0) throw new AssertionError("Context");
        glfwMakeContextCurrent(window);
        GL.createCapabilities();
        System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
        try (var gpu = new SparkRenderer(); var workers = new ParticleWorkers(4)) {
            glEnable(GL_CULL_FACE);
            if (args.length > 0) capture(gpu, args[0]);
            glClearColor(0,0,0,1);
            glViewport(0,0,256,256);
            var matrix = new Matrix4f().translation(0, 0, -32);
            var proj = new Matrix4f().perspective(1.2f, 1, 0.1f, 100);
            for (int n : new int[]{512, 16384, Burst.MAX_SPARKS, 8193}) {
                var burst = new Burst(n, 42);
                for (int i = 0; i < 18; i++) burst.tick(workers);
                glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
                gpu.draw(burst, 0.5f, matrix, proj);
                byte[] pixels = new byte[256*256*4];
                var buffer = java.nio.ByteBuffer.allocateDirect(pixels.length);
                glReadPixels(0, 0, 256, 256, GL_RGBA, GL_UNSIGNED_BYTE, buffer);
                buffer.get(pixels);
                int lit = 0;
                for (int i = 0; i < pixels.length; i += 4) if (pixels[i] != 0) lit++;
                System.out.println(n + " instances, lit pixels " + lit);
                if (lit < 100 || glGetError() != GL_NO_ERROR || glIsEnabled(GL_BLEND)
                    || glIsEnabled(GL_DEPTH_TEST) || !glGetBoolean(GL_DEPTH_WRITEMASK)
                    || glGetInteger(GL_CURRENT_PROGRAM) != 0 || glGetInteger(GL_VERTEX_ARRAY_BINDING) != 0
                    || glGetInteger(GL_ARRAY_BUFFER_BINDING) != 0) throw new AssertionError("Render/state");
            }
            record Shell(Effect effect, double x, double y, double z) implements EffectBatch.Entry {}
            var batch = new EffectBatch<Shell>();
            for (int side : new int[]{-1, 1})
                batch.add(new Shell(new Burst(512, 42), 29000000 + side * 10, 0, -32));
            batch.camera(29000000, 0, 0);
            for (int i = 0; i < 3; i++) batch.tick(workers);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            gpu.draw(batch, .5f, new Matrix4f(), proj);
            var pixels = java.nio.ByteBuffer.allocateDirect(256*256*4);
            glReadPixels(0, 0, 256, 256, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            int left = 0, right = 0;
            for (int i = 0; i < 256*256; i++) {
                if (pixels.get(i*4) == 0) continue;
                if (i%256 < 100) left++;
                if (i%256 > 156) right++;
            }
            System.out.println("Batch left/right lit pixels: " + left + "/" + right);
            if (batch.drawn() != 1024 || left == 0 || right == 0 || glGetError() != GL_NO_ERROR)
                throw new AssertionError("Batch placement");
            com.tozyx.skybloom.client.render.CloudSmoke.verify(gpu,batch,proj);
            com.tozyx.skybloom.client.render.MirrorSmoke.verify(gpu, batch, proj);
            com.tozyx.skybloom.client.render.UploadSmoke.verify();
        } finally {
            glfwDestroyWindow(window);
            glfwTerminate();
        }
    }
}
