package com.winlator.wowmobile.dualdisplay;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Input ownership. The caller serializes access using its existing input lock. */
public final class OwnedInput {
    public interface Sink { void change(int control, boolean down); }
    private final Sink sink;
    private final Map<String, Set<Integer>> owners = new LinkedHashMap<>();

    public OwnedInput(Sink sink) {
        if (sink == null) throw new IllegalArgumentException("sink");
        this.sink = sink;
    }

    // Control IDs will be mapped centrally to X keycodes/mouse buttons by the adapter.
    public void set(String owner, int control, boolean down) {
        if (owner == null || owner.isEmpty()) throw new IllegalArgumentException("owner");
        Set<Integer> held = owners.get(owner);
        if (down) {
            boolean alreadyDown = heldByAny(control);
            if (held == null) { held = new LinkedHashSet<>(); owners.put(owner, held); }
            if (held.add(control) && !alreadyDown) sink.change(control, true);
        } else if (held != null && held.remove(control)) {
            if (held.isEmpty()) owners.remove(owner);
            if (!heldByAny(control)) sink.change(control, false);
        }
    }

    public void release(String owner) {
        Set<Integer> held = owners.get(owner);
        if (held == null) return;
        // Release the action before its modifier, in reverse press order.
        ArrayList<Integer> controls = new ArrayList<>(held);
        for (int i = controls.size() - 1; i >= 0; i--) set(owner, controls.get(i), false);
    }

    public void releaseAll() {
        for (String owner : new ArrayList<>(owners.keySet())) release(owner);
    }

    public boolean isHeldBy(String owner, int control) {
        Set<Integer> held = owners.get(owner);
        return held != null && held.contains(control);
    }

    private boolean heldByAny(int control) {
        for (Set<Integer> held : owners.values()) if (held.contains(control)) return true;
        return false;
    }
}
