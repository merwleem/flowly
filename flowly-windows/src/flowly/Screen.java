package ru.pereliv.flow;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;

final class Screen extends JPanel {
    final App app;
    record Picture(BufferedImage image,int turns){}
    volatile Picture frame;
    long painted;
    private BufferedImage lastPainted;
    boolean held;
    float x,y;
    int sizing=App.pref.getInt("screenFit",0);
    long last;
    final Timer refresh=new Timer(110,e->move());
    void present(Flow f,BufferedImage image,int turns){
        if(app.job!=f)return;
        frame=new Picture(image,turns);repaint();
    }
    Rectangle area(){return area(frame);}
    Rectangle area(Picture picture){
        if(picture==null)return new Rectangle();
        BufferedImage im=picture.image();
        boolean side=(picture.turns()&1)!=0;
        int[] sz=ScreenFit.size(getWidth(),getHeight(),side?im.getHeight():im.getWidth(),side?im.getWidth():im.getHeight(),sizing);
        int w=sz[0],h=sz[1];
        return new Rectangle((getWidth()-w)/2,(getHeight()-h)/2,w,h);
    }
    protected void paintComponent(Graphics g){
        super.paintComponent(g);
        Picture picture=frame;
        if(picture==null)return;
        Rectangle r=area(picture);
        Flow current=app.job;
        ((Graphics2D)g).setRenderingHint(RenderingHints.KEY_INTERPOLATION,
            current!=null&&current.media.fast?RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR:RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        BufferedImage currentFrame=picture.image();
        if(currentFrame!=lastPainted)painted++;
        lastPainted=currentFrame;
        int turns=picture.turns();
        if(turns==0)g.drawImage(currentFrame,r.x,r.y,r.width,r.height,null);
        else{
            // ReplayKit describes the physical orientation separately from
            // the compressed pixels. Rotate during painting, without a new bitmap.
            Graphics2D rotated=(Graphics2D)g.create();
            rotated.translate(r.x+(turns<=2?r.width:0),r.y+(turns>=2?r.height:0));
            rotated.rotate(turns*Math.PI*.5);
            boolean side=(turns&1)!=0;
            rotated.drawImage(currentFrame,0,0,side?r.height:r.width,side?r.width:r.height,null);
            rotated.dispose();
        }
    }
    void position(MouseEvent e){
        Rectangle r=area();if(r.isEmpty())return;
        x=Math.min(1,Math.max(0,(e.getX()-r.x)/(float)r.width));
        y=Math.min(1,Math.max(0,(e.getY()-r.y)/(float)r.height));
    }
    void move(){
        Flow f=app.job;if(!held||f==null||f.grant==0){release();return;}
        long now=System.currentTimeMillis();f.touch(Touch.MOVE,(int)Math.min(24,Math.max(1,now-last)),x,y);last=now;
    }
    void clearFrame(){frame=null;lastPainted=null;}
    void release(){
        if(held&&app.job!=null)app.job.touch(Touch.UP,8,x,y);
        held=false;refresh.stop();
    }
    final Pulse wheel=new Pulse(this::wheelFrame);
    Flow scrolling;
    long wheelGrant,wheelLast;
    double pending;
    float wheelY;
    void finishWheel(){
        if(scrolling!=null&&scrolling.grant==wheelGrant)
            scrolling.touch(Touch.UP,12,.5f,wheelY);
        scrolling=null;pending=0;wheel.stop();
    }
    void scroll(double delta){
        Flow f=app.job;
        if(f==null||held||f.grant==0||delta==0)return;
        if(scrolling!=f||wheelGrant!=f.grant||pending*delta<0)finishWheel();
        pending=Math.max(-.9,Math.min(.9,pending+delta));
        if(scrolling==null){
            scrolling=f;wheelGrant=f.grant;wheelLast=System.nanoTime();
            wheelY=delta<0?.74f:.26f;
            f.touch(Touch.START,1,.5f,wheelY);wheel.start();
        }
    }
    boolean wheelFrame(){
        Flow f=scrolling;
        if(f==null||app.job!=f||f.closed||wheelGrant!=f.grant||!isShowing()){
            finishWheel();return false;
        }
        long now=System.nanoTime();
        int dt=(int)Math.max(1,Math.min(48,(now-wheelLast)/1000000));wheelLast=now;
        double step=pending*(-Math.expm1(-dt/57.0));
        if(wheelY+step<.08||wheelY+step>.92){
            f.touch(Touch.UP,10,.5f,wheelY);wheelY=step<0?.74f:.26f;
            f.touch(Touch.START,1,.5f,wheelY);
        }
        wheelY+=step;pending-=step;
        f.touch(Touch.MOVE,dt,.5f,wheelY);
        if(Math.abs(pending)<.002){finishWheel();return false;}
        return true;
    }
    void swipe(float dx,float dy){
        finishWheel();
        Flow f=app.job;if(f!=null&&!held)f.touch(Touch.STROKE,165,.5f-dx,.5f-dy,.5f+dx,.5f+dy);
    }
    void key(String name,Runnable r){
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(name),name);
        getActionMap().put(name,new AbstractAction(){public void actionPerformed(ActionEvent e){if(isShowing()&&app.job!=null)r.run();}});
    }
    Screen(App ui){
        app=ui;setBackground(new Color(0x100e18));setFocusable(true);
        MouseAdapter m=new MouseAdapter(){
            public void mousePressed(MouseEvent e){
                finishWheel();requestFocusInWindow();
                if(app.job==null||app.job.grant==0||!area().contains(e.getPoint()))return;
                if(SwingUtilities.isRightMouseButton(e)){app.job.touch(Touch.BACK,0);return;}
                position(e);held=true;last=System.currentTimeMillis();app.job.touch(Touch.START,1,x,y);refresh.start();
            }
            public void mouseDragged(MouseEvent e){if(held){position(e);if(System.currentTimeMillis()-last>=8)move();}}
            public void mouseReleased(MouseEvent e){if(held){position(e);release();}}
            public void mouseWheelMoved(MouseWheelEvent e){if(area().contains(e.getPoint()))scroll(-.18*e.getPreciseWheelRotation());}
        };
        addMouseListener(m);addMouseMotionListener(m);addMouseWheelListener(m);
        addFocusListener(new FocusAdapter(){public void focusLost(FocusEvent e){finishWheel();release();}});
        key("BACK_SPACE",()->app.job.touch(Touch.BACK,0));key("HOME",()->app.job.touch(Touch.HOME,0));
        key("UP",()->swipe(0,.18f));key("DOWN",()->swipe(0,-.18f));key("RIGHT",()->swipe(-.18f,0));key("LEFT",()->swipe(.18f,0));
        key("F11",app::maximize);key("ESCAPE",()->{if(app.max)app.maximize();});
    }
}
