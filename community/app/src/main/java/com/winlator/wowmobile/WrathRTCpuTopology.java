package com.winlator.wowmobile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Stable scheduler capacities, never current clocks or assumed CPU numbering. */
public final class WrathRTCpuTopology {
    private WrathRTCpuTopology() {}

    public static int readPerformanceCores(int configuredCores) {
        if (configuredCores < 1 || configuredCores > 64) return 0;
        long[] capacities = new long[configuredCores];
        for (int cpu = 0; cpu < configuredCores; cpu++) {
            try {
                capacities[cpu] = Long.parseLong(new String(Files.readAllBytes(Paths.get(
                        "/sys/devices/system/cpu/cpu" + cpu + "/cpu_capacity")),
                        StandardCharsets.US_ASCII).trim());
            } catch (Exception ignored) { return 0; }
        }
        return performanceCores(capacities);
    }

    public static int performanceCores(long[] capacities) {
        if (capacities == null || capacities.length == 0 || capacities.length > 64) return 0;
        long highest = 0;
        for (long value : capacities) {
            // An incomplete topology cannot distinguish little-only readings
            // from a homogeneous CPU. Unknown means a conservative budget.
            if (value <= 0 || value > 1048576) return 0;
            highest = Math.max(highest, value);
        }
        int fast = 0;
        for (long value : capacities) if (value * 5 >= highest * 4) fast++;
        return fast;
    }
}
