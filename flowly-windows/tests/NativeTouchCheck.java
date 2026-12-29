package ru.pereliv.flow;

import com.sun.jna.Pointer;
import java.awt.Rectangle;
import java.io.*;
import java.util.*;

/** Wire frame -> production permission/routing logic -> recorded native API arguments. */
public class NativeTouchCheck {
    record Finger(int id,int flags,int x,int y){}
    static class Spy implements WinTouch.User {
        List<List<Finger>> frames=new ArrayList<>();
        volatile int destroyed;
        public Pointer CreateSyntheticPointerDevice(int t,int n,int f){
            check(t==2&&n>=2);return Pointer.createConstant(42);
        }
        public void DestroySyntheticPointerDevice(Pointer p){destroyed++;}
        public int GetSystemMetrics(int i){return i==76?-1920:-300;}
        public Pointer SetThreadDpiAwarenessContext(Pointer p){return Pointer.createConstant(-4);}
        public int InjectSyntheticPointerInput(Pointer p,Pointer b,int n){
            var frame=new ArrayList<Finger>();
            for(int i=0;i<n;i++){
                int o=152*i;
                check(b.getInt(o)==2&&b.getInt(o+8)==2);
                frame.add(new Finger(b.getInt(o+12),b.getInt(o+20),b.getInt(o+40),b.getInt(o+44)));
            }
            frames.add(frame);return 1;
        }
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void send(DesktopPointer p,long grant,int kind,float... points)throws Exception{
        var bytes=new ByteArrayOutputStream();
        new Touch(grant,kind,kind==Touch.CANCEL?0:1,points).write(new DataOutputStream(bytes));
        p.apply(Touch.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))));
    }
    public static void main(String[] args)throws Exception{
        int down=0x10006, move=0x20006, up=0x40000, cancel=0x48000;
        Spy spy=new Spy();
        Flow owner=new Flow(null,false,false,null,"","",null,null,null);
        owner.controlApproved=true;owner.grant=42;
        var bounds=new Rectangle(-1600,-220,1001,801);
        // No Robot: a mouse fallback in the direct-touch path must fail this test.
        DesktopPointer p=new DesktopPointer(owner,null,new Rectangle(0,0,501,401),bounds,new WinTouch(spy));
        owner.pointer=p;
        send(p,41,Touch.START,0,0);
        owner.paused=true;send(p,42,Touch.START,0,0);owner.paused=false;
        check(spy.frames.isEmpty());
        send(p,42,Touch.START,0,0);
        check(spy.frames.getLast().equals(List.of(new Finger(1,down,320,80))));
        send(p,42,Touch.ADD,0,0,1,1);
        check(spy.frames.getLast().equals(List.of(new Finger(1,move,320,80),new Finger(2,down,1320,880))));
        // Lift the first rather than the last finger. The second keeps its ID.
        send(p,42,Touch.REMOVE,0,0,1,1);
        check(spy.frames.getLast().getFirst().flags==up);
        send(p,42,Touch.MOVE,1,0);
        check(spy.frames.getLast().equals(List.of(new Finger(2,move,1320,80))));
        send(p,42,Touch.UP,0,1);
        check(spy.frames.get(spy.frames.size()-2).equals(List.of(new Finger(2,move,320,880))));
        check(spy.frames.getLast().equals(List.of(new Finger(2,up,320,880))));
        send(p,42,Touch.START,.5f,.5f);send(p,42,Touch.ADD,.5f,.5f,1,1);
        send(p,42,Touch.UP,.5f,.5f,1,1); // iOS lifts the complete frame.
        check(spy.frames.getLast().size()==2&&spy.frames.getLast().stream().allMatch(f->f.flags==up));
        send(p,42,Touch.START,1,0);p.captureBounds(new Rectangle(0,0,1920,1080));
        check(spy.frames.getLast().getFirst().flags==cancel);
        send(p,42,Touch.START,0,0);send(p,42,Touch.CANCEL);check(spy.frames.getLast().getFirst().flags==cancel);
        send(p,42,Touch.START,0,0);owner.revoke();check(spy.frames.getLast().getFirst().flags==cancel);
        int n=spy.frames.size();send(p,42,Touch.START,0,0);check(spy.frames.size()==n);
        for(int i=0;i<100&&spy.destroyed==0;i++)Thread.sleep(10);
        check(spy.destroyed==1);
        System.out.println("OK: wire tap, touch-only route, DPI/offsets, Android removal, iOS UP, cancellation, grants, disconnect");
    }
}
