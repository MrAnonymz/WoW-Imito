package com.winlator.wowmobile;
import org.json.*;
import java.util.*;
/** The local session file is not trusted as an upload. Re-allowlist every field. */
public final class GameReportSessionFilter {
    public static JSONObject filter(JSONObject raw) throws Exception {
        JSONObject out=new JSONObject(); if(raw==null)raw=new JSONObject();
        long age=raw.optLong("ageMs",-1);if(age>=0&&age<=86400000)out.put("ageMs",age);
        JSONArray samples=new JSONArray(), source=raw.optJSONArray("samples");
        if(source!=null)for(int i=Math.max(0,source.length()-24);i<source.length();i++) {
            JSONObject s=source.optJSONObject(i),v=new JSONObject();if(s==null)continue;
            for(Iterator<String> it=s.keys();it.hasNext();) {
                String k=it.next();Object value=s.opt(k);
                if(k.matches("atMs|resourceAtMs|appCpuMs|heartbeatAgeMs|fpsHalf|worstFrameMs|framesOver50|latency10Ms|frameSampleAgeMs|luaAddonId|luaLine|luaCategory|availableRamMiB|thermalStatus|batteryTenthsC")
                    &&(value instanceof Integer||value instanceof Long)&&((Number)value).longValue()>=0&&((Number)value).longValue()<=1000000000000L)v.put(k,value);
                else if(k.matches("heartbeatSeen|memoryPressure")&&value instanceof Boolean)v.put(k,value);
                else if(k.equals("phase")&&s.optString(k).matches("starting|foreground|background|world-touch|world-controller|bridge-stale|activity-ended"))v.put(k,value);
            }
            if(v.length()>0)samples.put(v);
        }
        out.put("samples",samples);
        JSONArray lua=new JSONArray(),src=raw.optJSONArray("savedLua");Set<String> unique=new HashSet<>();
        if(src!=null)for(int i=0;i<src.length()&&lua.length()<160;i++) {
            String line=src.optString(i,"");
            if(line.matches("loaded\\|[A-Za-z0-9_.+\\-]{1,80}|error\\|Interface/AddOns/[A-Za-z0-9_./+\\-]{1,170}\\|[0-9]{1,6}\\|[1-6]")&&!line.contains("..")&&unique.add(line))lua.put(line);
        }
        out.put("savedLua",lua);
        JSONArray exits=new JSONArray(), rawExits=raw.optJSONArray("androidExits");
        if(rawExits!=null)for(int i=0;i<Math.min(8,rawExits.length());i++) {
            JSONObject e=rawExits.optJSONObject(i),v=new JSONObject();if(e==null)continue;
            for(String k:new String[]{"ageMs","reason","status","pssKiB","rssKiB"}) {
                Object n=e.opt(k);if((n instanceof Integer||n instanceof Long)&&((Number)n).longValue()>=0&&((Number)n).longValue()<=1000000000000L)v.put(k,n);
            }exits.put(v);
        }
        out.put("androidExits",exits);return out;
    }
}
