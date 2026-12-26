package ru.pereliv.flow;

import java.io.*;
import java.util.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

// Android emulator only. The production selector is -d (physical USB), the test uses -e.
public class AdbCheck {
    public static void main(String[] args)throws Exception{
        int wanted=Integer.parseInt(args[0]);
        if(wanted==-1){
            Path exe=UsbBridge.bundled();
            if(exe==null||!exe.equals(UsbBridge.find("missing")))throw new AssertionError("Missing embedded ADB");
            String version=UsbBridge.run(exe,"version");
            System.out.println("Embedded ADB started: "+version);return;
        }
        String code=System.getenv("FLOWLY_PIN");
        if(code==null){
            code=UsbBridge.probe(Path.of(args[1]),"-e");
            if(wanted==0){
                if(!code.isEmpty())throw new AssertionError("Ticket issued before Connect");
                System.out.println("Android detected ADB without granting a session");return;
            }
            if(code.isEmpty())throw new AssertionError("Missing cable ticket");
            System.out.println("Received one-time USB ticket");
        }else System.out.println("Checking manual fallback");
        var peer=UsbBridge.forward(Path.of(args[1]),"-e");
        boolean host=peer.host();
        if(host!=(wanted!=1))throw new AssertionError("Unexpected USB role");
        try(var socket=peer.socket();var link=new Link(socket,host?Net.identity():null,code)){
            link.names("\u200bWindowsTest");
            link.screenKey(host,"33333333333333333333333333333333",Map.of(),"");
            link.tls.setSoTimeout(15000);
            if(!host){
                if(link.in.readUnsignedByte()!=Link.WAIT)throw new AssertionError("Android did not wait for consent");
                System.out.println("Android sender connected over ADB, waiting for consent");return;
            }
            link.signal(Link.WAIT);
            int mode=link.in.readUnsignedByte();
            if(mode!=(wanted==2?Link.MIRROR:Link.EXTEND))throw new AssertionError("Wrong screen mode "+mode);
            int w=link.in.readInt(),h=link.in.readInt();link.in.readBoolean();
            System.out.println("ADB desktop mode "+mode+" requested "+w+"x"+h);
            int height=wanted==2?360:480;
            link.desktopStart(640,height);
            var im=new BufferedImage(640,height,BufferedImage.TYPE_INT_RGB);
            var g=im.createGraphics();g.setColor(java.awt.Color.MAGENTA);g.fillRect(0,0,640,height);g.dispose();
            var bytes=new ByteArrayOutputStream();ImageIO.write(im,"jpg",bytes);
            // TLS available() only reports already decrypted bytes. Read the actual feedback stream.
            byte[] jpg=bytes.toByteArray();
            Thread frames=new Thread(()->{
                try{
                    for(int i=0;i<100;i++){link.still(jpg);Thread.sleep(100);}
                }catch(IOException|InterruptedException ignored){}
            });
            frames.setDaemon(true);frames.start();
            long until=System.nanoTime()+12000000000L;
            try{
                while(System.nanoTime()<until){
                    int t=link.in.readUnsignedByte();
                    if(t==Link.PAINTED){System.out.println("Android painted the USB frame");return;}
                    if(t==Link.PING)link.signal(Link.PING);
                    else System.out.println("Android feedback "+t);
                }
            }finally{frames.interrupt();}
            throw new AssertionError("No visible frame");
        }
    }
}
