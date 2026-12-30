package com.tozyx.skybloom.launch;

import java.util.random.RandomGenerator;

/** A timed beat belongs to a position, even when it has no shell. */
public enum FiringOrder {
    ROW("order.row"), COLUMN("order.column"), ALTERNATE("order.alternate"),
    RANDOM("order.random"), SALVO("order.salvo");

    public static final int SIDE=4, SLOTS=SIDE*SIDE;
    public static final int MIN_INTERVAL=20, DEFAULT_INTERVAL=40, MAX_INTERVAL=100;
    public final String label;
    FiringOrder(String label) { this.label=label; }

    public int[] plan(int mask,RandomGenerator rng) {
        if (mask==0) return new int[0];
        int[] slots=new int[SLOTS];
        for (int i=0;i<SLOTS;i++) {
            int row=i/SIDE, col=i%SIDE;
            slots[i]=switch (this) {
                case COLUMN -> col*SIDE+row;
                case ALTERNATE -> row*SIDE+(col%2==0 ? col/2 : SIDE-1-col/2);
                default -> i;
            };
        }
        if (this==RANDOM) for (int i=slots.length-1;i>0;i--) {
            int j=rng.nextInt(i+1);
            int tmp=slots[i]; slots[i]=slots[j]; slots[j]=tmp;
        }
        return slots;
    }

    static FiringOrder from(int id) {
        return id>=0 && id<values().length ? values()[id] : ROW;
    }
}
