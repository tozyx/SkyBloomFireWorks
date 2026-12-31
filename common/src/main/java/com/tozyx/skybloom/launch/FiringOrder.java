package com.tozyx.skybloom.launch;

import java.util.random.RandomGenerator;

/** Ordered sequences keep pauses through the last shell. Random shuffles only loaded slots. */
public enum FiringOrder {
    ROW("order.row"), COLUMN("order.column"), ALTERNATE("order.alternate"),
    RANDOM("order.random");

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
        slots=remaining(slots,mask);
        if (this==RANDOM) {
            for (int i=slots.length-1;i>0;i--) {
                int j=rng.nextInt(i+1);
                int tmp=slots[i]; slots[i]=slots[j]; slots[j]=tmp;
            }
        }
        return slots;
    }

    int[] remaining(int[] slots,int mask) {
        if (this==RANDOM) return java.util.Arrays.stream(slots).filter(i -> (mask & (1<<i))!=0).toArray();
        int end=slots.length;
        while (end>0 && (mask & (1<<slots[end-1]))==0) end--;
        return end==slots.length ? slots : java.util.Arrays.copyOf(slots,end);
    }

    static FiringOrder from(int id) {
        return id>=0 && id<values().length ? values()[id] : ROW;
    }
}
