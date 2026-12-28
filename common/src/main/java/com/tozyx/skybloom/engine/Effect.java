package com.tozyx.skybloom.engine;

public interface Effect {
    boolean alive();
    void tick(ParticleWorkers workers);
    int capacity();
    void emit(float partial, Sink sink);

    default int smokeCapacity() { return 0; }
    default void emitSmoke(float partial, Sink sink) {}

    record Detail(int embers, int smoke, int trailStep) {
        public static final Detail FULL = new Detail(100,100,1);
        public Detail {
            if (embers<0 || embers>100 || smoke<0 || smoke>100 || trailStep<1 || trailStep>3)
                throw new IllegalArgumentException("Invalid particle detail");
        }
    }

    interface Sink {
        default Detail detail() { return Detail.FULL; }
        default void beginShell() {}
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
