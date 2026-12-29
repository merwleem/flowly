package ru.merwleem.flowly;

/** Relative HID coordinates, never absolute screen positions. */
final class MousePad {
    interface Output {void report(int buttons,int dx,int dy,int wheel);}
    private final Output out;
    private double x,y,rx,ry;
    private boolean down,moved,scroll,drag;
    private long started;
    MousePad(Output out){this.out=out;}
    void begin(double x,double y,long time){
        cancel();down=true;started=time;this.x=x;this.y=y;rx=ry=0;
    }
    void move(double nextX,double nextY,boolean two,long time){
        if(!down)return;
        if(two!=scroll){
            if(drag)out.report(0,0,0,0);
            scroll=two;moved=true;drag=false;x=nextX;y=nextY;rx=ry=0;return;
        }
        if(!moved&&Math.hypot(nextX-x,nextY-y)<3)return;
        if(!moved&&time-started>=380){drag=true;out.report(1,0,0,0);}
        moved=true;
        rx+=(nextX-x)*1.5;ry+=(nextY-y)*(scroll?1./12:1.5);
        x=nextX;y=nextY;
        int dx=(int)rx,dy=(int)ry;
        rx-=dx;ry-=dy;
        // HID X/Y/wheel fields are signed bytes. Split large deltas instead of losing motion.
        if(scroll){
            while(dy!=0){int part=limit(dy);out.report(0,0,0,-part);dy-=part;}
        }else while(dx!=0||dy!=0){
            int px=limit(dx),py=limit(dy);out.report(drag?1:0,px,py,0);dx-=px;dy-=py;
        }
    }
    private static int limit(int n){return Math.min(127,Math.max(-127,n));}
    void end(){
        if(down&&!moved){out.report(1,0,0,0);out.report(0,0,0,0);}
        cancel();
    }
    void cancel(){
        if(drag)out.report(0,0,0,0);
        drag=down=moved=scroll=false;
    }
}
