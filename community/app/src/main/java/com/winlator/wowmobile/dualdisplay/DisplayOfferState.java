package com.winlator.wowmobile.dualdisplay;

/** Cancel suppresses automatic prompts, never the player's explicit reconnect action. */
public final class DisplayOfferState {
    private boolean offered;

    public boolean automatic(boolean hasCandidate, boolean connected, boolean launching, boolean choosing) {
        return !offered && reconnect(hasCandidate, connected, launching, choosing);
    }

    public boolean reconnect(boolean hasCandidate, boolean connected, boolean launching, boolean choosing) {
        return hasCandidate && !connected && !launching && !choosing;
    }

    public void offered() { offered = true; }
    public void displayAdded() { offered = false; }
}
