package com.winlator.wowmobile;

/** Streaming XXH32, seed zero (Cyan4973/xxHash specification).
 * Integrity check for the official Triumvirate HTTPS manifest. */
final class ClientXxHash32 {
    private static final int P1=0x9E3779B1,P2=0x85EBCA77,P3=0xC2B2AE3D,P4=0x27D4EB2F,P5=0x165667B1;
    private int v1=P1+P2,v2=P2,v3,v4=-P1,used;private long total;
    private final byte[] tail=new byte[16];
    void update(byte[] data,int offset,int length) {
        if(offset<0||length<0||offset>data.length-length)throw new IndexOutOfBoundsException();
        total+=length;int end=offset+length;
        if(length<16-used){System.arraycopy(data,offset,tail,used,length);used+=length;return;}
        if(used>0){int n=16-used;System.arraycopy(data,offset,tail,used,n);stripe(tail,0);offset+=n;used=0;}
        while(offset<=end-16){stripe(data,offset);offset+=16;}
        used=end-offset;if(used>0)System.arraycopy(data,offset,tail,0,used);
    }
    private void stripe(byte[] b,int p){v1=round(v1,read(b,p));v2=round(v2,read(b,p+4));v3=round(v3,read(b,p+8));v4=round(v4,read(b,p+12));}
    private static int read(byte[] b,int p){return(b[p]&255)|((b[p+1]&255)<<8)|((b[p+2]&255)<<16)|((b[p+3]&255)<<24);}
    private static int round(int acc,int lane){return Integer.rotateLeft(acc+lane*P2,13)*P1;}
    int value() {
        int h=total>=16?Integer.rotateLeft(v1,1)+Integer.rotateLeft(v2,7)+Integer.rotateLeft(v3,12)+Integer.rotateLeft(v4,18):P5;
        h+=(int)total;int p=0;
        while(p<=used-4){h=Integer.rotateLeft(h+read(tail,p)*P3,17)*P4;p+=4;}
        while(p<used)h=Integer.rotateLeft(h+(tail[p++]&255)*P5,11)*P1;
        h^=h>>>15;h*=P2;h^=h>>>13;h*=P3;h^=h>>>16;return h;
    }
    String hex(){return String.format(java.util.Locale.ROOT,"%08x",value());}
}
