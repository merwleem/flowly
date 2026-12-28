package ru.pereliv.flow;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Run in win/dist with the packaged JRE. All rendering is off screen. */
public final class IosCheck {
    static App app;
    static final String PC=DesktopOS.MAC?"Показать экран Mac":"Показать экран ПК",PHONE="Смотреть экран iPhone или iPad";
    static void layout(Container root){
        root.doLayout();
        for(Component child:root.getComponents())if(child instanceof Container c)layout(c);
    }
    static JButton find(Container parent,String text){
        for(Component child:parent.getComponents()){
            if(child instanceof JButton b&&text.equals(b.getText()))return b;
            if(child instanceof Container c){
                JButton found=find(c,text);
                if(found!=null)return found;
            }
        }
        return null;
    }
    static void verify(String name,String... buttons){
        app.cableTimer.stop();
        var pane=(App.MotionPane)app.body;
        pane.timer.stop();pane.p=1;
        for(int w:new int[]{832,1024}){
            int h=w==832?615:713;
            app.root.setSize(w,h);layout(app.root);
            for(String text:buttons){
                JButton b=find(app.root,text);
                if(b==null||!b.isEnabled())throw new AssertionError(text);
                Rectangle rect=SwingUtilities.convertRectangle(b.getParent(),b.getBounds(),app.root);
                if(!new Rectangle(0,0,w,h).contains(rect)||rect.height<32||rect.width<b.getPreferredSize().width)
                    throw new AssertionError(text+" "+rect+" at "+w+"x"+h);
            }
            String dir=System.getProperty("flowly.snapshots");
            if(dir!=null&&w==832){
                BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                Graphics2D g=img.createGraphics();app.root.printAll(g);g.dispose();
                try{ImageIO.write(img,"png",new File(dir,name+".png"));}
                catch(IOException e){throw new UncheckedIOException(e);}
            }
        }
    }
    static void usb(){
        App.appearance();app=new App();
        app.step(2,0);
        verify("devices","iPhone или iPad","Android");
        find(app.root,"iPhone или iPad").doClick(0);
        verify("apple",PC,PHONE,"Подключиться по коду");
        app.usbCode.setText("123");
        app.usbConnect();
        if(app.job!=null||app.usbBusy||!app.status.getText().contains("шесть"))throw new AssertionError();
        for(String title:new String[]{PC,PHONE}){
            find(app.root,title).doClick(0);
            if(!app.pcPin.matches("[0-9]{6}")||app.pcHost!=title.equals(PC)||app.pcUntil<=System.nanoTime())
                throw new AssertionError();
            verify(title.equals(PC)?"send":"watch","Отмена");
            find(app.root,"Отмена").doClick(0);
            if(!app.pcPin.isEmpty())throw new AssertionError("Cancelled code was retained");
        }
        app.chooseCable(App.Cable.ANDROID);
        app.manualCable=true;app.home(0);
        if(UsbBridge.bundled()!=null)verify("android","Подключиться по USB");
        app.chooseCable(App.Cable.APPLE);app.cableTimer.stop();
        if(app.near!=null||app.listening||app.isShowing())throw new AssertionError("Unexpected live window or listener");
        System.out.println("USB pages: Apple/Android, both PC roles, invalid PIN, cancellation, minimum/default size OK");
    }
    static byte[] picture()throws Exception{
        Process ff=new ProcessBuilder(new File(DesktopOS.FFMPEG).getAbsolutePath(),"-v","error","-f","lavfi","-i",
            "color=c=red:size=540x960:rate=24","-vf","drawbox=x=0:y=0:w=190:h=190:color=lime:t=fill",
            "-frames:v","1","-c:v","libx264","-profile:v","baseline","-preset","ultrafast","-tune","zerolatency",
            "-x264-params","aud=1:repeat-headers=1","-f","h264","pipe:1").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        byte[] frame=ff.getInputStream().readAllBytes();
        if(ff.waitFor()!=0||frame.length<100)throw new IOException("Synthetic H.264");
        return frame;
    }
    static void checkPicture(){
        // The live decoder continues to publish pictures while we exercise
        // each rotation. Paint the received pixels in a separate component.
        Screen screen=new Screen(app);screen.sizing=0;
        var picture=app.canvas.frame;
        var raw=picture.image();
        if(raw.getWidth()!=540||raw.getHeight()!=960||picture.turns()!=1)throw new AssertionError("Dimensions");
        for(int i=0;i<4;i++){
            int w=i%2==0?270:480,h=i%2==0?480:270;
            screen.setSize(w,h);screen.frame=new Screen.Picture(raw,i);
            if(!screen.area().equals(new Rectangle(w,h)))throw new AssertionError("Video fit");
            var result=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
            var g=result.createGraphics();screen.paint(g);g.dispose();
            for(int j=0;j<4;j++){
                Color pixel=new Color(result.getRGB(j==1||j==2?w-40:40,j>=2?h-40:40));
                if(i==j?pixel.getGreen()<210||pixel.getRed()>50:pixel.getRed()<210||pixel.getGreen()>50)
                    throw new AssertionError("Rotation "+i+", corner "+j+": "+pixel);
            }
        }
    }
    static void sendFrame(Link peer,byte[] frame)throws Exception{
        peer.frame(frame,frame.length,12345,1|1<<8);
        if(peer.in.readUnsignedByte()!=Link.USB_RECEIVED)throw new AssertionError("Missing video acknowledgement");
    }
    static void video()throws Exception{
        byte[] frame=picture();
        var localhost=InetAddress.getByName("127.0.0.1");
        try(var listener=new ServerSocket(0,1,localhost)){
            String pin=Net.code();
            var incoming=CompletableFuture.supplyAsync(()->{
                try{
                    Link peer=new Link(listener.accept(),Net.identity(),pin);
                    peer.tls.setSoTimeout(5000);
                    String hello=new String(peer.in.readNBytes(peer.in.readUnsignedShort()),StandardCharsets.UTF_8);
                    if(!hello.startsWith("\u200bWindows\021\025"))throw new AssertionError("Windows capabilities");
                    byte[] ios=("\u200diPhone\021\025\022\024"+hello.substring(hello.length()-18)).getBytes(StandardCharsets.UTF_8);
                    peer.out.writeShort(ios.length);peer.out.write(ios);peer.out.flush();
                    peer.controlsSupported=true;
                    return peer;
                }catch(Exception e){throw new CompletionException(e);}
            });
            try(var socket=new Socket(localhost,listener.getLocalPort());var pc=new Link(socket,null,pin)){
                pc.tls.setSoTimeout(6000);pc.names("\u200bWindows",false);
                if(!pc.fastIos||!pc.ios||pc.usb==null)throw new AssertionError("Negotiation");
                try(var phone=incoming.get(8,TimeUnit.SECONDS)){
                    Flow flow=new Flow(app,false,false,null,pin,"",null,null,null);
                    flow.link=pc;flow.socket=socket;flow.peer="iPhone";
                    SwingUtilities.invokeAndWait(()->app.recorded=app.job=flow);
                    var reading=CompletableFuture.runAsync(()->{
                        try{flow.media.receive();}catch(Exception e){throw new CompletionException(e);}
                    });
                    try{
                        phone.config(540,960,new byte[0],new byte[0]);
                        for(int i=0;i<40;i++){
                            sendFrame(phone,frame);
                            if(app.canvas.frame!=null)break;
                            Thread.sleep(25);
                        }
                        if(app.canvas.frame==null)throw new AssertionError("Decoder did not paint");
                        SwingUtilities.invokeAndWait(IosCheck::checkPicture);
                        flow.touch(Touch.START,1,0,0);
                        long grant=0x456789ab1234L;
                        phone.control(grant);sendFrame(phone,frame);
                        if(flow.grant!=grant)throw new AssertionError("Grant");
                        flow.touch(Touch.BACK,0);
                        for(int kind:new int[]{Touch.START,Touch.MOVE,Touch.UP}){
                            flow.touch(kind,10,.5f,1);
                            if(phone.in.read()!=Link.GESTURE)throw new AssertionError("Missing input");
                            Touch touch=Touch.read(phone.in);
                            if(touch.kind!=kind||touch.grant!=grant||touch.xy[1]!=1)throw new AssertionError();
                        }
                        phone.control(0);sendFrame(phone,frame);
                        if(flow.grant!=0)throw new AssertionError("Revocation");
                        flow.touch(Touch.START,1,1,1);
                        flow.input.submit(()->{}).get(2,TimeUnit.SECONDS);
                        sendFrame(phone,frame);
                        phone.signal(Link.END);reading.get(5,TimeUnit.SECONDS);
                        System.out.println("TLS + H.264 540x960: FFmpeg decode, 4 rotations, feedback, opt-in and revoke OK");
                    }finally{flow.stop("Завершено");}
                }
            }
        }
    }
    public static void main(String[] args){
        try{
            SwingUtilities.invokeAndWait(IosCheck::usb);
            video();
            SwingUtilities.invokeAndWait(()->{app.cableTimer.stop();app.dispose();});
            System.exit(0);
        }catch(Throwable e){e.printStackTrace();System.exit(1);}
    }
}
