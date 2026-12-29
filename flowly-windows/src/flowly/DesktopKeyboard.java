package ru.pereliv.flow;

import com.sun.jna.*;
import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** One keyboard per granted pointer. No global keyboard hooks or clipboard. */
final class DesktopKeyboard {
    interface Api extends Library {
        Pointer focusedEditor(int x,int y,int w,int h,int tap);
        int typeText(Pointer window,WString text,int length);
        int openKeyboard(Pointer window);
        int positionKeyboard(int x,int y,int w,int h);
    }
    private static class Win {
        static final Api api=load();
        static Api load(){
            try{
                Path jar=Path.of(DesktopKeyboard.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                return Native.load(jar.resolveSibling("flowly-keyboard.dll").toString(),Api.class);
            }catch(Exception e){throw new IllegalStateException("Keyboard module unavailable",e);}
        }
    }

    private final Flow owner;
    private final DesktopPointer pointer;
    private final AtomicBoolean sending=new AtomicBoolean();
    private volatile long generation;
    DesktopKeyboard(Flow owner,DesktopPointer pointer){this.owner=owner;this.pointer=pointer;}
    void cancel(){generation++;}
    private boolean active(long grant,long seq){
        DisplayTarget display=owner.display;
        return !DesktopOS.MAC&&seq==generation&&grant!=0&&grant==owner.grant&&owner.pointer==pointer
                &&owner.controlApproved&&!owner.closed&&!owner.paused&&owner.link.keyboard
                &&(display==null||display.canStream());
    }
    static boolean valid(String text){
        if(text==null||text.isEmpty()||text.length()>1024)return false;
        for(int i=0;i<text.length();){
            int c=text.codePointAt(i);
            if(Character.isISOControl(c)||(c>=0xd800&&c<=0xdfff))return false;
            i+=Character.charCount(c);
        }
        return true;
    }
    private void failed(long id){
        if(owner.closed||owner.grant!=id)return;
        try{owner.link.signal(Link.NO_EDITOR);}catch(IOException ignored){}
    }
    void send(long id,Rectangle r,String text){
        long seq=generation;
        if(!active(id,seq))return;
        if(!valid(text)||!sending.compareAndSet(false,true)){failed(id);return;}
        try{
            owner.input.execute(()->{
                boolean ok=false;
                try{
                    if(!active(id,seq))return;
                    Api api=Win.api;
                    Pointer fg=api.focusedEditor(r.x,r.y,r.width,r.height,0);
                    ok=fg!=null&&active(id,seq)&&api.typeText(fg,new WString(text),text.length())!=0;
                }catch(RuntimeException|LinkageError ignored){}
                finally{sending.set(false);if(!ok)failed(id);}
            });
        }catch(RejectedExecutionException ignored){sending.set(false);}
    }
    void tap(long id,Rectangle r){
        long seq=generation;
        if(!active(id,seq)||!App.pref.getBoolean("autoKeyboard",true))return;
        // Wait for the click to settle. A new gesture invalidates a queued probe.
        CompletableFuture.delayedExecutor(150,TimeUnit.MILLISECONDS).execute(()->{
            if(!active(id,seq))return;
            try{owner.input.execute(()->show(id,seq,r));}catch(RejectedExecutionException ignored){}
        });
    }
    private void show(long id,long seq,Rectangle r){
        if(!active(id,seq))return;
        try{
            Api api=Win.api;
            Pointer fg=api.focusedEditor(r.x,r.y,r.width,r.height,1);
            if(fg==null||!active(id,seq)||api.openKeyboard(fg)==0)return;
            position(id,seq,r,12);
        }catch(RuntimeException|LinkageError ignored){}
    }
    private void position(long id,long seq,Rectangle r,int attempts){
        if(!active(id,seq)||Win.api.positionKeyboard(r.x,r.y,r.width,r.height)!=0||attempts==0)return;
        CompletableFuture.delayedExecutor(125,TimeUnit.MILLISECONDS).execute(()->position(id,seq,r,attempts-1));
    }
}
