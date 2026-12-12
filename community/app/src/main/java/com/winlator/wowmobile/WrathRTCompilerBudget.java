package com.winlator.wowmobile;

/** Shared guest/host budget; leaves Android free to schedule CPUs and thermals. */
public final class WrathRTCompilerBudget {
    private WrathRTCompilerBudget() {}
    // Legacy DXVK builds pipelines in the guest and Vortek dispatches the
    // driver work in a separate pool. Leave a fast core for the game thread.
    public static int hostWorkers(int budget) { return Math.max(1, (budget - 1) / 2); }
    public static int guestWorkers(int budget) { return Math.max(1, budget - 1 - hostWorkers(budget)); }
    public static int threads(int processors, int performanceCores, long ramBytes) {
        int available=Math.max(1,processors);
        // Missing sysfs data is common on OEM kernels. Eight logical CPUs do
        // not establish four fast cores (e.g. a 2+6 mobile CPU).
        int capacity=performanceCores>0?Math.min(available,performanceCores):Math.min(2,available);
        int memoryLimit=ramBytes<=0 || ramBytes<5500L*1024*1024?2:4;
        return Math.max(1,Math.min(memoryLimit,Math.min(capacity,Math.max(1,available-2))));
    }
}
