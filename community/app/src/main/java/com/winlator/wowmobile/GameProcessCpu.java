package com.winlator.wowmobile;

/** Bounded CPU history from the lifetime watcher's existing /proc/PID/stat read.
 * 100% means one CPU core; this is not Android UI CPU or a GPU measurement.
 * Process identity stays in memory and is never returned in the snapshot. */
final class GameProcessCpu {
    private static final int CAPACITY=24;
    private static final long MAX_INTERVAL_MS=10000, MAX_AGE_MS=86400000;
    private final int cores;
    private final long[] durations=new long[CAPACITY];
    private final double[] cpuMillis=new double[CAPACITY];
    private int pid, next, count;
    private long started, ticks, at, hz, lastIntervalAt;
    private boolean identity, baseline;

    GameProcessCpu(int cores) { this.cores=Math.max(1,Math.min(64,cores)); }

    /** Break the baseline at world/background/read failures; keep the last
     * measured world intervals, with their actual age, for a later report. */
    void pause() { baseline=false; }

    void sample(int pid,long started,long ticks,long hz,long now,boolean world) {
        if(pid<=0 || started<0 || ticks<0 || hz<=0 || hz>100000 || now<0) { pause();return; }
        if(!identity || this.pid!=pid || this.started!=started) {
            this.pid=pid;this.started=started;identity=true;count=next=0;baseline=false;
        }
        if(!world) { pause();return; }
        if(baseline) {
            long elapsed=now-at;
            if(now<=at || ticks<this.ticks || hz!=this.hz) { count=next=0; }
            else if(elapsed<=MAX_INTERVAL_MS) {
                double used=(ticks-this.ticks)*(1000.0/hz);
                double capacity=elapsed*(double)cores;
                // Tick quantisation can overshoot a fully busy core by a tick.
                // Larger discontinuities are not a plausible CPU observation.
                if(Double.isFinite(used) && used<=capacity+2000.0/hz) {
                    durations[next]=elapsed;cpuMillis[next]=Math.min(used,capacity);
                    next=(next+1)%CAPACITY;count=Math.min(CAPACITY,count+1);lastIntervalAt=now;
                }
            }
        }
        this.ticks=ticks;this.hz=hz;at=now;baseline=true;
    }

    /** Local versioned numeric record: version, mean/peak in tenths of a
     * percent, covered ms, age at capture in ms, interval count, CPU core cap.
     * Null is unavailable, whereas a valid idle interval explicitly contains 0. */
    long[] snapshot(long now) {
        if(count==0 || now<lastIntervalAt || now-lastIntervalAt>MAX_AGE_MS)return null;
        long covered=0;double used=0,peak=0;
        for(int i=0;i<count;i++) {
            covered+=durations[i];used+=cpuMillis[i];
            peak=Math.max(peak,cpuMillis[i]/durations[i]*1000);
        }
        return new long[]{1,Math.round(used/covered*1000),Math.round(peak),covered,
                now-lastIntervalAt,count,cores};
    }
}
