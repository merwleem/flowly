"""Run the desktop and Android discovery implementations on isolated Linux loopback addresses."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
with tempfile.TemporaryDirectory() as work:
    sources = []
    for index, (package, platform, kind, name) in enumerate([
            ('mac', 'windows', 'pc', 'MacBook Иры'),
            ('windows', 'windows', 'pc', 'ПК'),
            ('android', 'android', 'tablet', 'Планшет')], start=1):
        src = (root/f'flowly-{platform}/src/flowly/Near.java').read_text()
        address = f'InetAddress.getByName("127.0.0.{index}")'
        src = (src.replace(src.splitlines()[0], f'package {package};')
               .replace('new DatagramSocket(PORT)', f'new DatagramSocket(PORT,{address})')
               .replace('new InetSocketAddress(PORT)', f'new InetSocketAddress({address},PORT)')
               .replace('a.isSiteLocalAddress()||a.isLinkLocalAddress()', 'a.isLoopbackAddress()')
               .replace('try{broadcast();}', 'try{}'))
        assert 'try{broadcast();}' not in src and 'new DatagramSocket(PORT)' not in src
        folder = Path(work)/package
        folder.mkdir()
        (folder/'Near.java').write_text(src)
        (folder/'Client.java').write_text(f'package {package};\n'+'''
import java.net.*;
import java.util.concurrent.atomic.*;
public class Client implements Near.Events, AutoCloseable {
    public final Near near=new Near(Near.token(),"NAME","KIND",this);
    public final AtomicInteger invitations=new AtomicInteger();
    public void changed(){}
    public void invite(Near.Peer p,String key,Runnable ack){
        if(!key.equals("R")&&!key.matches("[0-9a-f]{32}"))throw new AssertionError();
        invitations.incrementAndGet();ack.run();
    }
    public void announce(String address)throws Exception{
        if(near.socket!=null)near.emit(InetAddress.getByName(address),"HELLO");
    }
    public boolean sees(String ip,String label,String kind,boolean ios){
        var p=near.peers.get(ip);
        return p!=null&&p.name.equals(label)&&p.kind.equals(kind)&&p.ios==ios&&p.receipts!=ios;
    }
    public void ask(String address){near.request(address,ARGS()->{throw new AssertionError();});}
    public boolean pending(){return !near.waiting.isEmpty();}
    public void close(){near.close();}
}
'''.replace('NAME',name).replace('KIND',kind).replace('HELLO','H4' if platform=='android' else 'H3')
           .replace('ARGS','()->{},' if platform=='android' else ''))
        sources.extend(folder.glob('*.java'))
    test = Path(work)/'Run.java'
    test.write_text('''
import java.net.*;
import java.nio.charset.StandardCharsets;
class Run {
    static final String MAC="127.0.0.1",WIN="127.0.0.2",TAB="127.0.0.3",IOS="127.0.0.4";
    public static void main(String[] args)throws Exception{
        try(var m=new mac.Client();var w=new windows.Client();var a=new android.Client();
            var phone=new DatagramSocket(42796,InetAddress.getByName(IOS))){
            var packet="PL22|1234567890abcdef1234567890abcdef|phone|iPhone 6|Hios".getBytes(StandardCharsets.UTF_8);
            for(int i=0;;i++){
                if(i==80)throw new AssertionError("Discovery");
                m.announce(WIN);m.announce(TAB);w.announce(MAC);a.announce(MAC);
                phone.send(new DatagramPacket(packet,packet.length,InetAddress.getByName(MAC),42796));
                if(w.sees(MAC,"MacBook Иры","pc",false)&&a.sees(MAC,"MacBook Иры","pc",false)
                  &&m.sees(WIN,"ПК","pc",false)&&m.sees(TAB,"Планшет","tablet",false)
                  &&m.sees(IOS,"iPhone 6","phone",true))break;
                Thread.sleep(25);
            }
            phone.setSoTimeout(2000);
            var reply=new DatagramPacket(new byte[384],384);phone.receive(reply);
            // The desktop advertises H4 when its TCP listener is available, otherwise H3.
            if(!new String(reply.getData(),0,reply.getLength(),StandardCharsets.UTF_8)
                .matches("PL22[|][0-9a-f]{32}[|]pc[|]MacBook Иры[|]H[34]"))throw new AssertionError("iOS reply");
            a.ask(MAC);w.ask(MAC);m.ask(WIN);m.ask(TAB);
            for(int i=0;m.pending()||a.pending()||w.pending();i++){
                if(i==100)throw new AssertionError("Missing receipt");
                Thread.sleep(25);
            }
            if(m.invitations.get()!=2||w.invitations.get()!=1||a.invitations.get()!=1)
                throw new AssertionError("Missing or repeated invitation");
            System.out.println("Mac <-> Windows, Android, iOS beacon; UDP invitations and receipts OK");
        }
    }
}''')
    subprocess.run(['javac','-encoding','UTF-8','-d',work,*sources,test],check=True)
    subprocess.run(['java','-Djava.net.preferIPv4Stack=true','-cp',work,'Run'],check=True,timeout=12)
