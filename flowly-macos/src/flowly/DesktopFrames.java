package ru.pereliv.flow;

import com.sun.jna.*;
import java.awt.*;
import java.awt.image.*;
import java.io.*;
import java.util.concurrent.locks.LockSupport;
import javax.imageio.ImageIO;
import static ru.pereliv.flow.MacNative.API;

final class DesktopFrames implements AutoCloseable {
    // Audio and video belong to the same SCStream. Starting a second stream
    // here could capture the wrong display or outlive the session.
    static void sound(Flow f){}

    static Process launch(Media media,Rectangle area,String path,String[] args,boolean jpeg)throws IOException{
        Process encoder=media.run(args);
        Net.work(()->feed(media,encoder,jpeg));
        return encoder;
    }
    private static void feed(Media media,Process encoder,boolean jpeg){
        Flow f=media.f;
        int size=media.width*media.height*4;
        int fps=jpeg?Math.min(media.target,30):media.target;
        try(var pixels=new Memory(size);OutputStream input=encoder.getOutputStream()){
            media.validateDisplay();
            int id=f.display==null?API.flow_primary():f.display.id;
            Pointer stream=API.flow_start(id,media.width,media.height,fps,f.sound?1:0);
            if(stream==null)throw new IOException("ScreenCaptureKit");
            try{
                byte[] bgra=new byte[size],pcm=new byte[3840];
                long step=1000000000L/fps,deadline=System.nanoTime(),start=deadline;
                boolean ready=false;
                while(!f.closed&&encoder.isAlive()&&(jpeg||!f.compatibility)){
                    if(f.display==null&&API.flow_primary()!=id){
                        f.stop("Изменился основной дисплей. Подключитесь ещё раз.");return;
                    }
                    media.validateDisplay();
                    int result=API.flow_video(stream,pixels,size);
                    if(result<0)throw new IOException("Screen capture stopped");
                    if(result>0){pixels.read(0,bgra,0,size);ready=true;}
                    if(!ready&&System.nanoTime()-start>4500000000L)throw new IOException("No video");
                    if(f.sound)for(int i=0;i<6;i++){
                        int count=API.flow_audio(stream,pcm,pcm.length);
                        if(count<=0)break;
                        if(!f.closed&&!f.paused)f.link.audio(pcm,count);
                    }
                    // Idle frames keep the encoder's time base and AU delimiters moving.
                    if(ready&&!f.closed&&!f.paused){input.write(bgra);input.flush();}
                    deadline+=step;
                    long delay=deadline-System.nanoTime();
                    if(delay>0)LockSupport.parkNanos(delay);
                    else if(delay < -step)deadline=System.nanoTime();
                }
            }finally{API.flow_close(stream);}
        }catch(Exception|LinkageError error){
            if(!f.closed&&!f.adaptive)f.stop(DesktopOS.CAPTURE_FAILURE);
        }finally{encoder.destroyForcibly();}
    }

    // Last-resort JPEG on a consented, unchanged main display only. Never
    // substitute the main display when an extended screen has disappeared.
    private final GraphicsDevice primary;
    private final Rectangle original;
    private final Robot robot;
    private final BufferedImage scaled;
    private final int displayId;
    DesktopFrames(DisplayTarget target,int sw,int sh,int w,int h)throws IOException{
        if(target!=null||API.flow_access(0)==0)throw new IOException("No main-display fallback");
        displayId=API.flow_primary();
        primary=GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        original=primaryPixels();
        if(original.width!=sw||original.height!=sh)throw new IOException("Display changed");
        try{robot=new Robot(primary);}catch(AWTException e){throw new IOException(e);}
        scaled=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
    }
    private Rectangle primaryPixels(){return DisplayTarget.primaryPixels(primary);}
    byte[] next(boolean cursor)throws IOException{
        if(API.flow_primary()!=displayId||!original.equals(primaryPixels())||API.flow_access(0)==0)throw new IOException("Display changed");
        var frame=robot.createScreenCapture(original);
        Graphics2D g=scaled.createGraphics();
        try{
            g.drawImage(frame,0,0,scaled.getWidth(),scaled.getHeight(),null);
            PointerInfo pointer=cursor?MouseInfo.getPointerInfo():null;
            if(pointer!=null){
                Point p=pointer.getLocation();
                int x=(p.x-original.x)*scaled.getWidth()/original.width,y=(p.y-original.y)*scaled.getHeight()/original.height;
                g.setColor(Color.BLACK);g.fillOval(x-5,y-5,11,11);
                g.setColor(Color.WHITE);g.fillOval(x-4,y-4,9,9);
            }
        }finally{g.dispose();frame.flush();}
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        if(!ImageIO.write(scaled,"jpeg",data)||API.flow_primary()!=displayId)throw new IOException("JPEG");
        return data.toByteArray();
    }
    public void close(){scaled.flush();}
}
