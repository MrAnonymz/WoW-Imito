package com.winlator.wowmobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.zip.GZIPInputStream;
import org.json.*;

/** Streaming COPY/ADD reconstruction; never loads an APK or native library into RAM. */
public final class AppUpdatePatch {
    private static final byte[] MAGIC="IMITOD1\n".getBytes(StandardCharsets.US_ASCII);
    private static final int BUFFER=256*1024;

    public static void apply(File base,File patch,File output,AppUpdateRelease target,AppUpdateDelta delta,
                             BooleanSupplier cancelled,LongConsumer progress) throws IOException {
        Path out=output.toPath();
        if(Files.exists(out,LinkOption.NOFOLLOW_LINKS))throw new IOException("Output already exists.");
        if(base.getCanonicalFile().equals(output.getCanonicalFile()) || patch.getCanonicalFile().equals(output.getCanonicalFile()))
            throw new IOException("Unsafe patch output.");
        if(base.length()!=delta.baseBytes || !hash(base,cancelled).equals(delta.baseSha256) ||
                patch.length()!=delta.bytes || !hash(patch,cancelled).equals(delta.sha256))
            throw new IOException("Patch or installed APK has changed.");
        boolean created=false,complete=false;
        try(DataInputStream raw=new DataInputStream(new BufferedInputStream(new FileInputStream(patch),BUFFER));
            RandomAccessFile source=new RandomAccessFile(base,"r")) {
            byte[] magic=new byte[MAGIC.length];raw.readFully(magic);
            if(!Arrays.equals(magic,MAGIC))throw new IOException("Unsupported patch.");
            int headerSize=raw.readInt();
            if(headerSize<2 || headerSize>16384)throw new IOException("Patch header is invalid.");
            byte[] header=new byte[headerSize];raw.readFully(header);
            try {
                JSONObject h=new JSONObject(new String(header,StandardCharsets.UTF_8));
                if(h.optInt("schema")!=1 || !target.packageName.equals(h.optString("package")) ||
                        !target.version.equals(h.optString("version")) || target.versionCode!=h.optLong("versionCode") ||
                        target.bytes!=h.optLong("bytes") || !target.sha256.equals(h.optString("sha256")) ||
                        delta.baseBytes!=h.optLong("baseBytes") || delta.baseCode!=h.optLong("baseCode") ||
                        !delta.baseSha256.equals(h.optString("baseSha256")) || !delta.signerSha256.equals(h.optString("signerSha256")))
                    throw new IOException("Patch belongs to a different build.");
            } catch(JSONException error) {throw new IOException("Invalid patch header.",error);}
            check(cancelled);
            try(OutputStream file=Files.newOutputStream(out,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)) {
                created=true;
                MessageDigest digest=sha256();
                try(DataInputStream input=new DataInputStream(new GZIPInputStream(raw,BUFFER));
                    OutputStream dest=new BufferedOutputStream(new DigestOutputStream(file,digest),BUFFER)) {
                    byte[] buffer=new byte[BUFFER];long written=0;int commands=0;
                    while(true) {
                        check(cancelled);
                        int operation=input.readUnsignedByte();
                        if(operation==255)break;
                        if(++commands>200000 || (operation!=0 && operation!=1))throw new IOException("Invalid patch instruction.");
                        long offset=operation==0?input.readLong():0;
                        long count=input.readLong();
                        if(count<=0 || count>target.bytes-written || (operation==0 &&
                                (offset<0 || offset>delta.baseBytes || count>delta.baseBytes-offset)))
                            throw new IOException("Patch range is invalid.");
                        if(operation==0)source.seek(offset);
                        while(count>0) {
                            check(cancelled);
                            int n=(int)Math.min(count,buffer.length);
                            if(operation==0)source.readFully(buffer,0,n);else input.readFully(buffer,0,n);
                            dest.write(buffer,0,n);written+=n;count-=n;progress.accept(written);
                        }
                    }
                    if(written!=target.bytes || input.read()!=-1)throw new IOException("Patch output length is invalid.");
                    dest.flush();
                    if(!hex(digest.digest()).equals(target.sha256))throw new IOException("Reconstructed APK is damaged.");
                    check(cancelled);
                }
            }
            complete=true;
        } finally {if(created && !complete)Files.deleteIfExists(out);}
    }

    public static String hash(File file,BooleanSupplier cancelled)throws IOException {
        MessageDigest digest=sha256();byte[] buffer=new byte[BUFFER];
        try(InputStream in=new FileInputStream(file)){int n;while((n=in.read(buffer))!=-1){check(cancelled);digest.update(buffer,0,n);}}
        check(cancelled);return hex(digest.digest());
    }
    private static MessageDigest sha256(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private static void check(BooleanSupplier cancelled)throws InterruptedIOException {
        if(cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())throw new InterruptedIOException("Update cancelled.");
    }
    private AppUpdatePatch() {}
}
