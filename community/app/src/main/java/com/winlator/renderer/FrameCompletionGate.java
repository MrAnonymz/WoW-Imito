package com.winlator.renderer;

/** Producer reuse requires both safe GPU completion and one composition pass. */
public final class FrameCompletionGate {
    private final Runnable release;
    private boolean gpu, drawn, released;
    public FrameCompletionGate(Runnable release) { this.release=release; }
    public void gpuComplete() { signal(true); }
    public void composed() { signal(false); }
    private void signal(boolean fromGpu) {
        boolean ready;
        synchronized (this) {
            if (fromGpu) gpu=true; else drawn=true;
            ready=gpu && drawn && !released;
            if (ready) released=true;
        }
        if (ready) release.run();
    }
}
