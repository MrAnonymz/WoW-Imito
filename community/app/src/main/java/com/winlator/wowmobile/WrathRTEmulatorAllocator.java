package com.winlator.wowmobile;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Local x86-emulator diagnostic only; never installs or modifies a runtime. */
public final class WrathRTEmulatorAllocator {
    private static final long SIZE = 26678736;
    private static final String SHA256 =
            "163a914ea454534e7d598a4cea2baca4ea5cc62112bd37c04b83889873a20d85";

    private WrathRTEmulatorAllocator() {}

    /** Low maps are allowed only for the independently reviewed allocator. */
    public static boolean verified(File binary) {
        try {
            if (binary == null || !binary.isFile() || binary.length() != SIZE) return false;
        }
        catch (SecurityException failure) { return false; }
        try (FileInputStream input = new FileInputStream(binary)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            long total = 0;
            for (int count; (count = input.read(buffer)) != -1;) {
                total += count;
                if (total > SIZE) return false;
                digest.update(buffer, 0, count);
            }
            if (total != SIZE) return false;
            byte[] hash = digest.digest();
            for (int i = 0; i < hash.length; i++) {
                int expected = Integer.parseInt(SHA256.substring(i * 2, i * 2 + 2), 16);
                if ((hash[i] & 255) != expected) return false;
            }
            return true;
        }
        catch (IOException | SecurityException | NoSuchAlgorithmException failure) {
            return false;
        }
    }
}
