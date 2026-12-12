package com.winlator.core;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Prefer the platform API when present; retain older Android's process field. */
public final class ProcessIdentity {
    private static final Method PUBLIC_PID = publicPid();
    private ProcessIdentity() {}

    private static Method publicPid() {
        try { return java.lang.Process.class.getMethod("pid"); }
        catch (NoSuchMethodException absentOnOlderAndroid) { return null; }
    }

    public static int pid(java.lang.Process process) throws ReflectiveOperationException {
        if (PUBLIC_PID != null) {
            try { return checked((Number) PUBLIC_PID.invoke(process)); }
            catch (InvocationTargetException unsupported) {
                if (!(unsupported.getCause() instanceof UnsupportedOperationException)) throw unsupported;
            }
        }
        // OEM implementations may inherit this field rather than declare it.
        for (Class<?> type = process.getClass(); type != null; type = type.getSuperclass()) {
            final Field field;
            try { field = type.getDeclaredField("pid"); }
            catch (NoSuchFieldException inherited) { continue; }
            field.setAccessible(true);
            try { return checked((Number) field.get(process)); }
            finally { field.setAccessible(false); }
        }
        throw new NoSuchFieldException("Process identity unavailable");
    }

    private static int checked(Number value) throws ReflectiveOperationException {
        long pid = value == null ? -1 : value.longValue();
        if (pid <= 0 || pid > Integer.MAX_VALUE)
            throw new ReflectiveOperationException("Invalid process identity");
        return (int) pid;
    }
}
