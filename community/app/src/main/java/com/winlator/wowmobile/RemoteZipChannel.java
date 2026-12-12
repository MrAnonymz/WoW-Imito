package com.winlator.wowmobile;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.util.regex.*;

/** HTTP byte ranges let ZipFile read its directory without saving the archive. */
public final class RemoteZipChannel implements SeekableByteChannel {
    public interface Cancellation { boolean cancelled(); }
    public interface Probe { void update(String step,long bytes); }
    public static final class NoRanges extends IOException {}
    private final URL address;
    private final Cancellation cancellation;
    private final Probe probe;
    private long lastProbe;
    private long length, position, wirePosition=-1, wireEnd=-1, metadataRead;
    private String etag, modified;
    private boolean open=true, metadata=true;
    private HttpURLConnection connection;
    private InputStream input;
    private final byte[] buffer=new byte[65536];
    public RemoteZipChannel(URL url, Cancellation cancellation) throws IOException {
        this(url,cancellation,(step,bytes)->{});
    }
    public RemoteZipChannel(URL url, Cancellation cancellation,Probe probe) throws IOException {
        address=url;this.cancellation=cancellation;this.probe=probe;
        probe.update("1/4 - Connecting to the ZIP server",0);
        connection=connect(url,"bytes=0-0",null,null);
        int code=connection.getResponseCode();
        try {
            if(code==200) throw new NoRanges();
            if(code!=206) throw new IOException("The ZIP link did not return a downloadable file (HTTP "+code+").");
            long[] range=range(connection);
            if(range[0]!=0 || range[1]!=0 || range[2]<22 || range[2]>64L*1024*1024*1024)
                throw new IOException("Invalid or oversized ZIP response.");
            length=range[2];etag=connection.getHeaderField("ETag");modified=connection.getHeaderField("Last-Modified");
            probe.update("2/4 - Reading the ZIP file list",0);
        } finally { disconnect(); }
    }
    public static URL validate(String value) throws IOException {
        if(value==null || value.length()>8192) throw new IOException("Enter a direct HTTP or HTTPS link to a ZIP file.");
        URL url=new URL(value.trim());
        if(!(url.getProtocol().equals("https")||url.getProtocol().equals("http")) || url.getHost().isEmpty() || url.getUserInfo()!=null)
            throw new IOException("Enter a direct HTTP or HTTPS ZIP link without a username or password.");
        return url;
    }
    public static HttpURLConnection connect(URL address,String range,String etag,String modified) throws IOException {
        URL current=address;
        for(int redirects=0;redirects<6;redirects++) {
            validate(current.toExternalForm());
            HttpURLConnection c=(HttpURLConnection)current.openConnection();
            c.setConnectTimeout(20000);c.setReadTimeout(20000);c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("User-Agent","WoWMobile/1.0");
            if(range!=null)c.setRequestProperty("Range",range);
            if(etag!=null && !etag.startsWith("W/"))c.setRequestProperty("If-Match",etag);
            else if(modified!=null)c.setRequestProperty("If-Unmodified-Since",modified);
            int code;
            try { code=c.getResponseCode(); } catch(IOException error) {c.disconnect();throw error;}
            if(code==301||code==302||code==303||code==307||code==308) {
                String location=c.getHeaderField("Location");c.disconnect();
                if(location==null)throw new IOException("The download redirect is missing its destination.");
                URL next=new URL(current,location);
                if(current.getProtocol().equals("https") && !next.getProtocol().equals("https"))
                    throw new IOException("The secure ZIP link redirects to an insecure connection.");
                current=next;continue;
            }
            return c;
        }
        throw new IOException("Too many download redirects. Use a direct ZIP link.");
    }
    private static long[] range(HttpURLConnection c)throws IOException {
        Matcher m=Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(String.valueOf(c.getHeaderField("Content-Range")));
        if(!m.matches())throw new IOException("The server returned an invalid ZIP byte range.");
        try {return new long[]{Long.parseLong(m.group(1)),Long.parseLong(m.group(2)),Long.parseLong(m.group(3))};}
        catch(NumberFormatException e){throw new IOException("Invalid ZIP size.");}
    }
    public void extractionStarted(){metadata=false;}
    @Override public int read(ByteBuffer destination)throws IOException {
        if(!open)throw new IOException("Download closed.");
        if(cancellation.cancelled() || Thread.currentThread().isInterrupted())throw new InterruptedIOException("Paused.");
        if(!destination.hasRemaining())return 0;
        if(position>=length)return -1;
        if(input==null || wirePosition!=position || position>wireEnd) {
            disconnect();
            // ZipFile seeks between central/local headers before extracting.
            // Do not open the entire remaining 18 GB for each small header:
            // Android may drain an HTTP body when it is closed for connection reuse.
            long requestedEnd=Math.min(length-1,position+(metadata?65536:8L*1024*1024)-1);
            connection=connect(address,"bytes="+position+"-"+requestedEnd,etag,modified);
            if(connection.getResponseCode()!=206)throw new IOException("The ZIP changed or the server stopped supporting byte ranges. Resume with the original file.");
            long[] r=range(connection);
            if(r[0]!=position || r[1]!=requestedEnd || r[2]!=length || (etag!=null && !etag.equals(connection.getHeaderField("ETag"))))
                throw new IOException("The ZIP file changed while downloading. Start again with a stable link.");
            if(!"identity".equalsIgnoreCase(connection.getHeaderField("Content-Encoding")) && connection.getHeaderField("Content-Encoding")!=null)
                throw new IOException("The server compressed a byte-range response incorrectly.");
            input=new BufferedInputStream(connection.getInputStream(),65536);wirePosition=position;wireEnd=requestedEnd;
        }
        int n=input.read(buffer,0,(int)Math.min(Math.min(buffer.length,destination.remaining()),wireEnd-position+1));
        if(n<0)throw new EOFException("The ZIP download was interrupted.");
        destination.put(buffer,0,n);position+=n;wirePosition=position;
        if(metadata) {
            if((metadataRead+=n)>32L*1024*1024)throw new IOException("The ZIP directory is too large.");
            long now=System.currentTimeMillis();
            if(now-lastProbe>=750){lastProbe=now;probe.update("2/4 - Reading the ZIP file list",metadataRead);}
        }
        return n;
    }
    private void disconnect(){if(input!=null)try{input.close();}catch(IOException ignored){}input=null;if(connection!=null)connection.disconnect();connection=null;wirePosition=-1;wireEnd=-1;}
    @Override public long position(){return position;}
    @Override public SeekableByteChannel position(long p)throws IOException{
        if(p<0||p>length)throw new IOException("Invalid ZIP offset.");
        // Consecutive ZIP members have small headers between them. Consume those
        // bytes instead of closing a useful HTTP range and opening another one.
        if(input!=null && wirePosition==position && p>position && p-position<=65536 && p<=wireEnd+1) {
            while(position<p){int n=input.read(buffer,0,(int)Math.min(buffer.length,p-position));if(n<0)throw new EOFException("The ZIP download was interrupted.");position+=n;wirePosition=position;}
        }
        position=p;return this;
    }
    @Override public long size(){return length;}
    @Override public boolean isOpen(){return open;}
    @Override public void close(){open=false;disconnect();}
    @Override public int write(ByteBuffer b){throw new UnsupportedOperationException();}
    @Override public SeekableByteChannel truncate(long size){throw new UnsupportedOperationException();}
}
