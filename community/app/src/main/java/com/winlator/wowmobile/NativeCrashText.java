package com.winlator.wowmobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Android tombstone.proto: faulting thread's module/relative-PC/build-id and
 * fixed diagnostic tokens. Never include registers, memory, command line,
 * logs, paths, arbitrary symbols or the original abort message.
 * https://android.googlesource.com/platform/system/core/+/main/debuggerd/proto/tombstone.proto
 */
public final class NativeCrashText {
    private static final int LIMIT=8*1024*1024;
    private static final Set<String> CALLS = new HashSet<>(Arrays.asList(
            "abort", "__fortify_fatal", "__assert2", "__stack_chk_fail",
            "pthread_mutex_lock", "pthread_mutex_unlock", "pthread_mutex_destroy",
            "android_fdsan_close_with_tag", "__FD_SET_chk", "glFenceSync", "glClientWaitSync", "glDeleteSync"));
    private static final Set<String> ABORTS = new HashSet<>(Arrays.asList(
            "destroyed_mutex", "invalid_mutex", "fd_ownership", "fd_set_bounds",
            "heap_corruption", "stack_corruption", "jni_check", "assertion"));
    private NativeCrashText() {}
    private static String abortKind(String text) {
        String s=text.toLowerCase(Locale.ROOT);
        if(s.contains("pthread_mutex")&&s.contains("destroyed mutex"))return "destroyed_mutex";
        if(s.contains("pthread_mutex")&&s.contains("invalid mutex"))return "invalid_mutex";
        if(s.contains("fdsan")||s.contains("attempted to close file descriptor"))return "fd_ownership";
        if(s.contains("fortify")&&s.contains("fd_set"))return "fd_set_bounds";
        if(s.contains("scudo error")||s.contains("corrupted heap")||s.contains("double free"))return "heap_corruption";
        if(s.contains("stack corruption detected"))return "stack_corruption";
        if(s.contains("jni detected error"))return "jni_check";
        if(s.contains("assertion")&&s.contains("failed"))return "assertion";
        return "";
    }
    /** Uses fixed vocabulary only, including when handed untrusted report metadata. */
    public static String diagnosticSummary(String text) {
        if(text==null)return "";
        LinkedHashSet<String> tokens=new LinkedHashSet<>();
        for(String line:text.split("\\n")) {
            if(line.startsWith("Native abort: ")&&ABORTS.contains(line.substring(14)))tokens.add(line.substring(14));
            if(line.startsWith("Native call: ")&&CALLS.contains(line.substring(13)))tokens.add(line.substring(13));
            if(tokens.size()==6)break;
        }
        return tokens.isEmpty()?"":"Native diagnostic: "+String.join(", ",tokens)+".\n\n";
    }
    public static String read(InputStream input) throws IOException {
        ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] block=new byte[8192];int n;
        while((n=input.read(block))!=-1){if(data.size()+n>LIMIT)throw new IOException("Native report too large");data.write(block,0,n);}
        byte[] bytes=data.toByteArray();Cursor c=new Cursor(bytes,0,bytes.length);
        long tid=-1;List<Cursor> entries=new ArrayList<>();String abort="";
        while(c.next()) {
            if(c.field==6&&c.wire==0)tid=c.number;
            if(c.field==16&&c.wire==2&&entries.size()<1024)entries.add(c.child());
            if(c.field==14&&c.wire==2&&c.length<=16384)abort=abortKind(c.text());
        }
        if(tid<0)return "No faulting thread was recorded.\n";
        for(Cursor entry:entries){
            long id=-1;Cursor thread=null;
            while(entry.next()){
                if(entry.field==1&&entry.wire==0)id=entry.number;
                if(entry.field==2&&entry.wire==2)thread=entry.child();
            }
            if(id!=tid||thread==null)continue;
            StringBuilder result=new StringBuilder();int count=0;Set<String> calls=new LinkedHashSet<>();
            if(!abort.isEmpty())result.append("Native abort: ").append(abort).append('\n');
            while(thread.next()&&count<32)if(thread.field==4&&thread.wire==2){
                Cursor frame=thread.child();long pc=0;String file="",build="";
                while(frame.next()){
                    if(frame.field==1&&frame.wire==0)pc=frame.number;
                    if(frame.field==6&&frame.wire==2&&frame.length<=4096)file=frame.text();
                    if(frame.field==8&&frame.wire==2&&frame.length<=128)build=frame.text();
                    if(frame.field==4&&frame.wire==2&&frame.length<=128) {
                        String call=frame.text();if(CALLS.contains(call))calls.add(call);
                    }
                }
                String name=file.substring(Math.max(file.lastIndexOf('/'),file.lastIndexOf('\\'))+1);
                if(name.contains("..")||!name.matches("[A-Za-z0-9_.+-]{1,100}\\.(?:so(?:\\.[0-9]{1,3}){0,3}|dll|exe)|linker64?|box64|FEXInterpreter|wine64?|wineserver"))name="anonymous";
                result.append("Native frame: ").append(name).append(" + 0x").append(Long.toUnsignedString(pc,16));
                if(build.matches("[a-fA-F0-9]{8,128}"))result.append(" build=").append(build.toLowerCase(Locale.ROOT));
                result.append('\n');count++;
            }
            for(String call:calls)result.append("Native call: ").append(call).append('\n');
            return result.length()>0?result.toString():"No native frames were available.\n";
        }
        return "Faulting thread is missing from the native report.\n";
    }
    private static final class Cursor {
        final byte[] data;final int end;int pos,field,wire,start,length;long number;
        Cursor(byte[] data,int start,int end){this.data=data;pos=start;this.end=end;}
        long varint() throws IOException {
            long v=0;
            for(int i=0;i<10;i++){
                if(pos==end)throw new IOException("Truncated protobuf");int b=data[pos++]&255;
                if(i==9&&(b&254)!=0)throw new IOException("Invalid protobuf integer");
                v|=(long)(b&127)<<(7*i);if((b&128)==0)return v;
            }throw new IOException("Invalid protobuf integer");
        }
        boolean next() throws IOException {
            if(pos==end)return false;
            long tag=varint();if(tag<=0||tag>0xffffffffL)throw new IOException("Invalid field");
            field=(int)(tag>>>3);wire=(int)(tag&7);if(field==0)throw new IOException("Invalid field");
            length=0;number=0;
            if(wire==0){number=varint();return true;}
            long size=wire==2?varint():wire==1?8:wire==5?4:-1;
            if(size<0||size>end-pos)throw new IOException("Invalid protobuf length");
            start=pos;length=(int)size;pos+=length;return true;
        }
        Cursor child(){return new Cursor(data,start,start+length);}
        String text(){return new String(data,start,length,StandardCharsets.UTF_8);}
    }
}
