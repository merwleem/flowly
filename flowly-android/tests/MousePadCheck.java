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
        int[] sum={0,0,0};
        MousePad fast=new MousePad((buttons,x,y,wheel)->{
            if(Math.abs(x)>127||Math.abs(y)>127||Math.abs(wheel)>127)throw new AssertionError("HID overflow");
            sum[0]+=x;sum[1]+=y;sum[2]+=wheel;
        });
        fast.begin(0,0,0);fast.move(300,-200,false,16);fast.end();
        if(sum[0]!=450||sum[1]!=-300)throw new AssertionError("Lost positive/negative motion: "+sum[0]+","+sum[1]);
        fast.begin(0,0,0);fast.move(-300,200,false,16);fast.end();
        if(sum[0]!=0||sum[1]!=0)throw new AssertionError("Lost reversed motion");
        fast.begin(0,0,0);fast.move(0,0,true,16);fast.move(0,3600,true,32);fast.end();
        if(sum[2]!=-300)throw new AssertionError("Lost wheel motion: "+sum[2]);
        System.out.println("HID tap, move, drag cancellation, two-finger scroll and large deltas OK");
    }
}
