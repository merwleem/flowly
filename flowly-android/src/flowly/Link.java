package ru.merwleem.flowly;

import org.bouncycastle.crypto.agreement.jpake.*;
import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import javax.net.ssl.*;

/** Each provisional TLS connection must pass all three J-PAKE rounds, bound
 * to its server certificate, before exchanging names, requests or media. */
final class Link implements Closeable {
    static final int MAGIC=0x50524c31, MAX_FRAME=6*1024*1024;
    static final int PING=1, WAIT=2, CONFIG=3, FRAME=4, DENY=5, END=6, CANCEL=7, CONTROL=8, GESTURE=9, AUDIO=10, HIDE=11, SHOW=12,
            MIRROR=13, EXTEND=14, MONITOR_ERROR=15, DESKTOP_START=16, PAINTED=17, COMPAT=18,
            STILL=19, IDENTIFY=20, VIDEO_ERROR=21, USB_RECEIVED=22, TEXT=23, NO_EDITOR=24;
    static final String V_TEXT="\020\026";
    boolean keyboard,iosSender,iosFeedback,legacyViewer;
    static final String V_IOS_POINTER="\014\032";
    static final String V_IOS_ACK="\017\027";
    // v1.0 removes all control characters from the authenticated name field.
    // These two extension bytes therefore also work with view-only v1.0 peers.
    private static final String V11="\036\002";
    private static final String V12="\035\003"+V11;
    private static final String V13="\034\004"+V12;
    private static final String V15="\033\005"+V13;
    private static final String V18="\032\010"+V15;
    private static final String V21="\031\011"+V18;
    boolean resumeVideo,remembers,multi,controlsSupported,liveGestures,holdUpdates;
    final SSLSocket tls;
    final DataInputStream in;
    final DataOutputStream out;

    static final class Identity extends X509ExtendedKeyManager {
        final PrivateKey key;
        final X509Certificate cert;
        final byte[] pin;

        Identity(PrivateKey key, X509Certificate cert) throws Exception {
            this.key=key;
            this.cert=cert;
            pin=fingerprint(cert);
        }
        public String[] getClientAliases(String t, Principal[] p){return null;}
        public String chooseClientAlias(String[] t,Principal[] p,Socket s){return null;}
        public String[] getServerAliases(String t,Principal[] p){
            return t.equalsIgnoreCase(key.getAlgorithm()) ? new String[]{"cast"} : null;
        }
        public String chooseServerAlias(String t,Principal[] p,Socket s){
            return getServerAliases(t,p)!=null ? "cast" : null;
        }
        public String chooseEngineServerAlias(String t,Principal[] p,SSLEngine e){
            return chooseServerAlias(t,p,null);
        }
        public PrivateKey getPrivateKey(String alias){return "cast".equals(alias)?key:null;}
        public X509Certificate[] getCertificateChain(String alias){
            return "cast".equals(alias)?new X509Certificate[]{cert}:null;
        }
    }

