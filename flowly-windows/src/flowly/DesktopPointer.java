package ru.pereliv.flow;

import java.awt.*;
import java.awt.event.*;

/** A pointer exists only for a locally approved sharing session. */
final class DesktopPointer {
    private final Flow owner;
    private final Robot robot;
    private final Rectangle area;
    private final int left=InputEvent.BUTTON1_DOWN_MASK,right=InputEvent.BUTTON3_DOWN_MASK;
    private boolean down,drag,two,moved;
    private InkPen pen;
    private WinTouch touch;
    private boolean nativeStroke;
    private Rectangle pixels;
    private final DesktopKeyboard keyboard;
    synchronized void text(long id,String text){
        if(!down)keyboard.send(id,new Rectangle(pixels),text);
    }
    private volatile long inkUntil;
    private long retryAt;
    private volatile long inkStatusUntil;
    private volatile String inkStatus="";
    String controlStatus(){
        return System.nanoTime()<inkStatusUntil?inkStatus:"Управление включено";
    }
    synchronized void captureBounds(Rectangle capture){
        if(!pixels.equals(capture)){reset();pixels=new Rectangle(capture);}
    }
    boolean inkVisible(){return inkUntil!=0&&System.nanoTime()<inkUntil;}
    private int startX,startY,mode;
    private long started,last;
    private double centerY,span;
    DesktopPointer(Flow owner, GraphicsDevice primary)throws AWTException{
        this(owner,new Robot(primary),
                owner.display==null?primary.getDefaultConfiguration().getBounds():owner.display.area,
                owner.display==null?DisplayTarget.primaryPixels(primary):owner.display.area,null);
    }
    DesktopPointer(Flow owner,Robot robot,Rectangle area,Rectangle pixels,WinTouch touch){
        this.owner=owner;this.robot=robot;this.area=area;this.pixels=new Rectangle(pixels);this.touch=touch;
        keyboard=new DesktopKeyboard(owner,this);
        if(robot!=null)robot.setAutoDelay(0);
        Net.work(()->{
            while(!owner.closed&&owner.pointer==null&&owner.controlApproved){
                try{Thread.sleep(40);}catch(InterruptedException e){return;}
            }
            while(!owner.closed&&owner.pointer==this&&owner.controlApproved){
                try{Thread.sleep(200);}catch(InterruptedException e){break;}
                synchronized(this){if((down||pen!=null&&pen.inRange)&&System.nanoTime()-last>1300000000L)reset();}
            }
            synchronized(this){reset();closeTouch();if(pen!=null){pen.close();pen=null;}}
        });
    }
    private void move(int x,int y){
        if(owner.display==null)robot.mouseMove(x,y);
        else owner.display.move(x,y);
    }
    private int x(float n){return area.x+Math.round(n*(area.width-1));}
    private int y(float n){return area.y+Math.round(n*(area.height-1));}
    synchronized void reset(){
        nativeStroke=false;
        if(touch!=null){
            try{touch.cancel();}catch(RuntimeException|LinkageError ex){closeTouch();}
        }
        keyboard.cancel();
        if(pen!=null)pen.cancel();
        inkUntil=0;
        if(drag)robot.mouseRelease(left);
        down=drag=two=moved=false;mode=0;
    }
    private void closeTouch(){
        if(touch!=null){try{touch.close();}finally{touch=null;}}
    }
    private void click(int button){
        robot.mousePress(button);robot.mouseRelease(button);
    }
    private void chord(int modifier,int key){
        robot.keyPress(modifier);
        try{robot.keyPress(key);robot.keyRelease(key);}finally{robot.keyRelease(modifier);}
    }
    private void zoom(int units){
        if(DesktopOS.MAC){
            for(int i=0;i<Math.abs(units);i++)chord(KeyEvent.VK_META,units>0?KeyEvent.VK_EQUALS:KeyEvent.VK_MINUS);
        }else{
            robot.keyPress(KeyEvent.VK_CONTROL);
            try{robot.mouseWheel(-units);}finally{robot.keyRelease(KeyEvent.VK_CONTROL);}
        }
    }
    synchronized void apply(Touch e){
        if(!owner.controlApproved||owner.closed||owner.paused||e.grant!=owner.grant||owner.pointer!=this)return;
        if(owner.display!=null&&!owner.display.canStream()){reset();return;}
        long now=System.nanoTime();last=now;
        if(e.kind==Touch.CANCEL||e.kind==Touch.HOME||e.kind==Touch.BACK){
            reset();
            if(e.kind==Touch.HOME){
                if(DesktopOS.MAC){robot.keyPress(KeyEvent.VK_F11);robot.keyRelease(KeyEvent.VK_F11);}
                else chord(KeyEvent.VK_WINDOWS,KeyEvent.VK_D);
            }
            if(e.kind==Touch.BACK){robot.keyPress(KeyEvent.VK_ESCAPE);robot.keyRelease(KeyEvent.VK_ESCAPE);}
            return;
        }
        int px=x(e.xy[0]),py=y(e.xy[1]);
        if(e.trackpad()){
            if(!owner.link.fastIos)return;
            if(e.kind==Touch.DRAG_MOVE||e.kind==Touch.DRAG_END){
                if(down&&drag)move(px,py);
                if(e.kind==Touch.DRAG_END)reset();
                return;
            }
            reset();move(px,py);
            switch(e.kind){
                case Touch.CLICK -> click(left);
                case Touch.RIGHT_CLICK -> click(right);
                case Touch.DRAG_START -> {robot.mousePress(left);down=drag=true;}
                case Touch.WHEEL -> robot.mouseWheel(5-e.duration);
                case Touch.ZOOM -> zoom(e.duration-5);
            }
            return;
        }
        if(e.pen()){
            if(!owner.link.penInput||(!owner.link.inkV2&&e.kind>=Touch.PEN_HOVER)||now<retryAt)return;
            try{
                if(e.kind==Touch.PEN_DOWN||e.kind==Touch.PEN_HOVER){
                    if(down||drag||(e.kind==Touch.PEN_DOWN&&pen!=null&&pen.contact))reset();
                    if(pen==null)pen=new InkPen();
                }
                if(pen!=null){
                    // The platform pen implementation uses the capture coordinate space.
                    pen.sample(e,pixels.x+Math.round(e.xy[0]*(pixels.width-1)),
                                 pixels.y+Math.round(e.xy[1]*(pixels.height-1)));
                    inkUntil=pen.inRange?now+1400000000L:0;
                    if(pen.inRange){
                        inkStatus=DesktopOS.PEN+" · "+(pen.contact?Math.round((e.duration&~Touch.ERASER)*100f/1024)+"%":"Наведение");
                        inkStatusUntil=now+1800000000L;
                    }
                }
            }catch(RuntimeException|LinkageError failure){
                if(pen!=null){pen.close();pen=null;}
                inkUntil=0;retryAt=now+250000000L;
                inkStatus=DesktopOS.PEN+" · "+failure.getMessage();
                inkStatusUntil=now+6000000000L;
                owner.status(inkStatus);
            }
            return;
        }
        if(pen!=null&&pen.contact)return;
        if(!DesktopOS.MAC&&(nativeStroke||e.kind==Touch.START&&App.pref.getBoolean("autoKeyboard",true))){
            try{
                if(e.kind==Touch.START){
                    reset();
                    if(touch==null)touch=new WinTouch();
                    nativeStroke=true;
                }
                touch.frame(e,pixels);
                down=nativeStroke=touch.active();
            }catch(RuntimeException|LinkageError ex){
                closeTouch();down=nativeStroke=false;
                String message="Сенсорный ввод недоступен: "+ex.getMessage()+". Отключите нативные касания для режима мыши.";
                if(!message.equals(inkStatus)||now>=inkStatusUntil)owner.status(message);
                inkStatus=message;inkStatusUntil=now+6000000000L;
            }
            return;
        }
        if(e.kind==Touch.START){
            reset();started=now;down=true;startX=px;startY=py;
            move(px,py);return;
        }
        if(!down)return;
        if(e.xy.length>4){reset();return;}
        if(e.kind==Touch.ADD){
            if(drag){reset();return;}
            two=true;centerY=(py+y(e.xy[3]))*.5;
            span=Math.hypot(px-x(e.xy[2]),py-y(e.xy[3]));
            move((px+x(e.xy[2]))/2,(int)centerY);return;
        }
        if(two){
            if(e.kind>=Touch.REMOVE||e.kind==Touch.UP){
                if(!moved&&now-started<550000000L)click(right);
                reset();return;
            }
            if(e.xy.length!=4)return;
            double cy=(py+y(e.xy[3]))*.5,dist=Math.hypot(px-x(e.xy[2]),py-y(e.xy[3]));
            double zoom=dist-span,scroll=cy-centerY;
            if(mode==0){
                if(Math.abs(zoom)>Math.max(14,Math.abs(scroll)*1.3))mode=2;
                else if(Math.abs(scroll)>10)mode=1;
            }
            if(mode==0)return;
            moved=true;
            int units=(int)((mode==2?zoom:scroll)/(mode==2?38:29));
            units=Math.max(-4,Math.min(4,units));if(units==0)return;
            if(mode==2){
                zoom(units);
                span+=units*38;
            }else{robot.mouseWheel(-units);centerY+=units*29;}
            return;
        }
        if(e.xy.length!=2){reset();return;}
        if(!drag&&Math.hypot(px-startX,py-startY)>Math.max(7,area.width*.005)){
            move(startX,startY);robot.mousePress(left);drag=true;
        }
        if(drag)move(px,py);
        if(e.kind==Touch.UP){
            boolean tap=!drag&&now-started<540000000L;
            if(!drag){move(startX,startY);click(tap?left:right);}
            reset();
        }
    }
}
