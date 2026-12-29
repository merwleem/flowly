package ru.pereliv.flow;

import java.net.*;
import java.util.concurrent.*;
import ru.merwleem.flowly.KeyboardClient;

public final class KeyboardCheck {
    public static void main(String[] args)throws Exception{
        for(String bad:new String[]{"","\0","a\nb","\t","\u007f","\ud800","\udc00","x".repeat(1025)})
            if(DesktopKeyboard.valid(bad))throw new AssertionError();
        if(!DesktopKeyboard.valid("Я".repeat(1024)))throw new AssertionError();
        String password=Near.token();
        var identity=Net.identity();
        for(int i=0;i<8;i++){
            boolean cable=(i&1)!=0,tablet=(i&2)!=0,enabled=(i&4)!=0;
            try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
                server.setSoTimeout(6000);
                var remote=CompletableFuture.runAsync(()->{
                    try{KeyboardClient.run(server.getLocalPort(),password,cable,tablet,enabled);}
                    catch(Exception ex){throw new CompletionException(ex);}
                });
                try(Socket socket=server.accept(); Link link=new Link(socket,identity,password)){
                    link.tls.setSoTimeout(6000);
                    if(!"Android".equals(link.names("\u200bWindows",cable,enabled))||link.keyboard!=enabled||
                            !link.controlsSupported||!link.inkV2||(link.usb!=null)!=cable)throw new AssertionError();
                    if(link.in.readUnsignedByte()!=Link.PING)throw new AssertionError("Rejected text on wire");
                    if(enabled){
                        link.control(42);
                        if(link.in.readUnsignedByte()!=Link.TEXT||link.in.readLong()!=42)throw new AssertionError();
                        String text=link.in.readUTF();
                        if(!"Привет 🌙".equals(text)||!DesktopKeyboard.valid(text))throw new AssertionError();
                        link.signal(Link.NO_EDITOR);
                        link.control(0);
                    }
                    remote.get(8,TimeUnit.SECONDS);
                }
            }
        }
        System.out.println("Keyboard: Wi-Fi/USB, phone/tablet, feature on/off, Unicode, limits, feedback and revoke OK");
    }
}
