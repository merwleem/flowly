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
    }
    private static final int PT_PEN=3, FEEDBACK_NONE=3, IN_RANGE=2, IN_CONTACT=4,
            DOWN=0x10000, UPDATE=0x20000, UP=0x40000, CANCELED=0x8000,
            PEN_MASK_PRESSURE=1, INVERTED_ERASER=6;
    // Win64 POINTER_TYPE_INFO: 8-byte aligned union. POINTER_INFO is 96 bytes.
    private static final int INFO=8,PEN=INFO+96;
    private final User api=Native.load("user32",User.class);
    private final Memory data=new Memory(152);
    private Pointer device;
    private int lastX,lastY,tool;
    boolean contact;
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
        data.setInt(INFO+12,flags);
        data.setInt(INFO+32,lastX);data.setInt(INFO+36,lastY);
        data.setInt(PEN,tool);data.setInt(PEN+4,PEN_MASK_PRESSURE);data.setInt(PEN+8,pressure);
        if(api.InjectSyntheticPointerInput(device,data,1)==0)
            throw new IllegalStateException("Pen input: "+Native.getLastError());
    }
    void sample(Touch e,int x,int y){
        if(e.kind!=Touch.PEN_DOWN&&!contact)return;
        // The injection API measures physical pixels from the top left of the virtual desktop.
        int px=x-api.GetSystemMetrics(76),py=y-api.GetSystemMetrics(77);
        tool=(e.duration&Touch.ERASER)!=0?INVERTED_ERASER:0;
        if(e.kind==Touch.PEN_UP){
            if(px!=lastX||py!=lastY){
                lastX=px;lastY=py;inject(UPDATE|IN_RANGE|IN_CONTACT,0);
            }
            inject(UP,0);contact=false;return;
        }
        lastX=px;lastY=py;
        int flags=e.kind==Touch.PEN_DOWN?DOWN:UPDATE;
        inject(flags|IN_RANGE|IN_CONTACT,e.duration&~Touch.ERASER);
        contact=true;
    }
    void cancel(){
        if(!contact)return;
        try{inject(UP|CANCELED,0);}catch(RuntimeException|LinkageError ignored){}
        contact=false;
    }
    @Override public void close(){
        if(device==null)return;
        cancel();
        try{api.DestroySyntheticPointerDevice(device);}catch(LinkageError|RuntimeException ignored){}
        device=null;data.close();
    }
}
