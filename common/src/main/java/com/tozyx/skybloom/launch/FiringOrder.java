package com.tozyx.skybloom.launch;

import java.util.Arrays;
import java.util.random.RandomGenerator;

/** Slots are row-major. Only occupied slots consume a beat. */
public enum FiringOrder {
    ROW("order.row",0,1,2,3,4,5,6,7,8),
    COLUMN("order.column",0,3,6,1,4,7,2,5,8),
    ALTERNATE("order.alternate",0,2,3,5,6,8,1,7,4),
    RANDOM("order.random"),
    SALVO("order.salvo");

    public final String label;
    private final int[] order;
    FiringOrder(String label,int... order) {
        this.label=label;
        this.order=order.length==0?new int[]{0,1,2,3,4,5,6,7,8}:order;
    }

    public int[] plan(int mask,RandomGenerator rng) {
        int[] slots=Arrays.stream(order).filter(i->(mask & (1<<i))!=0).toArray();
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
