package com.winlator.wowmobile;

import java.util.*;

/** Java exception types and code locations only; never exception messages,
 * thread names, filenames, URLs or arguments that may contain player data. */
public final class GameJavaCrashText {
    private GameJavaCrashText() {}
    private static boolean name(String value) {
        return value!=null && value.length()<=180 && value.matches("(?:com\\.winlator|java|javax|android|androidx|com\\.android|org\\.json|libcore)\\.[A-Za-z0-9_.$]+") && !value.contains("..");
    }
    public static List<String> summarize(Throwable error) {
        List<String> out=new ArrayList<>();Set<Throwable> seen=Collections.newSetFromMap(new IdentityHashMap<Throwable,Boolean>());
        for(int cause=0;error!=null&&cause<6&&seen.add(error)&&out.size()<48;cause++,error=error.getCause()) {
            String type=error.getClass().getName();
            out.add("Java exception: "+(name(type)?type:"unknown"));
            int count=0;
            for(StackTraceElement f:error.getStackTrace()) {
                if(count>=24||out.size()>=48)break;
                if(!name(f.getClassName())||!f.getMethodName().matches("[A-Za-z0-9_$<>]{1,100}"))continue;
                out.add("Java frame: "+f.getClassName()+"#"+f.getMethodName()+":"+Math.max(0,f.getLineNumber()));count++;
            }
        }
        return out;
    }
    public static boolean valid(String line) {
        if(line==null||line.length()>310||line.contains(".."))return false;
        if(line.equals("Java exception: unknown"))return true;
        if(line.startsWith("Java exception: "))return name(line.substring(16));
        if(!line.startsWith("Java frame: "))return false;
        int hash=line.indexOf('#',12);return hash>12 && name(line.substring(12,hash))
                &&line.substring(hash+1).matches("[A-Za-z0-9_$<>]{1,100}:[0-9]{1,10}");
    }
}
