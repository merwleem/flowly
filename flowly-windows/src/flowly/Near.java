package ru.pereliv.flow;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;

final class Near implements AutoCloseable {
    static final int PORT=42796;
    static final class Peer {
        final String ip,name,kind,beacon;
        long seen;
        boolean receipts,ios;
        Peer(String i,String n,String k,String b){beacon=b;ip=i;name=n;kind=k;seen=System.nanoTime();}
    }
    interface Events {
        void changed();
        void invite(Peer p,String token,Runnable shown);
        default void trusted(DatagramPacket d){}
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
    Near(String id,String name,String kind,Events e){this.id=id;this.name=name.replaceAll("[|\\p{C}]"," ").trim();this.kind=kind;events=e;run(this::listen);}
    public void close(){stopped=true;DatagramSocket s=socket;if(s!=null)s.close();}
    final Map<String,String> waiting=new ConcurrentHashMap<>();
    void request(String ip,Runnable timeout){
        deliver(ip,"R",()->true,timeout);
    }
    void offer(String ip,String key,java.util.function.BooleanSupplier active,Runnable timeout){
        deliver(ip,key,active,timeout);
    }
    // A receipt confirms that the UI displayed the dialog, never consent to connect.
    private void deliver(String ip,String action,java.util.function.BooleanSupplier active,Runnable timeout){
        Peer peer=peers.get(ip);
        boolean modern=peer!=null&&peer.receipts;
        String ticket=token(),payload=modern?action+":"+ticket:action;
        boolean request=action.equals("R");
        String slot=(request?"R:":"O:")+ip;
        waiting.put(slot,ticket);
        run(()->{
            try{
                for(int i=0;i<12&&!stopped&&active.getAsBoolean()&&ticket.equals(waiting.get(slot));i++){
                    try{emit(InetAddress.getByName(ip),payload);}catch(Exception ignored){}
                    Thread.sleep(450);
                }
            }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
            if(waiting.remove(slot,ticket)&&!stopped&&active.getAsBoolean()&&(modern||request))timeout.run();
        });
    }
    void receipt(InetAddress dst,String reply){
        run(()->{try{if(!stopped)emit(dst,reply);}catch(Exception ignored){}});
    }
    void emit(InetAddress dst,String action)throws Exception{
        byte[] b=("PL22|"+hint(id,day())+"|"+kind+"|"+name+"|"+action).getBytes(StandardCharsets.UTF_8);
        socket.send(new DatagramPacket(b,b.length,dst,PORT));
    }
    void broadcast()throws Exception{
        Set<InetAddress> dst=new HashSet<>();dst.add(InetAddress.getByName("255.255.255.255"));
        for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))
            if(n.isUp()&&!n.isLoopback())for(InterfaceAddress a:n.getInterfaceAddresses())
                if(a.getBroadcast()!=null&&a.getAddress().isSiteLocalAddress())dst.add(a.getBroadcast());
        for(InetAddress a:dst)try{emit(a,"H3");}catch(Exception ignored){}
    }
    void listen(){
        long next=0;
        Map<String,Long> recent=new ConcurrentHashMap<>();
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
                if(!(a instanceof Inet4Address)||!(a.isSiteLocalAddress()||a.isLinkLocalAddress()))continue;
                if(d.getLength()==60&&buf[0]==0x50&&buf[1]==0x54){
                    events.trusted(d);continue;
                }
                if(d.getPort()!=PORT)continue;
                String[] x=new String(buf,0,d.getLength(),StandardCharsets.UTF_8).split("[|]",-1);
                if(x.length!=5||!x[0].equals("PL22")||pointsTo(x[1],id)||!x[1].matches("[a-f0-9]{32}")||!x[2].matches("pc|phone|tablet")||x[3].isEmpty()||x[3].length()>64||x[3].matches(".*[\\p{C}<>].*"))continue;
                String ip=a.getHostAddress();
                Peer old=peers.get(ip),p=new Peer(ip,x[3],x[2],x[1]);if(old==null&&peers.size()>=32)continue;
                p.ios=x[4].equals("Hios");
                p.receipts=x[4].equals("H3")||x[4].equals("H4")||(old!=null&&old.receipts&&p.beacon.equals(old.beacon)&&!x[4].equals("H"));
                peers.put(ip,p);
                if(old==null||!p.beacon.equals(old.beacon)||!p.name.equals(old.name)||!p.kind.equals(old.kind)){
                    events.changed();try{emit(a,"H3");}catch(Exception ignored){}
                }
                String act=x[4];
                if(act.equals("A")){waiting.remove("R:"+ip);continue;}
                if(act.matches("A:[a-f0-9]{32}")){
                    waiting.remove("R:"+ip,act.substring(2));
                    waiting.remove("O:"+ip,act.substring(2));
                    continue;
                }
                if(!act.matches("(?:R|[a-f0-9]{32})(?::[a-f0-9]{32})?"))continue;
                int sep=act.indexOf(':');
                String key=sep<0?act:act.substring(0,sep);
                if(!key.equals("R"))waiting.remove("R:"+ip);
                String ack=sep<0?"A":"A"+act.substring(sep);
                String k=ip+"|"+act;
                long nowNs=System.nanoTime();
                recent.values().removeIf(t->nowNs-t>6500000000L);
                if(recent.containsKey(k)){
                    try{emit(a,ack);}catch(Exception ignored){}
                    continue;
                }
                if(recent.size()>=64)continue;
                events.invite(p,key,()->{
                    recent.put(k,System.nanoTime());
                    receipt(a,ack);
                });
            }
        }catch(Exception failure){
            if(!stopped)try{Thread.sleep(750);}catch(InterruptedException interrupted){return;}
        }finally{socket=null;}
    }
    static String guess(String n){String s=n.toLowerCase(Locale.ROOT);return s.matches(".*(pad|tab|планшет).*")?"tablet":s.matches(".*(desktop|laptop|windows|компьютер|ноутбук|пк).*")?"pc":"phone";}
}
