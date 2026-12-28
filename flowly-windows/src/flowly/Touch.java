package ru.pereliv.flow;

import java.io.*;

/** Bounded stroke or ordered pointer frame in coordinates relative to the visible video area. */
final class Touch {
    static final int STROKE=1, BACK=2, HOME=3, START=4, MOVE=5, UP=6, ADD=7, REMOVE=8, CANCEL=18, MAX=10, LIMIT=48;
    // Pen samples keep the same framing as gestures. For these types only, the
    // duration field contains Windows Ink pressure (0..1024) and an eraser bit.
    static final int PEN_DOWN=19,PEN_MOVE=20,PEN_UP=21,PEN_HOVER=22,PEN_LEAVE=23,ERASER=2048;
    static final int HOVER=24,CLICK=25,RIGHT_CLICK=26,DRAG_START=27,DRAG_MOVE=28,DRAG_END=29,WHEEL=30,ZOOM=31;
    boolean trackpad(){return kind>=HOVER&&kind<=ZOOM;}
    boolean pen(){return kind>=PEN_DOWN&&kind<=PEN_LEAVE;}
    boolean motion(){return kind==MOVE||kind==PEN_MOVE||kind==PEN_HOVER;}
    final long grant;
    final int kind,duration;
    final float[] xy;
    Touch(long grant,int kind,int duration,float[] points){
        this.grant=grant;this.kind=kind;this.duration=duration;xy=points.clone();
    }
    private static boolean unit(float x){return x>=0&&x<=1;}
    boolean valid(){
        if(grant==0)return false;
        if(trackpad())return xy.length==2&&unit(xy[0])&&unit(xy[1])
            &&(kind<WHEEL?duration==16:duration>=1&&duration<=9&&duration!=5);
        if(pen())return xy.length==2&&unit(xy[0])&&unit(xy[1])
                &&duration>=0&&(duration&~ERASER)<=1024
                &&(kind<PEN_HOVER||(duration&~ERASER)==0);
        if(kind==BACK||kind==HOME||kind==CANCEL)return duration==0&&xy.length==0;
        if(kind>=START&&kind<REMOVE+MAX){
            int count=xy.length/2;
            if(duration<1||duration>50||count<1||count>MAX||xy.length%2!=0)return false;
            if(kind==START&&count!=1||kind>=ADD&&count<2||kind>=REMOVE+count)return false;
        }
        else if(kind!=STROKE||duration<40||duration>1800||xy.length<2||xy.length>LIMIT*2||xy.length%2!=0)return false;
        for(float c:xy)if(!unit(c))return false;
        return true;
    }
    void write(DataOutputStream out)throws IOException{
        if(!valid())throw new IOException("Invalid gesture");
        out.writeLong(grant);out.writeByte(kind);out.writeShort(duration);out.writeByte(xy.length/2);
        for(float v:xy)out.writeShort(Math.round(v*65535));
    }
    static Touch read(DataInputStream in)throws IOException{
        long grant=in.readLong();
        int kind=in.readUnsignedByte(),duration=in.readUnsignedShort(),n=in.readUnsignedByte();
        if(n>LIMIT)throw new IOException("Gesture too long");
        float[] xy=new float[2*n];
        for(int i=0;i<xy.length;i++)xy[i]=in.readUnsignedShort()/65535f;
        Touch t=new Touch(grant,kind,duration,xy);
        if(!t.valid())throw new IOException("Invalid gesture");
        return t;
    }
    /** The projection may contain narrow bars due to encoder dimension alignment. */
    static float map(float coord,int screen,int frame,float scale){
        float offset=(frame-screen*scale)*.5f;
        float px=(coord*frame-offset)/scale;
        return Math.max(0,Math.min(screen-1,px));
    }
    static float unit(float position,float origin,int size){
        return Math.max(0f,Math.min(1f,(position-origin)/Math.max(size,1)));
    }
}
