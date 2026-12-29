package ru.pereliv.flow;
import java.net.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.io.*;

class Peer {
    public static void main(String[] args)throws Exception{
        String mode=args[0];
        boolean reverse=mode.startsWith("reverse"),usb=reverse||mode.startsWith("usb");
        boolean pad=mode.equals("ipad")||mode.equals("reversePad");
        boolean modern=mode.equals("arm64")||mode.equals("reverse64");
        int width=pad||modern?(usb&&modern?1280:960):1334;
        int height=pad||modern?(usb&&modern?960:720):750;
        boolean host=!mode.equals("send")&&!mode.endsWith("Send");
        boolean fast=args[3].equals("windows")&&!mode.equals("android");
        Link.Identity id=null;
        if(host){
            var ks=KeyStore.getInstance("PKCS12");
            try(var f=new FileInputStream(args[1])){ks.load(f,args[2].toCharArray());}
            id=new Link.Identity((PrivateKey)ks.getKey("test",args[2].toCharArray()),(X509Certificate)ks.getCertificate("test"));
        }
        try(var listener=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
            Process proc=new ProcessBuilder("build/session",mode,""+listener.getLocalPort(),fast?"1":"0").inheritIO().start();
            listener.setSoTimeout(5000);
            Socket socket;
            if(usb){
                try(var ready=listener.accept()){
                    if(ready.getInputStream().read()!=1)throw new AssertionError();
                }
                socket=new Socket("127.0.0.1",reverse?42783:42782);
                var preface=new DataInputStream(socket.getInputStream());
                if(preface.readInt()!=0x46555331||preface.readUnsignedByte()!=(host?2:1))throw new AssertionError();
            }else socket=listener.accept();
            try(socket;var ch=new Link(socket,id,"012345")){
                if(args[0].equals("wrong"))throw new AssertionError();
                ch.names((args[0].equals("android")?"\u200d":"\u200b")+"Тест",usb);
                if(!mode.equals("android")&&(fast||usb&&host)!=(ch.usb!=null))throw new AssertionError("feedback");
                if(!ch.adaptive||!ch.peerType.equals(pad||modern?"tablet":"phone"))throw new AssertionError();
                ch.screenKey(host,"0123456789abcdef0123456789abcdef",java.util.Map.of(),"");
                if(host){
                    ch.signal(Link.WAIT);
                    if(!args[0].equals("android")&&(ch.in.read()!= (pad||modern||args[0].equals("extend")||reverse?14:13)
                        ||ch.in.readInt()!=width||ch.in.readInt()!=height||ch.in.readBoolean()!=pad))throw new AssertionError();
                    if(fast&&pad){
                        // No CONTROL grant in view-only mode.
                        ch.desktopStart(960,720);
                        var image=new java.awt.image.BufferedImage(960,720,java.awt.image.BufferedImage.TYPE_INT_RGB);
                        for(int i=0;i<4;i++){
                            image.setRGB(10+i,10,0xffffff);
                            var buf=new ByteArrayOutputStream();
                            if(!javax.imageio.ImageIO.write(image,"jpg",buf)||!ch.readyVideo(100))throw new AssertionError();
                            ch.still(buf.toByteArray());
                            if(ch.in.read()!=Link.USB_RECEIVED||ch.in.read()!=17)throw new AssertionError();
                            ch.usb.received();
                        }
                    }else if(fast){
                        long grant=0x1234_5678_89ab_cdefL;
                        ch.control(grant);
                        for(int kind=24;kind<=31;kind++){
                            if(ch.in.read()!=Link.GESTURE)throw new AssertionError();
                            Touch touch=Touch.read(ch.in);
                            if(touch.grant!=grant||touch.kind!=kind||touch.xy[0]!=0||touch.xy[1]!=1||
                                touch.duration!=(kind<30?16:3))throw new AssertionError("cursor");
                        }
                        if(!ch.readyVideo(1))throw new AssertionError();
                        ch.still(new byte[]{1,2,3});
                        if(ch.in.read()!=Link.USB_RECEIVED)throw new AssertionError();
                        ch.usb.received();
                    }
                }else if(ch.in.read()!=Link.WAIT)throw new AssertionError();
                if(!host&&fast){
                    if(ch.in.read()!=Link.FRAME||ch.in.readInt()!=3||ch.in.readLong()!=1||ch.in.readInt()!=1||
                       !java.util.Arrays.equals(ch.in.readNBytes(3),new byte[]{1,2,3}))throw new AssertionError();
                    ch.receivedVideo();
                }
                if(ch.in.read()!=Link.PING)throw new AssertionError();
            }catch(Exception e){if(!args[0].equals("wrong"))throw e;}
            if(proc.waitFor()!=0)throw new AssertionError();
            System.out.println(args[3]+": "+mode+" OK");
        }
    }
}
