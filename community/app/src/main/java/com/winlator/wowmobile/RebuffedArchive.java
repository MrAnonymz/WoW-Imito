package com.winlator.wowmobile;

import java.io.*;

/** Loaded on demand by the launcher update worker; no polling or game-loop calls. */
final class RebuffedArchive implements AutoCloseable {
    static { System.loadLibrary("imito_mpq"); }
    private long handle;
    RebuffedArchive(File file,boolean writable)throws IOException {handle=open(file.getAbsolutePath(),writable);}
    long size(String path)throws IOException{return size(handle,path);}
    String hash(String path)throws IOException{return hash(handle,path);}
    void extract(String path,File output)throws IOException{extract(handle,path,output.getAbsolutePath());}
    void put(String path,File input)throws IOException{put(handle,path,input.getAbsolutePath());}
    @Override public void close()throws IOException{if(handle!=0){long h=handle;handle=0;close(h);}}
    static native String fileHash(String file)throws IOException;
    private static native long open(String file,boolean writable)throws IOException;
    private static native long size(long handle,String path)throws IOException;
    private static native String hash(long handle,String path)throws IOException;
    private static native void extract(long handle,String path,String output)throws IOException;
    private static native void put(long handle,String path,String input)throws IOException;
    private static native void close(long handle)throws IOException;
}
