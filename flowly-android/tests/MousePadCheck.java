package ru.merwleem.flowly;
public class MousePadCheck {
    public static void main(String[] args){
        StringBuilder log=new StringBuilder();
        MousePad p=new MousePad((b,x,y,w)->log.append(b+":"+x+":"+y+":"+w+";"));
        p.begin(0,0,0);p.end();
        p.begin(0,0,0);p.move(5,2,false,20);p.end();
        p.begin(0,0,0);p.move(6,0,false,410);p.cancel();p.end();
        p.begin(0,0,0);p.move(0,1,true,1);p.move(0,25,true,22);p.end();
        if(!log.toString().equals("1:0:0:0;0:0:0:0;0:7:3:0;1:0:0:0;1:9:0:0;0:0:0:0;0:0:0:-2;"))throw new AssertionError(log);
        System.out.println("HID tap, move, drag cancellation, two-finger scroll OK");
    }
}
