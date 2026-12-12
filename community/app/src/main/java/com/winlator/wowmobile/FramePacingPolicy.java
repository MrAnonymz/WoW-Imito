package com.winlator.wowmobile;

/** One foreground limiter, chosen by the active renderer, never by phone model.
 * A saved logical cap distinguishes player edits from our own Config.wtf value. */
public final class FramePacingPolicy {
    public static final int DEFAULT_FPS = 0;
    public static final int POLICY_VERSION = 1;
    public static final int ECO_FPS = 40;
    private FramePacingPolicy() {}
    public static final class Plan {
        public final String logicalCap, gameCap, previousEcoCap;
        public final int limit;
        Plan(String logical, String game, String previous, int limit) {
            logicalCap=logical;gameCap=game;previousEcoCap=previous;this.limit=limit;
        }
    }
    private static String valid(String value) {
        return value!=null && value.matches("[0-9]{1,4}") ? value : Integer.toString(DEFAULT_FPS);
    }
    public static int limit(String value) {
        return Integer.parseInt(valid(value));
    }
    public static int checkedLimit(int value) { return value>=0 && value<=9999 ? value : DEFAULT_FPS; }
    public static int ecoLimit(int value) {
        return value==30 || value==40 || value==50 || value==60 ? value : ECO_FPS;
    }
    /** Player0 means unlimited. DXVK0 means its default, so disable explicitly. */
    public static int dxvkLimit(int value) {
        int checked=checkedLimit(value);
        return checked==0 ? -1 : checked;
    }
    public static Plan plan(String current, String applied, String savedLogical,
            boolean wasEco, String previousEco, boolean eco, int ecoFps, boolean rendererOwnsLimit, int policyVersion) {
        String logical=valid(current!=null && current.equals(applied) ? savedLogical : current);
        // Old releases wrote game0 plus a managed logical60. The original
        // marker cannot distinguish that default from an explicit saved60.
        // Migrate this one legacy representation once; new explicit60 survives.
        if(policyVersion<POLICY_VERSION && !wasEco && "0".equals(current) &&
                "0".equals(applied) && "60".equals(savedLogical))logical="0";
        String previous=valid(previousEco);
        if(eco) {
            if(!wasEco)previous=logical;
            logical=Integer.toString(ecoLimit(ecoFps));
        } else if(wasEco)logical=previous;
        int target=limit(logical);
        return new Plan(logical,rendererOwnsLimit ? "0" : Integer.toString(target),previous,target);
    }
}
