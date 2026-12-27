package ru.pereliv.flow;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;

/** One Windows Ink pen per approved remote control session. Only Windows x64 is packaged. */
final class InkPen implements AutoCloseable {
    interface User extends StdCallLibrary {
        Pointer CreateSyntheticPointerDevice(int type,int count,int feedback);
        int InjectSyntheticPointerInput(Pointer device,Pointer data,int count);
        void DestroySyntheticPointerDevice(Pointer device);
        int GetSystemMetrics(int index);
        Pointer SetThreadDpiAwarenessContext(Pointer context);
    }
    private static final int PT_PEN=3, FEEDBACK_NONE=3, IN_RANGE=2, IN_CONTACT=4, FIRST_BUTTON=16,
            DOWN=0x10000, UPDATE=0x20000, UP=0x40000, CANCELED=0x8000,
            PEN_MASK_PRESSURE=1, INVERTED_ERASER=6;
    // Win64 POINTER_TYPE_INFO: 8-byte aligned union. POINTER_INFO is 96 bytes.
    private static final int INFO=8,PEN=INFO+96;
    private final User api=Native.load("user32",User.class);
    private final Memory data=new Memory(152);
    private Pointer device;
    private int lastX,lastY,tool;
    private boolean deriveTip;
    boolean contact,inRange;
    private int originX,originY;
    InkPen(){
        if(Native.POINTER_SIZE!=8)throw new IllegalStateException("Windows x64 required");
        device=api.CreateSyntheticPointerDevice(PT_PEN,1,FEEDBACK_NONE);
        if(device==null)throw new IllegalStateException("Pen unavailable");
    }
    private void inject(int flags,int pressure){
        data.clear();
        data.setInt(0,PT_PEN);
        data.setInt(INFO,PT_PEN);
        data.setInt(INFO+4,1);
        // Keep hover, tip down, drag, tip up and out-of-range on one PT_PEN id.
        data.setInt(INFO+12,deriveTip?flags&~FIRST_BUTTON:flags);
        if(!deriveTip)data.setInt(INFO+88,(flags&DOWN)!=0?1:(flags&UP)!=0?2:0);
        data.setInt(INFO+32,lastX);data.setInt(INFO+36,lastY);
        data.setInt(INFO+48,lastX);data.setInt(INFO+52,lastY);
        data.setInt(PEN,tool);data.setInt(PEN+4,PEN_MASK_PRESSURE);data.setInt(PEN+8,pressure);
        if(api.InjectSyntheticPointerInput(device,data,1)==0){
            int error=Native.getLastError();
            // Some Windows builds derive the tip button from IN_CONTACT themselves.
            if(error==87&&!deriveTip&&(flags&(FIRST_BUTTON|UP))!=0){
                data.setInt(INFO+88,0);
                data.setInt(INFO+12,flags&~FIRST_BUTTON);
                if(api.InjectSyntheticPointerInput(device,data,1)!=0){deriveTip=true;return;}
                error=Native.getLastError();
            }
            throw new IllegalStateException("Ошибка ввода пера "+error);
        }
    }
    void sample(Touch e,int x,int y){
        if(e.kind==Touch.PEN_LEAVE){if(!contact)cancel();return;}
        if(e.kind==Touch.PEN_HOVER&&contact)return;
        if(e.kind!=Touch.PEN_DOWN&&e.kind!=Touch.PEN_HOVER&&!contact)return;
        // The entire transformation and injection must use the same physical DPI context.
        Pointer old=api.SetThreadDpiAwarenessContext(Pointer.createConstant(-4));
        try{
            if(!inRange||e.kind==Touch.PEN_DOWN){
                originX=api.GetSystemMetrics(76);originY=api.GetSystemMetrics(77);
            }
            int px=x-originX,py=y-originY;
            int force=e.duration&~Touch.ERASER;
            tool=(e.duration&Touch.ERASER)!=0?INVERTED_ERASER:0;
            if(e.kind==Touch.PEN_UP){
                if(px!=lastX||py!=lastY){
                    lastX=px;lastY=py;inject(UPDATE|IN_RANGE|IN_CONTACT|FIRST_BUTTON,1);
                }
                inject(UP|IN_RANGE,0);contact=false;
                return;
            }
            boolean reposition=e.kind==Touch.PEN_DOWN&&(px!=lastX||py!=lastY);
            lastX=px;lastY=py;
            if(e.kind==Touch.PEN_HOVER||!inRange||reposition){
                inject(UPDATE|IN_RANGE,0);inRange=true;
                if(e.kind==Touch.PEN_HOVER)return;
            }
            inject((e.kind==Touch.PEN_DOWN?DOWN:UPDATE)|IN_RANGE|IN_CONTACT|FIRST_BUTTON,Math.max(1,force));
            contact=true;
        }finally{if(old!=null)api.SetThreadDpiAwarenessContext(old);}
    }
    void cancel(){
        if(!inRange)return;
        try{inject(contact?UP|CANCELED:UPDATE,0);}catch(RuntimeException|LinkageError ignored){}
        contact=inRange=false;
    }
    @Override public void close(){
        if(device==null)return;
        cancel();
        try{api.DestroySyntheticPointerDevice(device);}catch(LinkageError|RuntimeException ignored){}
        device=null;data.close();
    }
}
