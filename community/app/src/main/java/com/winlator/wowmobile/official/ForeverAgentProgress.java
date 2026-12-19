package com.winlator.wowmobile.official;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Reads only wowf's numeric install state from Agent's protobuf product.db.
 * Schema: galaxy_blizzard_plugin/src/product_db.proto, revision 83cfb024.
 * Paths, account data, launch arguments and decryption keys are skipped.
 */
public final class ForeverAgentProgress {
    private static final int LIMIT = 4 * 1024 * 1024;
    public final double fraction;
    public final long totalBytes, remainingBytes, modified;
    public final boolean complete;
    private ForeverAgentProgress(double fraction, long total, long remaining, boolean complete, long modified) {
        this.fraction = fraction; totalBytes = total; remainingBytes = remaining; this.complete = complete; this.modified = modified;
    }
    /** Product metadata can exist before a download or survive a prior install. */
    boolean hasInstallProgressSince(long start) {
        return modified >= start && fraction > 0;
    }

    public static ForeverAgentProgress read(File prefix) {
        File file = new File(prefix, "drive_c/ProgramData/Battle.net/Agent/product.db");
        long modified = file.lastModified();
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            long size = input.length();
            if (size < 1 || size > LIMIT) return null;
            byte[] bytes = new byte[(int)size]; input.readFully(bytes);
            if (input.length() != size || file.lastModified() != modified) return null;
            return parse(bytes, modified);
        } catch (IOException | SecurityException unavailable) { return null; }
    }
    static ForeverAgentProgress parse(byte[] bytes, long modified) {
        if (bytes == null || bytes.length == 0 || bytes.length > LIMIT) return null;
        try {
            Cursor root = new Cursor(bytes, 0, bytes.length);
            Product found = null;
            while (root.more()) {
                int tag = root.tag();
                if (tag == 10) {
                    Product product = product(root.message());
                    if (product.uid.equals("wowf") || product.code.equals("wowf")) {
                        if (found != null) return null;
                        found = product;
                    }
                } else root.skip(tag);
            }
            if (found == null) return null;
            boolean complete = found.installed && found.playable && found.updated;
            double fraction = found.progress;
            if (found.total >= 0 && found.remaining >= 0) {
                if (found.remaining > found.total) return null;
                if (fraction < 0 && found.total > 0) fraction = 1.0 - found.remaining / (double)found.total;
            }
            if (complete) fraction = 1;
            return new ForeverAgentProgress(fraction, found.total, found.remaining, complete, modified);
        } catch (IOException malformed) { return null; }
    }
    private static final class Product {
        String uid = "", code = "";
        boolean installed, playable, updated;
        double progress = -1;
        long total = -1, remaining = -1;
    }
    private static Product product(Cursor input) throws IOException {
        Product result = new Product();
        while (input.more()) {
            int tag = input.tag();
            if (tag == 10) result.uid = input.productCode();
            else if (tag == 18) result.code = input.productCode();
            else if (tag == 34) state(input.message(), result);
            else input.skip(tag);
        }
        return result;
    }
    private static void state(Cursor input, Product result) throws IOException {
        while (input.more()) {
            int tag = input.tag();
            if (tag == 10) base(input.message(), result);
            else if (tag == 34) update(input.message(), result);
            else input.skip(tag);
        }
    }
    private static void base(Cursor input, Product result) throws IOException {
        while (input.more()) {
            int tag = input.tag();
            if (tag == 8) result.installed = input.number() == 1;
            else if (tag == 16) result.playable = input.number() == 1;
            else if (tag == 24) result.updated = input.number() == 1;
            else input.skip(tag);
        }
    }
    private static void update(Cursor input, Product result) throws IOException {
        while (input.more()) {
            int tag = input.tag();
            if (tag == 17) {
                double value = Double.longBitsToDouble(input.fixed64());
                if (!Double.isFinite(value) || value < 0 || value > 1) throw new IOException();
                result.progress = value;
            } else if (tag == 32) result.total = input.number();
            else if (tag == 40) result.remaining = input.number();
            else input.skip(tag);
        }
    }
    private static final class Cursor {
        final byte[] bytes; final int end; int offset;
        Cursor(byte[] bytes, int start, int end) { this.bytes = bytes; offset = start; this.end = end; }
        boolean more() { return offset < end; }
        int tag() throws IOException {
            long value = number();
            if (value < 8 || value > Integer.MAX_VALUE) throw new IOException();
            return (int)value;
        }
        long number() throws IOException {
            long value = 0;
            for (int shift = 0; shift < 63; shift += 7) {
                if (!more()) throw new IOException();
                int next = bytes[offset++] & 255;
                value |= (long)(next & 127) << shift;
                if ((next & 128) == 0) return value;
            }
            throw new IOException();
        }
        long fixed64() throws IOException {
            require(8); long result = 0;
            for (int i = 0; i < 8; i++) result |= (long)(bytes[offset++] & 255) << (8 * i);
            return result;
        }
        void require(long size) throws IOException { if (size < 0 || size > end - offset) throw new IOException(); }
        Cursor message() throws IOException {
            long length = number(); require(length);
            Cursor result = new Cursor(bytes, offset, offset + (int)length); offset += (int)length; return result;
        }
        String productCode() throws IOException {
            Cursor value = message();
            if (value.end - value.offset > 64) return "";
            String code = new String(bytes, value.offset, value.end - value.offset, StandardCharsets.US_ASCII);
            return code.matches("[a-z0-9_]{1,64}") ? code : "";
        }
        void skip(int tag) throws IOException {
            switch (tag & 7) {
                case 0:
                    // Unknown fields can be signed protobuf integers, including -1.
                    for (int i = 0; i < 10; i++) { require(1); int value = bytes[offset++] & 255; if ((value & 128) == 0) return; }
                    throw new IOException();
                case 1: require(8); offset += 8; break;
                case 2: message(); break;
                case 5: require(4); offset += 4; break;
                default: throw new IOException();
            }
        }
    }
}
