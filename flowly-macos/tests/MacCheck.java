package ru.pereliv.flow;

import java.awt.Dimension;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;

/** Transport, storage and update selection tests runnable without macOS permissions. */
public class MacCheck {
    private static void require(boolean value){if(!value)throw new AssertionError();}
    private static void service(SocketChannel endpoint,boolean first,boolean pcCode,int role)throws Exception{
        var in=new DataInputStream(Channels.newInputStream(endpoint));
        int n=Integer.reverseBytes(in.readInt());
        require(n>16&&n<=2048);
        require(Integer.reverseBytes(in.readInt())==1&&Integer.reverseBytes(in.readInt())==8&&Integer.reverseBytes(in.readInt())==1);
        String request=new String(in.readNBytes(n-16),StandardCharsets.UTF_8);
        int port=pcCode?42783:42782;
        if(first)require(request.contains("ListDevices"));
        else require(request.contains("Connect")&&request.contains("<integer>47</integer>")&&
            request.contains("<integer>"+((port&255)*256+port/256)+"</integer>"));
        String fields=first?"<key>DeviceList</key><array><dict><key>DeviceID</key><integer>46</integer>"
                +"<key>Properties</key><dict><key>ConnectionType</key><string>Network</string></dict></dict>"
                +"<dict><key>DeviceID</key><integer>47</integer><key>Properties</key><dict><key>ConnectionType</key>"
                +"<string>USB</string></dict></dict></array>":"<key>Number</key><integer>0</integer>";
        byte[] xml=("<?xml version=\"1.0\"?><plist version=\"1.0\"><dict>"+fields+"</dict></plist>").getBytes(StandardCharsets.UTF_8);
        var out=new DataOutputStream(Channels.newOutputStream(endpoint));
        out.write(ByteBuffer.allocate(xml.length+16).order(ByteOrder.LITTLE_ENDIAN).putInt(xml.length+16)
                  .putInt(1).putInt(8).putInt(1).put(xml).array());
        if(!first){
            out.writeInt(0x46555331);out.writeByte(role);
            byte[] data=in.readNBytes(131072);
            require(data.length==131072);
            out.write(data);
        }
    }

    static void usb(boolean pcCode,int role)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("/tmp"),"flowly-");
        Path path=dir.resolve("mux");
        try(var listener=ServerSocketChannel.open(StandardProtocolFamily.UNIX)){
            listener.bind(UnixDomainSocketAddress.of(path));
            var simulated=CompletableFuture.runAsync(()->{
                try{
                    for(int i=0;i<2;i++)try(var c=listener.accept()){service(c,i==0,pcCode,role);}
                }catch(Exception e){throw new CompletionException(e);}
            });
            UsbBridge.Peer peer=AppleUsb.open(pcCode,()->MacMux.connect(path));
            require(peer.host()==(role==2));
            try(var client=peer.socket()){
                require(client.getInetAddress().isLoopbackAddress());
                byte[] original=new byte[131072];new Random(2181).nextBytes(original);
                client.getOutputStream().write(original);
                require(Arrays.equals(client.getInputStream().readNBytes(original.length),original));
                require(client.getInputStream().read()==-1);
            }
            simulated.get(5,TimeUnit.SECONDS);
        }finally{Files.deleteIfExists(path);Files.deleteIfExists(dir);}
    }
    static String item(String version,String suffix,boolean prerelease){
        return "{\"tag_name\":\"v"+version+"\",\"prerelease\":"+prerelease+",\"assets\":[{\"name\":\"flowly-"+
            version+suffix+"\",\"digest\":\"sha256:"+"a".repeat(64)+"\",\"browser_download_url\":\"https://github.com\"}]}";
    }
    static void updates()throws Exception{
        String arm="-macOS-arm64.zip",intel="-macOS-x86_64.zip";
        String list="["+item("2.19.1",arm,false)+","+item("2.19.2",intel,false)+","+item("3.1",arm,true)+","+
            item("3.2","-Windows-x64-Setup.exe",false)+","+item("3.5","-stable.apk",false)+"]";
        require(Release.parse(list,arm,DesktopOS.VERSION).filename.equals("flowly-2.19.1"+arm));
        require(Release.parse(list,intel,DesktopOS.VERSION).filename.equals("flowly-2.19.2"+intel));
        require(Release.parse(list,intel,"2.19.2")==null);
        require(Release.parse(item("2.18.1",arm,false),arm,DesktopOS.VERSION)==null);
        require(Release.parse(list,true).version.equals("3.2"));
        require(Release.parse(list,false).version.equals("3.5"));
    }
    static void pair()throws Exception{
        var key=KeyGenerator.getInstance("AES");key.init(256);
        var master=key.generateKey();
        byte[] plain=new byte[96];new Random(2181).nextBytes(plain);
        byte[] sealed=DesktopOS.seal(master,plain);
        require(Arrays.equals(plain,DesktopOS.open(master,sealed)));
        require(!Arrays.equals(sealed,DesktopOS.seal(master,plain)));
        sealed[32]^=1;
        try{DesktopOS.open(master,sealed);throw new AssertionError();}catch(AEADBadTagException expected){}
    }
    static void dimensions(){
        require(DisplayTarget.dimensions(1920,1080,1280).equals(new Dimension(1280,720)));
        require(DisplayTarget.dimensions(2048,1536,1920).equals(new Dimension(1920,1440)));
        for(int w:new int[]{0,32,750,1334,2048,32768})for(int h:new int[]{0,1,32,750,2048}){
            Dimension d=DisplayTarget.dimensions(w,h,1920);
            require(d.width<=1920&&d.height>=400&&d.height<=d.width&&d.width%2==0&&d.height%2==0);
        }
    }
    public static void main(String[] args)throws Exception{
        for(boolean pc:new boolean[]{false,true})for(int mode=1;mode<=2;mode++)usb(pc,mode);
        System.out.println("AF_UNIX usbmux: USB-only, both directions, both PIN origins, duplex and EOF OK");
        pair();updates();dimensions();
        System.out.println("Pair file round trip, update architecture and virtual display sizing OK");
    }
}
