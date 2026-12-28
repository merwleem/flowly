package ru.pereliv.flow;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

class AppleCheck {
    public static void main(String[] args)throws Exception{
        if(args.length>0&&args[0].equals("service")){
            try{AppleUsb.device();System.out.println("Apple Mobile Device: one USB device");}
            catch(AppleUsb.Waiting e){System.out.println("Apple Mobile Device: ListDevices OK, no USB device");}
            return;
        }
        test(false,2);
        test(false,1);
        test(true,2);
        test(true,1);
        var feedback=new Link.VideoWindow(2);
        for(int i=0;i<1000;i++){
            if(!feedback.reserve(0)||!feedback.reserve(0)||feedback.reserve(0))throw new AssertionError();
            feedback.received();feedback.received();
        }
        try{feedback.received();throw new AssertionError();}catch(IOException expected){}
        System.out.println("2000 iOS frames: two in flight, unexpected credit rejected");
    }
    static void test(boolean pcCode,int role)throws Exception{
        try(ServerSocket listener=new ServerSocket(27015,2,InetAddress.getByName("127.0.0.1"))){
            var client=CompletableFuture.supplyAsync(()->{
                try{return AppleUsb.open(pcCode);}catch(Exception e){throw new CompletionException(e);}
            });
            listener.setSoTimeout(5000);
            for(int i=0;i<2;i++)try(Socket s=listener.accept()){
                s.setSoTimeout(4000);
                var in=new DataInputStream(s.getInputStream());
                int n=Integer.reverseBytes(in.readInt());
                if(n<17||n>2048)throw new AssertionError();
                in.skipNBytes(12);
                String body=new String(in.readNBytes(n-16),StandardCharsets.UTF_8);
                if(i==0&&!body.contains("ListDevices"))throw new AssertionError();
                int port=pcCode?42783:42782;
                if(i==1&&(!body.contains("Connect")||!body.contains("<integer>42</integer>")||
                    !body.contains("<integer>"+((port&255)*256+port/256)+"</integer>")))throw new AssertionError();
                String result=i==0?"<key>DeviceList</key><array><dict><key>DeviceID</key><integer>41</integer>"
                    +"<key>Properties</key><dict><key>ConnectionType</key><string>Network</string></dict></dict>"
                    +"<dict><key>DeviceID</key><integer>42</integer>"
                    +"<key>Properties</key><dict><key>ConnectionType</key><string>USB</string></dict></dict></array>":
                    "<key>Number</key><integer>0</integer>";
                byte[] xml=("<?xml version=\"1.0\"?><!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">"
                    +"<plist version=\"1.0\"><dict>"+result+"</dict></plist>").getBytes(StandardCharsets.UTF_8);
                s.getOutputStream().write(ByteBuffer.allocate(xml.length+16).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(xml.length+16).putInt(1).putInt(8).putInt(1).put(xml).array());
                if(i==1)s.getOutputStream().write(new byte[]{70,85,83,49,(byte)role});
            }
            var peer=client.get(5,TimeUnit.SECONDS);
            peer.socket().close();
            if(peer.host()!=(role==2))throw new AssertionError();
            System.out.println("Apple usbmux: "+(pcCode?"PC":"iOS")+" code, iOS "+(role==1?"sending":"viewing")+" OK");
        }
    }
}
