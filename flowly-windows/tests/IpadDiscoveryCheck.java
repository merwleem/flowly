package ru.pereliv.flow;

import java.io.*;
import java.net.*;
import java.util.concurrent.TimeUnit;

// Use real UDP packets on loopback. Substitute a LAN address only inside
// this test socket, since production discovery ignores loopback senders.
class IpadDiscoveryCheck {
    static final class LanSocket extends DatagramSocket {
        final InetAddress lan=InetAddress.getByName("192.168.3.12");
        LanSocket()throws IOException{super(0,InetAddress.getByName("127.0.0.1"));}
        public void receive(DatagramPacket p)throws IOException{
            super.receive(p);
            if(!p.getAddress().isLoopbackAddress())throw new AssertionError();
            p.setAddress(lan);
        }
        public void send(DatagramPacket p)throws IOException{
            if(!p.getAddress().equals(lan))throw new AssertionError();
            p.setAddress(getLocalAddress());
            super.send(p);
        }
    }
    public static void main(String[] args)throws Exception{
        try(var sock=new LanSocket()){
            Thread.ofPlatform().daemon().start(()->Net.respond(sock));
            var probe=new ProcessBuilder(args[0],"127.0.0.1",Integer.toString(sock.getLocalPort())).inheritIO().start();
            if(!probe.waitFor(5,TimeUnit.SECONDS)||probe.exitValue()!=0)throw new AssertionError();
        }
    }
}