    private static byte[] fingerprint(X509Certificate cert) throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
    }

    static final class Pinned implements X509TrustManager {
        final byte[] pin;
        Pinned(byte[] p){pin=p.clone();}
        public void checkClientTrusted(X509Certificate[] a,String t) throws CertificateException {
            throw new CertificateException();
        }
        public void checkServerTrusted(X509Certificate[] a,String t) throws CertificateException {
            try {
                if(a==null || a.length!=1 || !MessageDigest.isEqual(pin,fingerprint(a[0]))) {
                    throw new CertificateException("Certificate mismatch");
                }
            } catch(GeneralSecurityException ex){throw new CertificateException(ex);}
        }
        public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
    }

    Link(Socket socket, Identity server, String code) throws Exception {
        this(socket,server,code,15000);
    }

    Link(Socket socket, Identity server, String code,int greetingTimeout) throws Exception {
        boolean host=server!=null;
        socket.setTcpNoDelay(true);
        if(socket.getInetAddress().isLoopbackAddress())socket.setSendBufferSize(65536);
        socket.setSoTimeout(15000);
        socket.setKeepAlive(true);
        byte[] pin=new byte[32];
        SSLContext ssl=SSLContext.getInstance("TLS");
        if(host){
            pin=server.pin;
            DataOutputStream raw=new DataOutputStream(socket.getOutputStream());
            raw.writeInt(MAGIC);
            raw.write(pin);
            raw.flush();
            ssl.init(new KeyManager[]{server},null,null);
        } else {
            DataInputStream raw=new DataInputStream(socket.getInputStream());
            // A different local service may hold the default screen port.
            // A real host sends its greeting immediately, before TLS or PIN data.
            socket.setSoTimeout(greetingTimeout);
            if(raw.readInt()!=MAGIC)throw new IOException("Wrong peer");
            socket.setSoTimeout(15000);
            raw.readFully(pin);
            ssl.init(null,new TrustManager[]{new Pinned(pin)},null);
        }
        tls=(SSLSocket)ssl.getSocketFactory().createSocket(socket,
                socket.getInetAddress().getHostAddress(),socket.getPort(),true);
        tls.setUseClientMode(!host);
        ArrayList<String> versions=new ArrayList<>(Arrays.asList(tls.getSupportedProtocols()));
        versions.retainAll(Arrays.asList("TLSv1.3","TLSv1.2"));
        tls.setEnabledProtocols(versions.toArray(new String[0]));
        tls.setSoTimeout(30000);
        tls.startHandshake();
        in=new DataInputStream(new BufferedInputStream(tls.getInputStream(),32768));
        out=new DataOutputStream(new BufferedOutputStream(tls.getOutputStream(),32768));
        authenticate(host,code,Base64.getEncoder().encodeToString(pin));
    }

    private void number(BigInteger n) throws IOException {
        byte[] b=n.toByteArray();
        out.writeShort(b.length);
        out.write(b);
    }
    private BigInteger number() throws IOException {
        int n=in.readUnsignedShort();
        if(n==0||n>385)throw new IOException("Bad field");
        byte[] b=new byte[n];
        in.readFully(b);
        return new BigInteger(b);
    }
    private void proof(BigInteger[] a) throws IOException {number(a[0]);number(a[1]);}
    private BigInteger[] proof() throws IOException {return new BigInteger[]{number(),number()};}

    private void authenticate(boolean host,String code,String fingerprint) throws Exception {
        if(!code.matches("[0-9]{6}|[a-f0-9]{32}|[A-Za-z0-9_-]{43}"))throw new IOException("PIN format");
        String me=(host?"send/":"view/")+fingerprint;
        String them=(host?"view/":"send/")+fingerprint;
        char[] secret=code.toCharArray();
        JPAKEParticipant p=new JPAKEParticipant(me,secret);
        Arrays.fill(secret,'\0');
        JPAKERound1Payload r1=p.createRound1PayloadToSend();
        number(r1.getGx1());number(r1.getGx2());
        proof(r1.getKnowledgeProofForX1());proof(r1.getKnowledgeProofForX2());out.flush();
        p.validateRound1PayloadReceived(new JPAKERound1Payload(them,number(),number(),proof(),proof()));
        JPAKERound2Payload r2=p.createRound2PayloadToSend();
        number(r2.getA());proof(r2.getKnowledgeProofForX2s());out.flush();
        p.validateRound2PayloadReceived(new JPAKERound2Payload(them,number(),proof()));
        BigInteger key=p.calculateKeyingMaterial();
        JPAKERound3Payload r3=p.createRound3PayloadToSend(key);
        number(r3.getMacTag());out.flush();
        p.validateRound3PayloadReceived(new JPAKERound3Payload(them,number()),key);
    }

    // Keep the old suffix intact so pre-2.10 peers still recognise video and control.
    private static final String V210="\030\016"+V21;
    private static final String V211="\027\017"+V210;
    private static final String V212="\026\020"+V211;
    private static final String V_PEN="\025\021"+V212;
    private static final String V_INK="\024\022"+V_PEN;
    boolean desktopModes,identities,adaptive,penInput,inkV2;
    synchronized void desktopStart(int w,int h)throws IOException{
        out.writeByte(DESKTOP_START);out.writeInt(w);out.writeInt(h);out.flush();
    }
    synchronized void still(byte[] jpg)throws IOException{
        if(jpg.length<1||jpg.length>MAX_FRAME)throw new IOException("Image size");
        out.writeByte(STILL);out.writeInt(jpg.length);out.write(jpg);out.flush();
    }
    String peerId="";
    final Set<String> matches=new TreeSet<>();

    // Run only on an authenticated screen channel, never on a file channel.
    // The local installation ID is a lookup hint. Only proof of an existing
    // pair secret may reuse trust or merge rows, including pre-2.11 rows.
    private static byte[] proof(String key,boolean host,byte[] challenge)throws Exception{
        javax.crypto.Mac mac=javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(Base64.getUrlDecoder().decode(key),"HmacSHA256"));
        mac.update((byte)(host?41:42));
        return mac.doFinal(challenge);
    }
    String screenKey(boolean host,String id,Map<String,String> known,String active)throws Exception{
        if(!identities&&!active.isEmpty())return active;
        byte[] mine=new byte[16],theirs=new byte[16];
        new SecureRandom().nextBytes(mine);
        out.write(mine);out.flush();in.readFully(theirs);
        byte[] fresh=java.nio.ByteBuffer.allocate(32).put(host?mine:theirs).put(host?theirs:mine).array();
        if(identities){
            out.writeUTF(id);out.flush();peerId=in.readUTF();
            if(!peerId.matches("[0-9a-f]{32}")||id.equals(peerId))throw new IOException("Device identity");
            byte[] challenge=java.nio.ByteBuffer.allocate(96).put(fresh)
                .put((host?id:peerId).getBytes("US-ASCII")).put((host?peerId:id).getBytes("US-ASCII")).array();
            List<String> candidates=new ArrayList<>();
            for(Map.Entry<String,String> e:known.entrySet()){
                if(e.getValue().isEmpty()||e.getValue().equals(peerId))candidates.add(e.getKey());
            }
            if(candidates.size()>256)throw new IOException("Too many pairs");
            out.writeShort(candidates.size());
            for(String key:candidates)out.write(proof(key,host,challenge));
            out.flush();
            int count=in.readUnsignedShort();
            if(count>256)throw new IOException("Too many pairs");
            List<byte[]> remote=new ArrayList<>();
            for(int i=0;i<count;i++){byte[] p=new byte[32];in.readFully(p);remote.add(p);}
            for(String key:candidates){
                byte[] expected=proof(key,!host,challenge);
                for(byte[] p:remote)if(MessageDigest.isEqual(p,expected)){matches.add(key);break;}
            }
            if(!active.isEmpty()){
                if(!matches.contains(active))throw new IOException("Trust changed");
                return active;
            }
            if(!matches.isEmpty())return matches.iterator().next();
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(fresh);
    }
    String peerType="";
    private static final String V_USB="\023\023"+V_INK;
    // ADB acknowledges the local TCP hop, not delivery on the far device.
    // Credit is returned only after the far application consumes the complete frame.
    static final class VideoWindow {
        private int pending;
        synchronized boolean reserve(int waitMs)throws IOException{
            long until=System.nanoTime()+waitMs*1000000L;
            while(pending>=3){
                long left=until-System.nanoTime();
                if(left<=0)return false;
                try{wait((left+999999)/1000000);}
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
            }
            pending++;return true;
        }
        synchronized void received()throws IOException{
            if(pending<=0)throw new IOException("Unexpected video acknowledgement");
            pending--;notifyAll();
        }
    }
    VideoWindow usb;
    void receivedVideo()throws IOException{if(usb!=null||iosFeedback)signal(USB_RECEIVED);}
    boolean readyVideo(int waitMs)throws IOException{return usb==null||usb.reserve(waitMs);}
    String names(String name)throws IOException{return names(name,false);}
    String names(String name,boolean cable) throws IOException {
        byte[] b=(name+(cable?V_USB:V_INK)).getBytes("UTF-8");
        out.writeShort(b.length);
        out.write(b);
        out.flush();
        int n=in.readUnsignedShort();
        if(n<1||n>192)throw new IOException("Bad name");
        b=new byte[n];
        in.readFully(b);
        String rawName=new String(b,"UTF-8");
        peerType=rawName.startsWith("\u200b")?"pc":rawName.startsWith("\u200c")?"tablet":rawName.startsWith("\u200d")?"phone":"";
        iosSender=!cable&&(rawName.startsWith("\u200diPhone")||rawName.startsWith("\u200ciPad"))&&rawName.endsWith("\021\025\022\024"+V212);
        legacyViewer=iosSender&&rawName.endsWith("\016\030\021\025\022\024"+V212);
        iosFeedback=iosSender&&rawName.endsWith(V_IOS_ACK+"\021\025\022\024"+V212);
        if(cable&&rawName.endsWith(V_USB))usb=new VideoWindow();
        keyboard=rawName.endsWith(V_TEXT+(cable?V_USB:V_INK));
        inkV2=rawName.endsWith(V_INK);
        penInput=rawName.endsWith(V_PEN);
        adaptive=rawName.endsWith(V212);
        identities=rawName.endsWith(V211);
        desktopModes=rawName.endsWith(V210);
        resumeVideo=rawName.endsWith(V21);
        remembers=rawName.endsWith(V18);
        multi=!iosSender&&rawName.endsWith(V15);
        holdUpdates=rawName.endsWith(V13);
        liveGestures=rawName.endsWith(V12);
        controlsSupported=rawName.endsWith(V11);
        String s=rawName.replaceAll("[\\p{C}\\p{Zl}\\p{Zp}]","").trim();
        if(s.isEmpty())return "Android";
        return s.substring(0,Math.min(32,s.length()));
    }
    final VideoStats stats=new VideoStats();
    synchronized void ping()throws IOException{
        stats.sent();signal(PING);
    }
    synchronized void signal(int type) throws IOException {
        out.writeByte(type);out.flush();
    }
    synchronized void control(long grant)throws IOException{
        if(!controlsSupported)return;
        out.writeByte(CONTROL);out.writeLong(grant);out.flush();
    }
    synchronized void touch(Touch action)throws IOException{writeTouch(action);out.flush();}
    void writeTouch(Touch action)throws IOException{
        if(!controlsSupported)return;
        if(action.kind==Touch.TYPE_TEXT){
            if(keyboard&&action.valid()){out.writeByte(TEXT);out.writeLong(action.grant);out.writeUTF(action.text);}
            return;
        }
        out.writeByte(GESTURE);action.write(out);
    }
    synchronized void audio(byte[] block,int count)throws IOException{
        if(!controlsSupported||count<0||count>3840||count%4!=0)throw new IOException("PCM block");
        out.writeByte(AUDIO);out.writeShort(count);
        if(count!=0)out.write(block,0,count);
        out.flush();
    }
    synchronized void legacySize(int w,int h)throws IOException{
        out.writeByte(DESKTOP_START);out.writeInt(w);out.writeInt(h);out.flush();
    }
    synchronized void legacyFrame(ByteArrayOutputStream data)throws IOException{
        if(data.size()<1||data.size()>MAX_FRAME)throw new IOException("JPEG size");
        out.writeByte(STILL);out.writeInt(data.size());data.writeTo(out);out.flush();
    }
    synchronized void config(int w,int h,byte[] sps,byte[] pps) throws IOException {
        out.writeByte(CONFIG);out.writeInt(w);out.writeInt(h);
        out.writeInt(sps.length);out.write(sps);
        out.writeInt(pps.length);out.write(pps);
        out.flush();
    }
    synchronized void frame(byte[] data,int size,long time,int flags) throws IOException {
        if(size<1||size>MAX_FRAME)throw new IOException("Frame size");
        out.writeByte(FRAME);out.writeInt(size);out.writeLong(time);out.writeInt(flags);
        out.write(data,0,size);out.flush();
    }
    public void close() throws IOException {tls.close();}
}

