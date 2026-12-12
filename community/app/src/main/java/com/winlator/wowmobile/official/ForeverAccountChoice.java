package com.winlator.wowmobile.official;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Remembers one manual Play choice in this private prefix, without account credentials. */
public final class ForeverAccountChoice {
    private final File file;
    private String confirmed = "";
    private String stableHash = "", stableLabel = "";
    private long stableSince;

    public ForeverAccountChoice(File prefix, ForeverAccountAction action) throws IOException {
        file = new File(prefix, ".imito-wow-account-choice");
        if (action == ForeverAccountAction.SWITCH_WOW_ACCOUNT || action == ForeverAccountAction.SIGN_OUT) {
            Files.deleteIfExists(file.toPath());
        } else if (file.isFile() && file.length() == 64) {
            String value = new String(Files.readAllBytes(file.toPath()), StandardCharsets.US_ASCII);
            if (valid(value)) confirmed = value;
        }
    }

    public boolean confirmed() { return !confirmed.isEmpty(); }
    public boolean matches(String selection) { return confirmed() && confirmed.equals(selection); }

    /** Do not offer the temporary default account while Battle.net restores its selection. */
    public void observe(ForeverProgress state, long now) {
        String hash = state != null && state.mainWindowReady && ForeverLaunchRequest.canRequest(state)
                && !state.selectedAccountLabel().isEmpty() ? state.selectedAccountHash() : "";
        if (!hash.equals(stableHash)) {
            stableHash = hash;
            stableSince = now;
        }
        stableLabel = hash.isEmpty() ? "" : state.selectedAccountLabel();
    }

    public String offer(long now) {
        return valid(stableHash) && !matches(stableHash) && now - stableSince >= 3000 ? stableHash : "";
    }
    public String label() { return stableLabel; }
    public boolean accepts(String requested, long now) {
        return valid(requested) && requested.equals(offer(now));
    }

    public void rememberManualPlay(String selection) throws IOException {
        if (!valid(selection) || matches(selection)) return;
        File pending = new File(file.getParentFile(), file.getName() + ".pending");
        try {
            Files.write(pending.toPath(), selection.getBytes(StandardCharsets.US_ASCII));
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            confirmed = selection;
        } finally { Files.deleteIfExists(pending.toPath()); }
    }

    private static boolean valid(String value) { return value != null && value.matches("[0-9a-f]{64}"); }
}
