package com.winlator.wowmobile;

/** Streaming XXH64, seed zero, as specified at Cyan4973/xxHash/doc/xxhash_spec.md.
 * Used only for Grimfall's official HTTPS file manifest.
 * No hashing runs while the game is active. */
final class ClientXxHash64 {
    private static final long P1=0x9E3779B185EBCA87L,P2=0xC2B2AE3D27D4EB4FL,
            P3=0x165667B19E3779F9L,P4=0x85EBCA77C2B2AE63L,P5=0x27D4EB2F165667C5L;
    private long v1=P1+P2,v2=P2,v3=0,v4=-P1,total;
    private final byte[] tail=new byte[32];
    private int used;
    void update(byte[] data,int offset,int length) {
        if(offset<0||length<0||offset>data.length-length)throw new IndexOutOfBoundsException();
        total+=length;int end=offset+length;
        if(length<32-used){System.arraycopy(data,offset,tail,used,length);used+=length;return;}
        if(used>0){int n=32-used;System.arraycopy(data,offset,tail,used,n);stripe(tail,0);offset+=n;used=0;}
        while(offset<=end-32){stripe(data,offset);offset+=32;}
        used=end-offset;if(used>0)System.arraycopy(data,offset,tail,0,used);
    }
    private void stripe(byte[] b,int p){v1=round(v1,read64(b,p));v2=round(v2,read64(b,p+8));v3=round(v3,read64(b,p+16));v4=round(v4,read64(b,p+24));}
    private static long round(long acc,long lane){return Long.rotateLeft(acc+lane*P2,31)*P1;}
    private static long merge(long h,long v){return (h^round(0,v))*P1+P4;}
    private static long read32(byte[] b,int p){return (b[p]&255L)|((b[p+1]&255L)<<8)|((b[p+2]&255L)<<16)|((b[p+3]&255L)<<24);}
    private static long read64(byte[] b,int p){return read32(b,p)|(read32(b,p+4)<<32);}
    long value() {
        long h=total>=32?merge(merge(merge(merge(Long.rotateLeft(v1,1)+Long.rotateLeft(v2,7)+Long.rotateLeft(v3,12)+Long.rotateLeft(v4,18),v1),v2),v3),v4):P5;
        h+=total;int p=0;
        while(p<=used-8){h=Long.rotateLeft(h^round(0,read64(tail,p)),27)*P1+P4;p+=8;}
        if(p<=used-4){h=Long.rotateLeft(h^(read32(tail,p)*P1),23)*P2+P3;p+=4;}
        while(p<used){h=Long.rotateLeft(h^((tail[p++]&255L)*P5),11)*P1;}
        h^=h>>>33;h*=P2;h^=h>>>29;h*=P3;h^=h>>>32;return h;
    }
    String hex(){return String.format(java.util.Locale.ROOT,"%016x",value());}
}
