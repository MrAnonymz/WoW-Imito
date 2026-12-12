package com.winlator.wowmobile.dualdisplay;

/** Explicit session-only display choice; never auto-select another display. */
public final class DualDisplayPolicy {
    public static final int NONE = -1;

    public static final class Screen {
        public final int id;
        public final boolean valid, presentation, activityAllowed;
        public Screen(int id, boolean valid, boolean presentation) {
            this(id,valid,presentation,false);
        }
        public Screen(int id,boolean valid,boolean presentation,boolean activityAllowed){
            this.id=id;this.valid=valid;this.presentation=presentation;this.activityAllowed=activityAllowed;
        }
    }

    private DualDisplayPolicy() { }

    /** Removing the companion task must not close the separate live game task. */
    public static boolean isControlsTask(String ownPackage,String rootPackage,String rootClass){
        if(ownPackage==null || !ownPackage.equals(rootPackage))return false;
        return "com.winlator.wowmobile.dualdisplay.DualDisplayActivity".equals(rootClass)
                || "com.winlator.wowmobile.dualdisplay.ForeverDualDisplayActivity".equals(rootClass);
    }

    /** Selection is explicit for this session; Android display IDs are not persistent identities. */
    public static int select(boolean enabled, int gameDisplay, int chosenDisplay, Screen[] screens) {
        if (!enabled || gameDisplay < 0 || chosenDisplay < 0 || gameDisplay == chosenDisplay || screens == null)
            return NONE;
        for (Screen screen : screens)
            if (screen != null && screen.id == chosenDisplay && screen.valid && (screen.presentation || screen.activityAllowed))
                return screen.id;
        // Never fall back to a different monitor/cast target after disconnect.
        return NONE;
    }

    /** Focus moving between our two windows is not a loss of the game session. */
    public static boolean acceptsInput(boolean resumed, boolean gameWindowFocused,
                                       boolean panelWindowFocused, boolean panelAttached) {
        return resumed && (gameWindowFocused || (panelAttached && panelWindowFocused));
    }
}