/** Receiver-side video payload rate and round trip over the live stream. */
final class VideoStats {
    private long start,bytes,ping,last;
    private double mbps;
    private int rtt=-1;
    synchronized void sent(){
        long now=System.nanoTime();
        if(ping==0||now-ping>10000000000L)ping=now;
    }
    synchronized void echo(){
        if(ping==0)return;
        long ms=(System.nanoTime()-ping+500000)/1000000;
        rtt=(int)Math.min(9999,ms);ping=0;
    }
    synchronized void video(int size){
        long now=System.nanoTime();
        if(start==0)start=now;
        last=now;bytes+=size;
        if(now-start>=750000000L){
            mbps=bytes*8000.0/(now-start);bytes=0;start=now;
        }
    }
    synchronized String label(int fps){
        return String.format(Locale.ROOT,"%d FPS  ·  %.1f Мбит/с  ·  %s мс RTT",
            Math.max(0,fps),System.nanoTime()-last>2000000000L?0:mbps,rtt<0?"…":Integer.toString(rtt));
    }
}

// Sample only time blocked on the transport (including USB frame credits).
// Quiet scenes neither count as congestion nor trigger a quality recovery.
final class StreamBudget {
    private long since,blocked;
    private int count,timeouts,bad,good,level;
    void reset(){since=blocked=0;count=timeouts=bad=good=0;}
    int percent(){return new int[]{100,72,48,30}[level];}
    boolean sample(long start,boolean timeout){
        long now=System.nanoTime();
        if(since==0)since=start;
        count++;blocked+=now-start;
        if(timeout)timeouts++;
        long elapsed=now-since;
        if(elapsed<1200000000L)return false;
        boolean busy=timeouts>=2||blocked>elapsed*.72;
        bad=busy?bad+1:0;
        good=!busy&&timeouts==0&&count>=12&&blocked<elapsed*.40?good+1:0;
        count=timeouts=0;blocked=0;since=now;
        if(bad>=2&&level<3){level++;reset();return true;}
        if(good>=9&&level>0){level--;reset();return true;}
        return false;
    }
}
