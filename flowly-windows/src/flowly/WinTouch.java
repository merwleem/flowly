package ru.pereliv.flow;

import com.sun.jna.*;
import com.sun.jna.win32.StdCallLibrary;
import java.awt.Rectangle;

/** One synthetic touch device per approved session. Windows 10 1809+, x64. */
final class WinTouch implements AutoCloseable {
    interface User extends StdCallLibrary {
        Pointer CreateSyntheticPointerDevice(int type,int contacts,int feedback);
        int InjectSyntheticPointerInput(Pointer device,Pointer frame,int count);
        void DestroySyntheticPointerDevice(Pointer device);
        int GetSystemMetrics(int index);
        Pointer SetThreadDpiAwarenessContext(Pointer context);
    }
    private static final int TOUCH=2, DOWN=0x10006, MOVE=0x20006, UP=0x40000, CANCEL=0x48000;
    // Win64 POINTER_TYPE_INFO: 8-byte union offset + 144-byte POINTER_TOUCH_INFO.
    private static final int STRIDE=152, INFO=8, MAX=Touch.MAX;
    private final int[] ids=new int[MAX], x=new int[MAX], y=new int[MAX];
    private final User api;
    private final Memory data;
    private Pointer device;
    private int count,originX,originY;

    WinTouch(){this(Native.load("user32",User.class));}
    WinTouch(User api){
        this.api=api;
        if(Native.POINTER_SIZE!=8)throw new IllegalStateException("Windows x64 required");
        device=api.CreateSyntheticPointerDevice(TOUCH,MAX,3);
        if(device==null)throw new IllegalStateException("CreateSyntheticPointerDevice: "+Native.getLastError());
        data=new Memory((long)STRIDE*MAX);
    }
    private static final int ALL=-2, NONE=-1;
    private void inject(int n,int which,int flags){
        data.clear();
        for(int i=0;i<n;i++){
            int o=i*STRIDE;
            data.setInt(o,TOUCH);
            data.setInt(o+INFO,TOUCH);
            data.setInt(o+INFO+4,ids[i]);
            data.setInt(o+INFO+12,which==ALL||which==i?flags:MOVE);
            data.setInt(o+INFO+32,x[i]);data.setInt(o+INFO+36,y[i]);
        }
        if(api.InjectSyntheticPointerInput(device,data,n)==0)
            throw new IllegalStateException("InjectSyntheticPointerInput: "+Native.getLastError());
    }
    boolean active(){return count!=0;}
    void frame(Touch e,Rectangle bounds){
        int kind=e.kind,n=e.xy.length/2,prior=count;
        boolean add=kind==Touch.START||kind==Touch.ADD, end=kind==Touch.UP;
        int remove=kind>=Touch.REMOVE&&kind<Touch.REMOVE+MAX?kind-Touch.REMOVE:NONE;
        if(kind==Touch.START&&prior!=0 || kind!=Touch.START&&prior==0 ||
                n!=prior+(add?1:0) || n<1||n>MAX||remove>=n||
                !(add||end||remove!=NONE||kind==Touch.MOVE)){
            cancel();return;
        }
        Pointer old=api.SetThreadDpiAwarenessContext(Pointer.createConstant(-4));
        try{
            int ox=api.GetSystemMetrics(76),oy=api.GetSystemMetrics(77);
            if(prior!=0&&(ox!=originX||oy!=originY)){cancel();return;}
            originX=ox;originY=oy;
            if(add){
                int available=1;
                for(int i=0;i<prior;i++)available|=1<<ids[i];
                ids[prior]=Integer.numberOfTrailingZeros(~available);
            }
            boolean changed=false;
            for(int i=0;i<n;i++){
                int px=bounds.x+Math.round(e.xy[2*i]*(bounds.width-1))-ox;
                int py=bounds.y+Math.round(e.xy[2*i+1]*(bounds.height-1))-oy;
                changed|=x[i]!=px||y[i]!=py;
                x[i]=px;y[i]=py;
            }
            // UP must use the previous frame's position, including on an iOS
            // two-finger UP (which ends the whole gesture).
            if((end||remove!=NONE)&&changed)inject(n,ALL,MOVE);
            inject(n,add?n-1:end?ALL:remove,add?DOWN:end||remove!=NONE?UP:MOVE);
            count=end?0:n;
            if(remove!=NONE){
                int tail=--count-remove;
                System.arraycopy(ids,remove+1,ids,remove,tail);
                System.arraycopy(x,remove+1,x,remove,tail);
                System.arraycopy(y,remove+1,y,remove,tail);
            }
        }finally{if(old!=null)api.SetThreadDpiAwarenessContext(old);}
    }
    void cancel(){
        if(count==0)return;
        Pointer old=api.SetThreadDpiAwarenessContext(Pointer.createConstant(-4));
        try{inject(count,ALL,CANCEL);}
        finally{count=0;if(old!=null)api.SetThreadDpiAwarenessContext(old);}
    }
    @Override public void close(){
        if(device==null)return;
        try{cancel();}catch(RuntimeException|LinkageError ignored){}
        finally{try{api.DestroySyntheticPointerDevice(device);}finally{device=null;data.close();}}
    }
}
