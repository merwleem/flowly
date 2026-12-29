package ru.pereliv.flow;

import java.net.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import ru.merwleem.flowly.TrustedTablet;

public final class TrustedCheck {
    static void expect(int actual,int expected){if(actual!=expected)throw new AssertionError(actual+" != "+expected);}
    public static void main(String[] args)throws Exception{
        String pc=Near.token(),tablet=Near.token();
        byte[] key=new byte[32];Net.rng.nextBytes(key);
        Net.Device d=new Net.Device("Tablet","",key,Path.of("test.pair"),tablet,"tablet");
        for(int mode:new int[]{Link.MIRROR,Link.EXTEND}){
            String password=d.secret(Net.challenge(false));
            try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
                var identity=Net.identity();
                server.setSoTimeout(6000);
                var remote=CompletableFuture.runAsync(()->{
                    try{TrustedTablet.request(server.getLocalPort(),password,d.encoded(),pc,tablet,mode);}
                    catch(Exception ex){throw new CompletionException(ex);}
                });
                try(Socket socket=server.accept(); Link link=new Link(socket,identity,password)){
                    link.names("\u200bWindows",false,true);
                    if(link.keyboard)throw new AssertionError("Unexpected keyboard on older viewer");
                    link.screenKey(true,pc,Map.of(d.encoded(),tablet),d.encoded());
                    expect(link.in.readUnsignedByte(),Link.WAIT);link.signal(Link.WAIT);
                    expect(link.in.readUnsignedByte(),mode);
                    expect(link.in.readInt(),1600);expect(link.in.readInt(),1000);link.in.readBoolean();
                    var saved=List.of(d);
                    expect(Flow.trustedPermission(d,link,saved),2);
                    expect(Flow.trustedPermission(null,link,saved),0);
                    expect(Flow.trustedPermission(d,link,List.of()),0);
                    Net.Device replaced=new Net.Device(d.name(),d.ip(),new byte[32],d.file(),tablet,d.kind());
                    expect(Flow.trustedPermission(d,link,List.of(replaced)),0);
                    link.controlsSupported=false;expect(Flow.trustedPermission(d,link,saved),1);
                    link.controlsSupported=true;
                    link.matches.clear();expect(Flow.trustedPermission(d,link,saved),0);
                    link.control(42);link.control(0);
                }
                remote.get(8,TimeUnit.SECONDS);
            }
        }
        System.out.println("Android / Windows: both modes, saved keys, revoked and replaced pairs, grant and revoke OK");
    }
}
