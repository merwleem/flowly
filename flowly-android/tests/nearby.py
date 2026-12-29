"""Simulate two Android devices with independent loopback addresses on a JVM."""
from pathlib import Path
import tempfile
import subprocess

source = (Path(__file__).resolve().parents[1] / 'src/flowly/Near.java').read_text()
# Only replace binding, LAN scope and broadcast destinations in the test copies.
with tempfile.TemporaryDirectory() as tmp:
    files = []
    for i, kind in [(1, 'phone'), (2, 'tablet')]:
        address = f'InetAddress.getByName("127.0.0.{i}")'
        other = f'127.0.0.{3 - i}'
        package = Path(tmp) / kind
        package.mkdir()
        code = (source.replace('ru.merwleem.flowly', kind)
                .replace('new DatagramSocket(PORT)', f'new DatagramSocket(PORT,{address})')
                .replace('listener.bind(new InetSocketAddress(PORT)', f'listener.bind(new InetSocketAddress({address},PORT)')
                .replace('c.connect(new InetSocketAddress(addr,PORT)', f'c.bind(new InetSocketAddress({address},0)); c.connect(new InetSocketAddress(addr,PORT)')
                .replace('a.isSiteLocalAddress()||a.isLinkLocalAddress()', 'a.isLoopbackAddress()')
                .replace('try{broadcast();}', 'try{emit(InetAddress.getByName("'+other+'"),hello());}')
                .replace('byte[] b=packet(action);', 'if(!action.startsWith("H") && Endpoint.dropUDP)return; byte[] b=packet(action);')
                .replace('c.setSoTimeout(1500);', 'if(Endpoint.dropTCP)return; c.setSoTimeout(1500);'))
        (package/'Near.java').write_text(code)
        (package/'Endpoint.java').write_text('package '+kind+';\n'+'''
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.net.*;
public class Endpoint implements Near.Events, AutoCloseable {
    static volatile boolean dropUDP=true,dropTCP;
    public volatile boolean busy;
    public AtomicInteger requests=new AtomicInteger(), offers=new AtomicInteger(),
        shown=new AtomicInteger(), failed=new AtomicInteger(), signatures=new AtomicInteger();
    String ip="OTHER";
    Near near=new Near(Near.token(),"NAME <3>| 🐾","NAME",this);
    public String peerName(){Near.Peer p=near.peers.get(ip);return p==null?"":p.name;}
    public static void nameCases(){
        if(!Near.cleanName("Телефон 🐾").equals("Телефон 🐾") ||
            !Near.cleanName("a<b>c|d").equals("a b c d") ||
            !Near.cleanName("<|>").isEmpty() ||
            !Near.cleanName("a\\u0000\\u2028b").equals("ab") ||
            !Near.cleanName("a".repeat(31)+"🐾").equals("a".repeat(31)))throw new AssertionError("name validation");
    }
    public boolean ready(){Near.Peer p=near.peers.get(ip);return p!=null&&p.direct;}
    public void close(){near.close();}
    public void changed(){}
    public void invite(Near.Peer p,String key,Runnable ack){
        if(busy||!p.ip.equals(ip))return;
        if(key.equals("R"))requests.incrementAndGet();else offers.incrementAndGet();
        ack.run();
    }
    public void signed(DatagramPacket d,CompletableFuture<byte[]> reply){
        if(d.getLength()==60&&d.getPort()==44001){
            signatures.incrementAndGet();reply.complete(d.getData());
        }
    }
    public void roundtrip()throws Exception{
        byte[] data=new byte[60];new java.util.Random().nextBytes(data);
        if(!java.util.Arrays.equals(data,Near.exchange(near.peers.get(ip),44001,data,60)))throw new AssertionError();
    }
    public void ask(){near.request(ip,shown::incrementAndGet,failed::incrementAndGet);}
    public void offer(){near.offer(ip,Near.token(),()->true,shown::incrementAndGet,failed::incrementAndGet);}
    public void fallback(){dropUDP=false;dropTCP=true;}
    public void cancel(){near.cancelRequest(ip);}
}
'''.replace('OTHER',other).replace('NAME',kind))
        files.extend(package.glob('*.java'))
    main=Path(tmp)/'Check.java'
    main.write_text('''
import java.util.function.BooleanSupplier;
class Check {
    static void await(BooleanSupplier b) throws Exception {
        for(int i=0;i<500;i++){if(b.getAsBoolean())return;Thread.sleep(24);}
        throw new AssertionError("timeout");
    }
    public static void main(String[] args)throws Exception{
        try(var a=new phone.Endpoint();var b=new tablet.Endpoint()){
            await(()->a.ready()&&b.ready());
            phone.Endpoint.nameCases();tablet.Endpoint.nameCases();
            if(!a.peerName().equals("tablet  3   🐾")||!b.peerName().equals("phone  3   🐾"))
                throw new AssertionError("device name discovery");
            System.out.println("Alias punctuation and Unicode, empty names, control chars and surrogate boundary OK");
            a.ask();await(()->b.requests.get()==1&&a.shown.get()==1);
            b.offer();await(()->a.offers.get()==1&&b.shown.get()==1);
            b.ask();await(()->a.requests.get()==1&&b.shown.get()==2);
            a.offer();await(()->b.offers.get()==1&&a.shown.get()==2);
            a.roundtrip();b.roundtrip();
            System.out.println("TCP both ways without UDP unicast, 60-byte challenge transport OK");
            b.busy=true;a.ask();Thread.sleep(1300);
            if(a.shown.get()!=2)throw new AssertionError("false receipt");
            b.busy=false;await(()->b.requests.get()==2&&a.shown.get()==3);
            System.out.println("Retry after busy UI, no early acknowledgement OK");
            a.fallback();b.fallback();
            a.offer();await(()->b.offers.get()==2&&a.shown.get()==4);
            b.ask();await(()->a.requests.get()==2&&b.shown.get()==3);
            b.busy=true;a.ask();a.cancel();Thread.sleep(600);
            a.ask();await(()->a.failed.get()==1);
            if(a.shown.get()!=4||b.shown.get()!=3||b.failed.get()!=0||b.requests.get()!=2)
                throw new AssertionError("unexpected delivery or duplicate");
            System.out.println("UDP fallback, cancellation and undelivered timeout OK");
        }
    }
}
''')
    subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',tmp,*files,main],check=True)
    subprocess.run(['java','-cp',tmp,'Check'],check=True,timeout=50)
