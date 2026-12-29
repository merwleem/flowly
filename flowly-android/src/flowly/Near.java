package ru.merwleem.flowly;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;

final class Near implements AutoCloseable {
    static final int PORT=42796;
    static final class Peer {
        final String ip,name,kind,beacon;
        long seen;
        boolean receipts,direct,ios;
        Peer(String i,String n,String k,String b){beacon=b;ip=i;name=n;kind=k;seen=System.nanoTime();}
    }
    interface Events {
        void changed();
        void invite(Peer p,String token,Runnable shown);
        default void trusted(DatagramPacket d){}
        default void signed(DatagramPacket d,CompletableFuture<byte[]> reply){}
    }
    final Map<String,Peer> peers=new ConcurrentHashMap<>();
    final String id,kind,name;
    final Events events;
    volatile DatagramSocket socket;
    volatile boolean stopped;
    static String token(){return UUID.randomUUID().toString().replace("-","");}
    static void run(Runnable task){Thread t=new Thread(task,"Nearby");t.setDaemon(true);t.start();}
    // Rotate LAN discovery hints daily. A matching hint is never an authentication result.
    static String hint(String uuid,long day){
        return UUID.nameUUIDFromBytes(("flowly-near/"+day+"/"+uuid).getBytes(StandardCharsets.UTF_8)).toString().replace("-","");
    }
    static long day(){return System.currentTimeMillis()/86400000L;}
    static boolean pointsTo(String beacon,String uuid){
        if(uuid.isEmpty())return false;
        long day=day();
        return beacon.equals(hint(uuid,day))||beacon.equals(hint(uuid,day-1))||beacon.equals(hint(uuid,day+1));
    }
    // Keep Android's displayed, paired and advertised name compatible with all PL22 peers.
    static String cleanName(String name){
        if(name==null)return "";
        String clean=name.replaceAll("[|<>]"," ").replaceAll("[\\p{C}\\p{Zl}\\p{Zp}]","").trim();
        int n=Math.min(32,clean.length());
        if(n>0&&Character.isHighSurrogate(clean.charAt(n-1)))n--;
        return clean.substring(0,n).trim();
    }
    Near(String id,String name,String kind,Events e){this.id=id;String clean=cleanName(name);this.name=clean.isEmpty()?"Android":clean;this.kind=kind;events=e;run(this::serve);run(this::listen);}
    volatile ServerSocket server;
    private final Semaphore slots=new Semaphore(4);
    private final Map<String,Long> recent=new ConcurrentHashMap<>();
    private static final int MAGIC=0x464c5934;
    public void close(){
        stopped=true;
        DatagramSocket s=socket;if(s!=null)s.close();
        ServerSocket tcp=server;if(tcp!=null)try{tcp.close();}catch(IOException ignored){}
        waiting.clear();
    }
    private static boolean local(InetAddress a){
        return a instanceof Inet4Address&&(a.isSiteLocalAddress()||a.isLinkLocalAddress());
    }
    private String hello(){return server==null?"H3":"H4";}
    // UDP discovers devices. TCP uses the same port number, independently of UDP.
    private void serve(){
        while(!stopped){
            try(ServerSocket listener=new ServerSocket()){
                listener.setReuseAddress(true);
                listener.bind(new InetSocketAddress(PORT),4);
                server=listener;
                while(!stopped){
                    Socket client=listener.accept();
                    if(stopped||!local(client.getInetAddress())||!slots.tryAcquire()){client.close();continue;}
                    run(()->{
                        try(Socket c=client){receiveDirect(c);}
                        catch(Exception ignored){}finally{slots.release();}
                    });
                }
            }catch(IOException ignored){}finally{server=null;}
            if(!stopped)try{Thread.sleep(1500);}catch(InterruptedException e){return;}
        }
    }
    private void receiveDirect(Socket c)throws Exception{
        c.setSoTimeout(1500);
        DataInputStream in=new DataInputStream(c.getInputStream());
        DataOutputStream out=new DataOutputStream(c.getOutputStream());
        if(in.readInt()!=MAGIC||stopped)return;
        out.writeBytes(hint(id,day()));
        int port=in.readUnsignedShort(),size=in.readUnsignedShort();
        if(size==0||size>384||(port!=0&&size!=60))return;
        byte[] bytes=new byte[size];in.readFully(bytes);
        if(stopped)return;
        CompletableFuture<byte[]> reply=new CompletableFuture<>();
        if(port!=0){
            events.signed(new DatagramPacket(bytes,size,c.getInetAddress(),port),reply);
        }else{
            String[] x=parse(bytes,size);
            if(x==null||!x[4].matches("(?:R|[a-f0-9]{32}):[a-f0-9]{32}"))return;
            Peer p=new Peer(c.getInetAddress().getHostAddress(),x[3],x[2],x[1]);
            p.direct=p.receipts=true;
            Peer old=peers.get(p.ip);
            if(old==null&&peers.size()>=32)return;
            peers.put(p.ip,p);
            if(old==null||!p.beacon.equals(old.beacon))events.changed();
            dispatch(p,x[4],()->reply.complete(new byte[]{1}));
        }
        byte[] result=reply.get(port==0?1000:2400,TimeUnit.MILLISECONDS);
        out.write(result);
    }
    // A rotating hint filters stale addresses, not trust. Signed invitations
    // use exactly the same authenticated challenge/response as the UDP path.
    static byte[] exchange(Peer peer,int port,byte[] bytes,int count)throws IOException{
        InetAddress addr=InetAddress.getByName(peer.ip);
        if(!local(addr))throw new IOException();
        try(Socket c=new Socket()){
            c.connect(new InetSocketAddress(addr,PORT),600);
            c.setSoTimeout(port==0?1250:2650);
            DataOutputStream out=new DataOutputStream(c.getOutputStream());
            DataInputStream in=new DataInputStream(c.getInputStream());
            out.writeInt(MAGIC);
            byte[] beacon=new byte[32];in.readFully(beacon);
            if(!peer.beacon.equals(new String(beacon,StandardCharsets.US_ASCII)))throw new IOException();
            out.writeShort(port);out.writeShort(bytes.length);out.write(bytes);
            byte[] answer=new byte[count];in.readFully(answer);return answer;
        }
    }
    static final class Pending {
        final String ticket=token();
        final Runnable shown;
        Pending(Runnable shown){this.shown=shown;}
    }
    final Map<String,Pending> waiting=new ConcurrentHashMap<>();
    void request(String ip,Runnable timeout){request(ip,()->{},timeout);}
    void request(String ip,Runnable shown,Runnable timeout){
        deliver(ip,"R",()->true,shown,timeout);
    }
    void cancelRequest(String ip){waiting.remove("R:"+ip);}
    void offer(String ip,String key,java.util.function.BooleanSupplier active,Runnable shown,Runnable timeout){
        deliver(ip,key,active,shown,timeout);
    }
    private void acknowledge(String slot,String ticket){
        Pending item=waiting.get(slot);
        if(item!=null&&(ticket==null||ticket.equals(item.ticket))&&waiting.remove(slot,item)&&!stopped)item.shown.run();
    }
    // A receipt confirms that the UI displayed the dialog, never consent to connect.
    private void deliver(String ip,String action,java.util.function.BooleanSupplier active,Runnable shown,Runnable timeout){
        Peer peer=peers.get(ip);
        boolean modern=peer!=null&&peer.receipts;
        Pending item=new Pending(shown);
        String payload=modern?action+":"+item.ticket:action;
        boolean request=action.equals("R");
        String slot=(request?"R:":"O:")+ip;
        waiting.put(slot,item);
        run(()->{
            try{
                for(int i=0;i<12&&!stopped&&active.getAsBoolean()&&waiting.get(slot)==item;i++){
                    if(peer!=null&&(i==0&&peer.direct||i==4&&(peer.direct||peer.receipts))){
                        try{
                            if(exchange(peer,0,packet(payload),1)[0]==1){
                                acknowledge(slot,item.ticket);return;
                            }
                        }catch(IOException ignored){}
                    }
                    if(stopped||waiting.get(slot)!=item||!active.getAsBoolean())break;
                    try{emit(InetAddress.getByName(ip),payload);}catch(Exception ignored){}
                    Thread.sleep(450);
                }
            }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
            if(waiting.remove(slot,item)&&!stopped&&active.getAsBoolean()&&(modern||request))timeout.run();
        });
    }
    void receipt(InetAddress dst,String reply){
        run(()->{try{if(!stopped)emit(dst,reply);}catch(Exception ignored){}});
    }
    private byte[] packet(String action){
        return ("PL22|"+hint(id,day())+"|"+kind+"|"+name+"|"+action).getBytes(StandardCharsets.UTF_8);
    }
    void emit(InetAddress dst,String action)throws Exception{
        byte[] b=packet(action);
        socket.send(new DatagramPacket(b,b.length,dst,PORT));
    }
    void broadcast()throws Exception{
        Set<InetAddress> dst=new HashSet<>();dst.add(InetAddress.getByName("255.255.255.255"));
        for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))
            if(n.isUp()&&!n.isLoopback())for(InterfaceAddress a:n.getInterfaceAddresses())
                if(a.getBroadcast()!=null&&a.getAddress().isSiteLocalAddress())dst.add(a.getBroadcast());
        for(InetAddress a:dst)try{emit(a,hello());}catch(Exception ignored){}
    }
    void listen(){
        long next=0;

        while(!stopped)try(DatagramSocket s=new DatagramSocket(PORT)){
            socket=s;s.setBroadcast(true);s.setSoTimeout(750);
            byte[] buf=new byte[384];
            while(!stopped){
                long now=System.nanoTime();
                if(now>=next){
                    next=now+2500000000L;
                    try{broadcast();}catch(Exception ignored){}
                    for(Peer p:peers.values())if(now-p.seen>9500000000L&&peers.remove(p.ip,p))events.changed();
                }
                DatagramPacket d=new DatagramPacket(buf,buf.length);
                try{s.receive(d);}catch(SocketTimeoutException timeout){continue;}
                InetAddress a=d.getAddress();
                if(!local(a))continue;
                if(d.getLength()==60&&buf[0]==0x50&&buf[1]==0x54){
                    events.trusted(d);continue;
                }
                if(d.getPort()!=PORT)continue;
                String[] x=parse(buf,d.getLength());
                if(x==null)continue;
                String ip=a.getHostAddress();
                Peer old=peers.get(ip),p=new Peer(ip,x[3],x[2],x[1]);if(old==null&&peers.size()>=32)continue;
                p.ios=x[4].equals("Hios");
                p.direct=x[4].equals("H4")||(old!=null&&old.direct&&p.beacon.equals(old.beacon)&&!x[4].startsWith("H"));
                p.receipts=p.direct||x[4].equals("H3")||(old!=null&&old.receipts&&p.beacon.equals(old.beacon)&&!x[4].equals("H"));
                peers.put(ip,p);
                if(old==null||!p.beacon.equals(old.beacon)||!p.name.equals(old.name)||!p.kind.equals(old.kind)||old.direct!=p.direct||old.ios!=p.ios){
                    events.changed();try{emit(a,hello());}catch(Exception ignored){}
                }
                String act=x[4];
                if(act.equals("A")){acknowledge("R:"+ip,null);continue;}
                if(act.matches("A:[a-f0-9]{32}")){
                    acknowledge("R:"+ip,act.substring(2));
                    acknowledge("O:"+ip,act.substring(2));
                    continue;
                }
                if(!act.matches("(?:R|[a-f0-9]{32})(?::[a-f0-9]{32})?"))continue;
                int sep=act.indexOf(':');
                String ack=sep<0?"A":"A"+act.substring(sep);
                dispatch(p,act,()->receipt(a,ack));
            }
        }catch(Exception failure){
            if(!stopped)try{Thread.sleep(750);}catch(InterruptedException interrupted){return;}
        }finally{socket=null;}
    }
    private String[] parse(byte[] buf,int len){
        String[] x=new String(buf,0,len,StandardCharsets.UTF_8).split("[|]",-1);
        if(x.length!=5||!x[0].equals("PL22")||pointsTo(x[1],id)||!x[1].matches("[a-f0-9]{32}")||!x[2].matches("pc|phone|tablet")||x[3].isEmpty()||x[3].length()>64||x[3].matches(".*[\\p{C}<>].*"))return null;
        return x;
    }
    private void dispatch(Peer p,String act,Runnable ack){
        int sep=act.indexOf(':');
        String key=sep<0?act:act.substring(0,sep);
        String k=p.ip+"|"+p.beacon+"|"+act;
        long nowNs=System.nanoTime();
        recent.values().removeIf(t->nowNs-t>30000000000L);
        if(recent.containsKey(k)){ack.run();return;}
        if(recent.size()>=64||stopped)return;
        events.invite(p,key,()->{
            if(!key.equals("R"))cancelRequest(p.ip);
            recent.put(k,System.nanoTime());
            ack.run();
        });
    }
    static String guess(String n){String s=n.toLowerCase(Locale.ROOT);return s.matches(".*(pad|tab|планшет).*")?"tablet":s.matches(".*(desktop|laptop|windows|компьютер|ноутбук|пк).*")?"pc":"phone";}
}
