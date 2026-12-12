package com.winlator.wowmobile;

import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Small private records shared by the launcher and runtime processes.
 * Read the committed file every time; SharedPreferences caches are process-local. */
public final class GameReportRecords {
    public static final String LAUNCH="support/report-launch.json";
    public static final String FOREVER="support/forever-report.json";
    private static final int LIMIT=65536;
    private GameReportRecords() {}
    public static JSONObject read(File file) {
        try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] block=new byte[2048];int n;
            while((n=in.read(block))!=-1) {
                if(out.size()+n>LIMIT)return new JSONObject();
                out.write(block,0,n);
            }
            return new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
        } catch(Exception unavailable) { return new JSONObject(); }
    }
    public static void write(File file,JSONObject record) throws IOException {
        byte[] data=record.toString().getBytes(StandardCharsets.UTF_8);
        if(data.length>LIMIT)throw new IOException("report_record_too_large");
        File directory=file.getParentFile();
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("report_record_directory");
        Path temp=Files.createTempFile(directory.toPath(),file.getName(),".tmp");
        try {
            try(FileOutputStream out=new FileOutputStream(temp.toFile())) {out.write(data);out.getFD().sync();}
            try {Files.move(temp,file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException unsupported) {Files.move(temp,file.toPath(),StandardCopyOption.REPLACE_EXISTING);}
        } finally {Files.deleteIfExists(temp);}
    }
    public static boolean matches(JSONObject record,int versionCode,String scope,long generation,long now) {
        long started=record.optLong("started"),age=now-started;
        return started>0 && age>=0 && age<=86400000L && record.optInt("versionCode",-1)==versionCode &&
                (scope==null || scope.equals(record.optString("scope"))) && (generation<=0 || started==generation);
    }
}
