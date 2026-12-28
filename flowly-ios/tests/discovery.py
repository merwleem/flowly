"""Use two real UDP sockets on different loopback IPs. Never contact actual clients."""
import subprocess, tempfile
from pathlib import Path
for platform in ("windows","android"):
    with tempfile.TemporaryDirectory() as d:
        root=Path(d)
        src=(Path(__file__).resolve().parents[2]/f"flowly-{platform}/src/flowly/Near.java").read_text()
        src=src.replace(src.splitlines()[0],"package test;")
        src=src.replace("new DatagramSocket(PORT)",'new DatagramSocket(PORT,InetAddress.getByName("127.0.0.1"))')
        src=src.replace("new InetSocketAddress(PORT)",'new InetSocketAddress("127.0.0.1",PORT)')
        src=src.replace("a.isSiteLocalAddress()||a.isLinkLocalAddress()","a.isLoopbackAddress()")
        src=src.replace("try{broadcast();}","try{}")
        src=src.replace("42796","42896")
        (root/"Near.java").write_text(src)
        (root/"Check.java").write_text('''package test;
import java.net.*;
import java.util.concurrent.*;
public class Check {
    public static void main(String[] args)throws Exception{
        var latch=new CountDownLatch(1);
        Near.Events events=new Near.Events(){
            public void changed(){latch.countDown();}
            public void invite(Near.Peer p,String key,Runnable ack){throw new AssertionError();}
        };
        try(var sock=new DatagramSocket(42896,InetAddress.getByName("127.0.0.2"));
            var near=new Near(Near.token(),"Ноутбук","pc",events)){
            byte[] data="PL22|0123456789abcdef0123456789abcdef|phone|iPhone Иры|Hios".getBytes("UTF-8");
            for(int i=0;i<20&&latch.getCount()!=0;i++){
                sock.send(new DatagramPacket(data,data.length,InetAddress.getByName("127.0.0.1"),42896));
                latch.await(100,TimeUnit.MILLISECONDS);
            }
            Near.Peer p=near.peers.get("127.0.0.2");
            if(p==null||!p.ios||p.receipts||!p.name.equals("iPhone Иры"))throw new AssertionError();
        }
    }
}''')
        subprocess.run(["javac","-d",d,root/"Near.java",root/"Check.java"],check=True)
        subprocess.run(["java","-cp",d,"test.Check"],check=True,timeout=10)
        print(platform,"iOS discovery OK")
