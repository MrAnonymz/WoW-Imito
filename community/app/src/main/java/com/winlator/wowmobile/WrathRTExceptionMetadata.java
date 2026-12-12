package com.winlator.wowmobile;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Numeric exception metadata only. Never forwards debug strings or registers. */
public final class WrathRTExceptionMetadata {
    private static final Pattern EVENT = Pattern.compile(
        "^([0-9a-fA-F]{4,8}):trace:seh:dispatch_exception code=([0-9a-fA-F]{8}) \\([A-Za-z0-9_]+\\) flags=([0-9a-fA-F]{1,16}) addr=([0-9a-fA-F]{8,16})$");
    private static final Pattern INFO = Pattern.compile(
        "^([0-9a-fA-F]{4,8}):trace:seh:dispatch_exception +info\\[([01])\\]=([0-9a-fA-F]{8,16})$");
    private static final Pattern HEAP = Pattern.compile(
        "^([0-9a-fA-F]{4,8}):(warn|err):heap:([A-Za-z_][A-Za-z_0-9]*) (.*)$");
    private static final Pattern POINTER = Pattern.compile("(?<![A-Za-z0-9_])(?:0x)?[0-9a-fA-F]{8,16}(?![A-Za-z0-9_])");
    private static final Pattern GRAPHICS = Pattern.compile(
        "^([0-9a-fA-F]{4,8}):err:(d3d|opengl):([A-Za-z_][A-Za-z_0-9]*) (.*)$");
    private static final Pattern GL_ERROR = Pattern.compile(
        "^>>>>>>> (GL_INVALID_ENUM|GL_INVALID_VALUE|GL_INVALID_OPERATION|GL_OUT_OF_MEMORY|GL_INVALID_FRAMEBUFFER_OPERATION|GL_STACK_OVERFLOW|GL_STACK_UNDERFLOW|GL_CONTEXT_LOST) \\(0x([0-9a-fA-F]{1,8})\\) from .*$");
    private final Set<String> accessViolations = new HashSet<>();
    private static final Pattern STARTUP = Pattern.compile(
        "^([0-9a-fA-F]{4,8}):err:(module|process|wineboot|win32u|winediag):([A-Za-z_][A-Za-z_0-9]*) (.*)$");
    private int emitted;

    public synchronized String accept(String line) {
        if (line == null || line.length() > 2048 || emitted >= 2048) return null;
        line = line.trim();
        Matcher startup = STARTUP.matcher(line);
        if (startup.matches()) {
            String payload = startup.group(4).toLowerCase(java.util.Locale.ROOT);
            String category = payload.contains("permission denied") ? "permission" :
                payload.contains("not found") ? "not_found" :
                payload.contains("could not load") || payload.contains("failed to load") ? "load_failed" :
                payload.contains("could not open") || payload.contains("failed to open") ? "open_failed" : "other";
            emitted++;
            return "startup_error channel="+startup.group(2)+" function="+startup.group(3)+" category="+category;
        }
        Matcher event = EVENT.matcher(line);
        if (event.matches()) {
            String tid = event.group(1);
            accessViolations.remove(tid);
            if (!event.group(2).equalsIgnoreCase("c0000005")) return null;
            if (accessViolations.size() >= 128) accessViolations.clear();
            accessViolations.add(tid);
            emitted++;
            return "access_violation tid="+tid+" code="+event.group(2)+
                " flags="+event.group(3)+" address="+event.group(4);
        }
        Matcher info = INFO.matcher(line);
        if (info.matches() && accessViolations.contains(info.group(1))) {
            if (info.group(2).equals("1")) accessViolations.remove(info.group(1));
            emitted++;
            return "access_info tid="+info.group(1)+" index="+info.group(2)+" value="+info.group(3);
        }
        Matcher heap = HEAP.matcher(line);
        if (heap.matches()) {
            StringBuilder result = new StringBuilder("heap_").append(heap.group(2))
                .append(" tid=").append(heap.group(1)).append(" function=").append(heap.group(3));
            Matcher pointer = POINTER.matcher(heap.group(4));
            for (int i=0; i<6 && pointer.find(); i++) result.append(" value=").append(pointer.group());
            emitted++;
            return result.toString();
        }
        Matcher graphics = GRAPHICS.matcher(line);
        if (graphics.matches()) {
            emitted++;
            // Record only fixed error categories; shader text and debug payloads
            // are deliberately discarded, even if they look like numbers.
            String category = graphics.group(4).equals("Failed to map bo.") ? "map_bo_failed" :
                graphics.group(4).equals("Failed to map chunk memory.") ? "map_chunk_failed" : "other";
            Matcher glError = GL_ERROR.matcher(graphics.group(4));
            if (graphics.group(3).equals("wined3d_check_gl_call") && glError.matches())
                category = glError.group(1)+" error=0x"+glError.group(2);
            return "graphics_error tid="+graphics.group(1)+" channel="+graphics.group(2)+
                " function="+graphics.group(3)+" category="+category;
        }
        return null;
    }
}
