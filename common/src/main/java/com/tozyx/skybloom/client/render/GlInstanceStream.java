package com.tozyx.skybloom.client.render;

import com.tozyx.skybloom.engine.EffectBatch;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.ARBBufferStorage.*;
import static org.lwjgl.opengl.GL33C.*;

/** Render-thread ownership of the GL storage. No GL calls are made by the packing jobs. */
final class GlInstanceStream implements AutoCloseable {
    private static final int FLAGS = GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT;
    private static final int MAX_FLOATS = EffectBatch.INSTANCE_LIMIT * SparkFrame.STRIDE;
    private final Slot[] slots = {new Slot(), new Slot(), new Slot()};
    private int next, stream;
    private FloatBuffer staging;
    private Slot active;
    private boolean disabled;
    String mode = "stream";

    private static final class Slot {
        int id;
        long fence;
        FloatBuffer mapping;

        boolean available() {
            if (fence == 0) return true;
            int status = glClientWaitSync(fence, 0, 0L);
            if (status == GL_TIMEOUT_EXPIRED) return false;
            if (status == GL_WAIT_FAILED) throw new IllegalStateException("Instance fence query failed");
            glDeleteSync(fence);
            fence = 0;
            return true;
        }

        void ensure(int required) {
            if (mapping != null && mapping.capacity() >= required) return;
            int size = grow(mapping, required);
            close();
            id = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, id);
            long bytes = (long)size * Float.BYTES;
            glBufferStorage(GL_ARRAY_BUFFER, bytes, FLAGS);
            if (glGetBufferParameteri64(GL_ARRAY_BUFFER, GL_BUFFER_SIZE) != bytes)
                throw new IllegalStateException("Cannot allocate mapped VBO");
            ByteBuffer memory = glMapBufferRange(GL_ARRAY_BUFFER, 0, bytes, FLAGS);
            if (memory == null) throw new IllegalStateException("Cannot map instance VBO");
            mapping = memory.asFloatBuffer();
        }

        void close() {
            if (fence != 0) glDeleteSync(fence);
            // Buffer deletion implicitly unmaps. The driver retains storage for queued draws.
            if (id != 0) glDeleteBuffers(id);
            mapping = null;
            fence = 0;
            id = 0;
        }
    }

    private static int grow(FloatBuffer previous, int required) {
        int old = previous == null ? 0 : previous.capacity();
        return Math.max(required, Math.min(MAX_FLOATS, old + old/2));
    }

    static boolean supported() {
        var caps = GL.getCapabilities();
        return caps.OpenGL44 || caps.GL_ARB_buffer_storage;
    }

    FloatBuffer acquire(int required, boolean allowMapping) {
        active = null;
        mode = "stream";
        if (allowMapping && !disabled && supported()) {
            try {
                for (int i=0; i<slots.length; i++) {
                    Slot slot = slots[next];
                    next = (next+1) % slots.length;
                    if (!slot.available()) continue;
                    slot.ensure(required);
                    active = slot;
                    mode = "mapped";
                    return slot.mapping.clear();
                }
                // Never stall the game waiting for a slot or overwrite an in-flight reflection.
                mode = "busy_stream";
            } catch (RuntimeException failure) {
                disable(failure);
            }
        }
        if (stream == 0) stream = glGenBuffers();
        if (staging == null || staging.capacity() < required) {
            var replacement = MemoryUtil.memAllocFloat(grow(staging,required));
            if (staging != null) MemoryUtil.memFree(staging);
            staging = replacement;
        }
        return staging.clear();
    }

    boolean mapped() { return active != null; }
    int buffer() { return mapped() ? active.id : stream; }

    void publish() {
        glBindBuffer(GL_ARRAY_BUFFER, buffer());
        if (!mapped()) glBufferData(GL_ARRAY_BUFFER, staging, GL_STREAM_DRAW);
    }

    // Called after the primary draw and again after any mirror reads the same slot.
    void markRead() {
        if (!mapped()) return;
        long fence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        if (fence == 0) {
            // Keep this frame valid for reflection but never write these mappings again.
            disabled = true;
            return;
        }
        if (active.fence != 0) glDeleteSync(active.fence);
        active.fence = fence;
    }

    private void disable(RuntimeException failure) {
        disabled = true;
        active = null;
        for (Slot slot : slots) slot.close();
        System.getLogger("SkyBloomFireWorks").log(System.Logger.Level.WARNING,
            "Mapped instance buffers unavailable, switching to streaming", failure);
    }

    @Override public void close() {
        for (Slot slot : slots) slot.close();
        active = null;
        if (stream != 0) glDeleteBuffers(stream);
        stream = 0;
        if (staging != null) MemoryUtil.memFree(staging);
        staging = null;
    }
}
