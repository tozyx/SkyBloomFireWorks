package com.tozyx.skybloom.engine;

public interface Effect {
    boolean alive();
    void tick(ParticleWorkers workers);
    int capacity();
    void emit(float partial, Sink sink);

    default int smokeCapacity() { return 0; }
    default void emitSmoke(float partial, Sink sink) {}

    interface Sink {
        // Equal endpoints represent a square ember, other pairs form a ribbon segment.
        void draw(float x, float y, float z, float endX, float endY, float endZ,
                  float radius, int rgb, float energy);
        default void tintedSmoke(float x,float y,float z,float size,int rgb,float opacity) {
            point(x,y,z,size,rgb,opacity);
        }
        default void point(float x, float y, float z, float radius, int rgb, float energy) {
            draw(x, y, z, x, y, z, radius, rgb, energy);
        }
    }
}
