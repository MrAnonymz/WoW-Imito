package com.winlator.wowmobile.official;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;

/** Bounded pipe framing only. Callers must filter each line before retaining it. */
final class ForeverOutputLines {
    private ForeverOutputLines() { }

    static void read(InputStream input, Consumer<String> filteredConsumer) throws IOException {
        byte[] buffer = new byte[8192];
        StringBuilder line = new StringBuilder();
        boolean truncated = false;
        int read;
        while ((read = input.read(buffer)) != -1) {
            for (int i = 0; i < read; i++) {
                int value = buffer[i] & 255;
                if (value == '\n') {
                    if (!truncated && line.length() != 0) filteredConsumer.accept(line.toString());
                    line.setLength(0);
                    truncated = false;
                } else if (value != '\r') {
                    if (line.length() < 2048) line.append((char)value);
                    else truncated = true;
                }
            }
        }
        // A process can close its pipe immediately after its final error.
        // It need not print a trailing newline. Do not lose that bounded line.
        if (!truncated && line.length() != 0) filteredConsumer.accept(line.toString());
    }
}
