package ru.pereliv.flow;

import com.sun.jna.*;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.awt.image.*;
import java.io.*;
import javax.imageio.ImageIO;

/** Independent of ffmpeg and the tablet's AVC codec. One reusable top-down GDI buffer. */
final class DesktopFrames implements AutoCloseable {
    static void sound(Flow f){Net.work(()->Loopback.capture(f));}
    // Bind the frame-sized pipe to the actual encoder PID before writing screen data.
    interface Pipes extends StdCallLibrary {
        Pointer CreateNamedPipeW(WString name,int access,int mode,int count,int out,int in,int timeout,Pointer sa);
        int ConnectNamedPipe(Pointer h,Pointer overlap);
        int GetNamedPipeClientProcessId(Pointer h,int[] pid);
        int SetNamedPipeHandleState(Pointer h,int[] mode,Pointer count,Pointer timeout);
        int WriteFile(Pointer h,Pointer buf,int size,int[] written,Pointer overlap);
        int CloseHandle(Pointer h);
    }
    static Process launch(Media media,java.awt.Rectangle area,String path,String[] args,boolean jpeg)throws IOException{
        Pipes api=Native.load("kernel32",Pipes.class);
        int size=media.width*media.height*4;
        var pipe=api.CreateNamedPipeW(new WString(path.substring("file:".length())),0x80002,9,1,size,0,0,null);
        if(Pointer.nativeValue(pipe)==-1)throw new IOException("CreateNamedPipe");
        Process p;
        try{p=media.run(args);}
        catch(IOException e){api.CloseHandle(pipe);throw e;}
        Flow f=media.f;
        Net.work(()->{
            try(DesktopFrames grab=new DesktopFrames(f.display,area.width,area.height,media.width,media.height)){
                int[] n={0};
                long end=System.nanoTime()+3000000000L;
                api.ConnectNamedPipe(pipe,null);
                while(api.GetNamedPipeClientProcessId(pipe,n)==0||n[0]==0){
                    if(System.nanoTime()>end||!p.isAlive())throw new IOException("Encoder unavailable "+Native.getLastError());
                    Thread.sleep(5);
                }
                if(api.GetNamedPipeClientProcessId(pipe,n)==0||n[0]!=p.pid()||
                        api.SetNamedPipeHandleState(pipe,new int[]{0},null,null)==0)throw new IOException("Encoder mismatch");
                long step=1000000000L/media.target,deadline=System.nanoTime();
                while(!f.closed&&(jpeg||!f.compatibility)&&p.isAlive()){
                    if(f.paused){Thread.sleep(50);deadline=System.nanoTime();continue;}
                    var bits=grab.raw(f.pointer!=null&&f.pointer.inkVisible()?null:area);
                    if(api.WriteFile(pipe,bits,size,n,null)==0||n[0]!=size)throw new IOException("Frame write");
                    deadline+=step;
                    long left=deadline-System.nanoTime();
                    if(left>0)java.util.concurrent.locks.LockSupport.parkNanos(left);
                    else if(left < -step)deadline=System.nanoTime();
                }
            }catch(Exception|LinkageError failed){if(!f.closed&&!f.compatibility)System.err.println(failed);p.destroyForcibly();}
            finally{api.CloseHandle(pipe);}
        });
        return p;
    }
    interface Gdi extends StdCallLibrary {
        Pointer CreateDCW(WString driver,WString device,Pointer output,Pointer mode);
        Pointer CreateCompatibleDC(Pointer source);
        Pointer CreateDIBSection(Pointer dc,Pointer info,int usage,PointerByReference data,Pointer section,int offset);
        Pointer SelectObject(Pointer dc,Pointer object);
        int SetStretchBltMode(Pointer dc,int mode);
        int BitBlt(Pointer dst,int x,int y,int w,int h,Pointer src,int sx,int sy,int op);
        int StretchBlt(Pointer dst,int x,int y,int w,int h,Pointer src,int sx,int sy,int sw,int sh,int op);
        int GetObjectW(Pointer obj,int size,Pointer data);
        int GetDeviceCaps(Pointer dc,int index);
        int GdiFlush();
        int DeleteDC(Pointer dc);
        int DeleteObject(Pointer object);
    }
    private static final Gdi g=Native.load("gdi32",Gdi.class);
    private Pointer source,buffer,dib,previous,bits;
    private final BufferedImage image;
    private final int sw,sh,w,h;
    private final java.awt.Rectangle display;
    private final ByteArrayOutputStream data=new ByteArrayOutputStream(256*1024);
    DesktopFrames(DisplayTarget target,int sw,int sh,int w,int h)throws IOException{
        display=target==null?null:target.area;
        this.sw=sw;this.sh=sh;this.w=w;this.h=h;
        image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        boolean ok=false;
        try(Memory info=new Memory(40)){
            WString name=target==null?new WString("DISPLAY"):target.name();
            source=g.CreateDCW(name,target==null?null:name,null,null);
            if(source==null||g.GetDeviceCaps(source,8)!=sw||g.GetDeviceCaps(source,10)!=sh)
                throw new IOException("Unexpected display dimensions");
            buffer=g.CreateCompatibleDC(source);
            if(buffer==null)throw new IOException("CreateCompatibleDC");
            info.clear();info.setInt(0,40);info.setInt(4,w);info.setInt(8,-h);
            info.setShort(12,(short)1);info.setShort(14,(short)32);
            PointerByReference ref=new PointerByReference();
            dib=g.CreateDIBSection(source,info,0,ref,null,0);bits=ref.getValue();
            if(dib==null||bits==null)throw new IOException("CreateDIBSection");
            previous=g.SelectObject(buffer,dib);
            if(previous==null)throw new IOException("SelectObject");
            g.SetStretchBltMode(buffer,3);ok=true;
        }finally{if(!ok)close();}
    }
    interface Cursor extends StdCallLibrary {
        Pointer LoadCursorW(Pointer module,Pointer name);
        int GetCursorInfo(Pointer info);
        int GetIconInfo(Pointer icon,Pointer info);
        int DrawIconEx(Pointer dc,int x,int y,Pointer icon,int w,int h,int step,Pointer brush,int flags);
        int GetPhysicalCursorPos(Pointer point);
    }
    private static final Cursor cursor=Native.load("user32",Cursor.class);
    private final Memory ci=new Memory(24);
    private final Memory iconInfo=new Memory(32),bitmap=new Memory(32);
    private Pointer lastIcon;
    private int hotX,hotY,iconW,iconH;
    private final int[] before=new int[32*32],after=new int[32*32];
    private boolean systemCursor(int x,int y){
        ci.setInt(0,24);
        Pointer icon=cursor.GetCursorInfo(ci)==0||(ci.getInt(4)&1)==0?null:ci.getPointer(8);
        if(icon!=null&&drawCursor(icon,x,y))return true;
        // A touch or headless session may suppress the live cursor. IDC_ARROW
        // is the normal pointer from the current user's Windows scheme.
        return drawCursor(cursor.LoadCursorW(null,Pointer.createConstant(32512)),x,y);
    }
    boolean drawCursor(Pointer icon,int x,int y){
        if(icon==null)return false;
        if(!icon.equals(lastIcon)){
            if(cursor.GetIconInfo(icon,iconInfo)==0)return false;
            Pointer mask=iconInfo.getPointer(16),color=iconInfo.getPointer(24);
            try{
                if(g.GetObjectW(color==null?mask:color,32,bitmap)==0)return false;
                iconW=Math.max(1,bitmap.getInt(4)*w/sw);
                iconH=Math.max(1,bitmap.getInt(8)*h/sh/(color==null?2:1));
                hotX=iconInfo.getInt(4)*w/sw;hotY=iconInfo.getInt(8)*h/sh;
                lastIcon=icon;
            }finally{
                if(mask!=null)g.DeleteObject(mask);
                if(color!=null)g.DeleteObject(color);
            }
        }
        int left=Math.max(0,x-hotX),top=Math.max(0,y-hotY);
        int cols=Math.min(32,w-left),rows=Math.min(32,h-top);
        for(int i=0;i<rows;i++)bits.read(4L*((top+i)*w+left),before,i*cols,cols);
        boolean ok=cursor.DrawIconEx(buffer,x-hotX,y-hotY,icon,iconW,iconH,0,null,3)!=0;
        g.GdiFlush();
        if(!ok)return false;
        for(int i=0;i<rows;i++){
            bits.read(4L*((top+i)*w+left),after,i*cols,cols);
            for(int j=i*cols;j<(i+1)*cols;j++)if(((before[j]^after[j])&0xffffff)!=0)return true;
        }
        return false;
    }
    private void overlay(java.awt.Rectangle area){
        if(area==null)return;
        if(cursor.GetPhysicalCursorPos(ci)==0)return;
        int x=ci.getInt(0),y=ci.getInt(4);
        if(!area.contains(x,y))return;
        int px=(x-area.x)*w/sw,py=(y-area.y)*h/sh;
        if(systemCursor(px,py))return;
        // A high-contrast software pointer also works with touch suppression,
        // driver cursors and scaled desktops. Its tip marks the physical position.
        for(int j=0;j<25&&py+j<h;j++){
            int edge=j<17?j:Math.max(4,16-(j-16)*2);
            for(int i=0;i<=edge&&px+i<w;i++){
                if(j>=16&&(i<j/2-3||i>j/2+2))continue;
                boolean rim=i==0||i==edge||j==16||j==24||j>16&&(i==j/2-3||i==j/2+2);
                bits.setInt(4L*((py+j)*w+px+i),rim?0xff111111:0xffffffff);
            }
        }
    }
    Pointer raw(java.awt.Rectangle area)throws IOException{
        int copied=w==sw&&h==sh?g.BitBlt(buffer,0,0,w,h,source,0,0,0x00CC0020):
                g.StretchBlt(buffer,0,0,w,h,source,0,0,sw,sh,0x00CC0020);
        if(copied==0)throw new IOException("Display capture failed");
        g.GdiFlush();
        overlay(area);
        return bits;
    }
    byte[] next()throws IOException{return next(true);}
    byte[] next(boolean cursorVisible)throws IOException{
        if(g.StretchBlt(buffer,0,0,w,h,source,0,0,sw,sh,0x40CC0020)==0&&
           g.StretchBlt(buffer,0,0,w,h,source,0,0,sw,sh,0x00CC0020)==0)throw new IOException("StretchBlt");
        g.GdiFlush();
        if(cursorVisible)overlay(display);
        bits.read(0,((DataBufferInt)image.getRaster().getDataBuffer()).getData(),0,w*h);
        data.reset();
        try(var out=new javax.imageio.stream.MemoryCacheImageOutputStream(data)){
            if(!ImageIO.write(image,"jpg",out))throw new IOException("JPEG unavailable");
        }
        return data.toByteArray();
    }
    public void close(){
        ci.close();iconInfo.close();bitmap.close();
        if(previous!=null)g.SelectObject(buffer,previous);
        if(dib!=null)g.DeleteObject(dib);
        if(buffer!=null)g.DeleteDC(buffer);
        if(source!=null)g.DeleteDC(source);
    }
}
