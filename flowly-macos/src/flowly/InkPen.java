package ru.pereliv.flow;

/** Quartz tablet-point mouse events for applications accepting synthetic pressure. */
final class InkPen implements AutoCloseable {
    boolean contact,inRange;
    private int x,y,eraser;
    void sample(Touch e,int px,int py){
        if(e.kind==Touch.PEN_LEAVE){cancel();return;}
        if(e.kind==Touch.PEN_HOVER&&contact)return;
        if(!contact&&e.kind!=Touch.PEN_DOWN&&e.kind!=Touch.PEN_HOVER)return;
        x=px;y=py;eraser=(e.duration&Touch.ERASER)!=0?1:0;
        int type=switch(e.kind){
            case Touch.PEN_DOWN -> 1;
            case Touch.PEN_UP -> 2;
            case Touch.PEN_HOVER -> 5;
            default -> 6;
        };
        if(MacNative.API.flow_pen(type,x,y,e.duration&~Touch.ERASER,eraser)==0)
            throw new IllegalStateException("Нет доступа к вводу");
        contact=type==1||type==6;inRange=true;
    }
    void cancel(){
        if(contact)MacNative.API.flow_pen(2,x,y,0,eraser);
        contact=inRange=false;
    }
    public void close(){cancel();}
}
