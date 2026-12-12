package com.winlator.wowmobile.official;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

/** Avoid replacing generated addon settings when the effective settings did not change. */
final class ForeverGeneratedText {
    static void write(File target, String text) throws IOException {
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
        if (target.isFile() && target.length()==bytes.length &&
                Arrays.equals(Files.readAllBytes(target.toPath()),bytes)) return;
        File parent=target.getParentFile();
        if (!parent.isDirectory()&&!parent.mkdirs()) throw new IOException("Cannot prepare addon settings.");
        File staged=File.createTempFile(".imito-", ".tmp",parent);
        try {
            Files.write(staged.toPath(),bytes);
            Files.move(staged.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(staged.toPath()); }
    }
}
