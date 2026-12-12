package com.winlator.wowmobile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Bundled, version-specific notes only. No network or machine translation. */
public final class ReleaseNotesLoader {
    public static final int MAX_BYTES = 128 * 1024;
    public interface Source { InputStream open(String path) throws IOException; }
    private ReleaseNotesLoader() {}

    /** Missing, empty or invalid translations fall back to the same English version. */
    public static String load(Source assets, String version, String language) {
        if (version == null || version.length() > 48 ||
                !version.matches("[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}(?:-[A-Za-z0-9][A-Za-z0-9.-]*)?")) return null;
        if (language != null && !"en".equals(language) && language.matches("[a-z]{2}(?:-[A-Z]{2})?")) {
            String translated = read(assets, "release-notes/" + language + "/" + version + ".txt");
            if (translated != null) return translated;
        }
        return read(assets, "release-notes/" + version + ".txt");
    }

    private static String read(Source assets, String path) {
        try (InputStream input = assets.open(path)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int count; (count = input.read(buffer)) != -1;) {
                if (count == 0) {
                    int single = input.read();
                    if (single == -1) break;
                    if (bytes.size() == MAX_BYTES) return null;
                    bytes.write(single);
                } else {
                    if (count > MAX_BYTES - bytes.size()) return null;
                    bytes.write(buffer, 0, count);
                }
            }
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
            if (text.startsWith("\ufeff")) text = text.substring(1);
            return text.trim().isEmpty() ? null : text;
        } catch (IOException unavailable) { return null; }
    }
}
