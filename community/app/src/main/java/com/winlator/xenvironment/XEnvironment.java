package com.winlator.xenvironment;

import android.content.Context;

import com.winlator.core.FileUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.function.BooleanSupplier;

public class XEnvironment implements Iterable<EnvironmentComponent> {
    private final Context context;
    private final RootFS rootFS;
    private final File temporaryDirectory;
    private final ArrayList<EnvironmentComponent> components = new ArrayList<>();
    private final ArrayList<EnvironmentComponent> attempted = new ArrayList<>();
    private final ArrayList<EnvironmentComponent> started = new ArrayList<>();
    private final Object lifecycleLock = new Object();
    private volatile boolean stopRequested;

    public XEnvironment(Context context, RootFS rootFS) {
        this(context, rootFS, new File(context.getFilesDir(), "tmp"));
    }

    public XEnvironment(Context context, RootFS rootFS, File temporaryDirectory) {
        this.context = context;
        this.rootFS = rootFS;
        this.temporaryDirectory = temporaryDirectory;
    }

    public Context getContext() {
        return context;
    }

    public RootFS getRootFS() {
        return rootFS;
    }

    public void addComponent(EnvironmentComponent environmentComponent) {
        synchronized (components) {
            environmentComponent.environment = this;
            components.add(environmentComponent);
        }
    }

    public <T extends EnvironmentComponent> T getComponent(Class<T> componentClass) {
        for (EnvironmentComponent component : this) {
            if (component.getClass() == componentClass) return (T)component;
        }
        return null;
    }

    @Override
    public Iterator<EnvironmentComponent> iterator() {
        synchronized (components) {
            return new ArrayList<>(components).iterator();
        }
    }

    public File getTmpDir() {
        File tmpDir = temporaryDirectory;
        if (!tmpDir.isDirectory()) {
            tmpDir.mkdirs();
            FileUtils.chmod(tmpDir, 0771);
        }
        return tmpDir;
    }

    public void startEnvironmentComponents() {
        startEnvironmentComponents(() -> false);
    }

    public void startEnvironmentComponents(BooleanSupplier cancelled) {
        synchronized (lifecycleLock) {
            if (stopRequested || cancelled.getAsBoolean()) return;
            FileUtils.clear(getTmpDir());
            for (EnvironmentComponent component : this) {
                if (stopRequested || cancelled.getAsBoolean()) return;
                if (attempted.contains(component)) continue;
                // start() can allocate resources and then throw. That component
                // still owns resources and must participate in teardown.
                attempted.add(component);
                component.start();
                synchronized (components) { started.add(component); }
            }
        }
    }

    public void stopEnvironmentComponents() {
        stopRequested = true;
        synchronized (lifecycleLock) {
            synchronized (components) { started.clear(); }
            Throwable failure = null;
            // Consumers stop before servers. Never call stop on unattempted
            // components, or lose later cleanup because one component failed.
            for (int i = attempted.size() - 1; i >= 0; i--) {
                try {
                    attempted.get(i).stop();
                    attempted.remove(i);
                } catch (RuntimeException | Error error) {
                    if (failure == null) failure = error;
                    else if (error != failure) failure.addSuppressed(error);
                }
            }
            // Keep failed entries for a retry and propagate failure so owners
            // do not release the client lease or report successful shutdown.
            if (failure instanceof RuntimeException) throw (RuntimeException)failure;
            if (failure instanceof Error) throw (Error)failure;
        }
    }

    private ArrayList<EnvironmentComponent> startedSnapshot() {
        synchronized (components) { return new ArrayList<>(started); }
    }

    public void onPause() {
        for (EnvironmentComponent environmentComponent : startedSnapshot()) environmentComponent.onPause();
    }

    public void onResume() {
        for (EnvironmentComponent environmentComponent : startedSnapshot()) environmentComponent.onResume();
    }
}
