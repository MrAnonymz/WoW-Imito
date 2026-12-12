package com.winlator.wowmobile.official;

/** A launcher visit has a different purpose from a request to play. No account data is stored here. */
public enum ForeverAccountAction {
    PLAY, SWITCH_WOW_ACCOUNT, SIGN_OUT, MANAGE_DOWNLOAD;

    public static ForeverAccountAction parse(String value) {
        if (SWITCH_WOW_ACCOUNT.name().equals(value)) return SWITCH_WOW_ACCOUNT;
        if (MANAGE_DOWNLOAD.name().equals(value)) return MANAGE_DOWNLOAD;
        if (SIGN_OUT.name().equals(value)) return SIGN_OUT;
        return PLAY;
    }

    public boolean automaticPlay() { return this == PLAY; }

    public String title() {
        if (this == MANAGE_DOWNLOAD) return "Open Battle.net";
        return this == SIGN_OUT ? "Sign out of Battle.net" : "Switch WoW account";
    }

    public String instructions() {
        if (this == MANAGE_DOWNLOAD) return "Open Battle.net";
        return this == SIGN_OUT
                ? "Open the profile menu in Battle.net and choose Log Out. You can then sign in with another Battle.net account."
                : "In Battle.net, choose your WoW account and region above Play, for example WoW1 (EU) or WoW2 (EU). Then press Play. Battle.net remembers your selection.";
    }

    public String readyHint() {
        return this == SIGN_OUT ? "Profile menu > Log Out" : "Choose your WoW account above Play";
    }
}
