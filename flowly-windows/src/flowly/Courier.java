package ru.pereliv.flow;

import java.awt.*;
import java.awt.geom.*;
import javax.swing.*;
import static ru.pereliv.flow.App.*;

final class Courier extends JPanel {
    private final Color white=Color.WHITE,ink=mix(PURPLE,new Color(0x101530),62),
        shade=mix(white,ink,18),blush=mix(white,bunnySpark,42),cover=mix(white,PURPLE,54),
        accent=mix(bunnySpark,PURPLE,22),halo=mix(SOFT,PURPLE,29),ground=mix(SOFT,ink,29);
    private final Path2D path=new Path2D.Double();
    private final Graphics2D[] stack=new Graphics2D[12];
    private Graphics2D g;
    private int depth;
    private final boolean moving=pref.getBoolean("motion",true);
    private final Pulse clock=new Pulse(()->{repaint();return isShowing();});
    Courier(int height){
        setOpaque(false);setPreferredSize(new Dimension(296,height));
        getAccessibleContext().setAccessibleName("Зайчик flowly несёт папку");
        addHierarchyListener(e->{if(moving&&isShowing())clock.start();else clock.stop();});
    }
    public void removeNotify(){clock.stop();super.removeNotify();}
    protected void paintComponent(Graphics graphics){
        super.paintComponent(graphics);
        draw((Graphics2D)graphics,getWidth(),getHeight(),moving?Math.floorMod(System.nanoTime(),4800000000L)/4.8e9:.06);
    }
    void draw(Graphics2D graphics,int w,int h,double t){
        g=(Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        double k=Math.min(w/306.,h/176.);
        g.translate(w*.5,h*.5);g.scale(k,k);
        scene(t);g.dispose();g=null;
    }
    private void push(double x,double y,double a,double sx,double sy){
        stack[depth++]=g;g=(Graphics2D)g.create();g.translate(x,y);g.rotate(a);g.scale(sx,sy);
    }
    private void pop(){g.dispose();g=stack[--depth];stack[depth]=null;}
    private void oval(Color c,double x,double y,double rx,double ry){
        g.setColor(c);g.fill(new Ellipse2D.Double(x-rx,y-ry,rx*2,ry*2));
    }
    private void box(Color c,double x,double y,double w,double h,double r){Artwork.rect(g,c,x,y,w,h,r);}
    private void begin(double x,double y){path.reset();path.moveTo(x,y);}
    private void edge(double x,double y){path.lineTo(x,y);}
    private void quad(double x,double y,double a,double b){path.quadTo(x,y,a,b);}
    private void solid(Color c){path.closePath();g.setColor(c);g.fill(path);}
    private void stroke(Color c,double w){g.setColor(c);g.setStroke(new BasicStroke((float)w,1,1));g.draw(path);}
    // All tracks share one phase. Four complete strides and eight footfalls in 4.8 s.
    private static final double TAU=2*Math.PI;
    private static double wave(double u){return Math.sin(TAU*u);}
    private static double frac(double u){return u-Math.floor(u);}
    private static double pulse(double u,double centre,double width){
        double x=Math.min(1,Math.abs(frac(u-centre+.5)-.5)/width);
        return (1-x*x)*(1-x*x);
    }
    private void twinkle(Color c,double x,double y,double r){
        begin(x,y-r);quad(x+r*.1,y-r*.12,x+r,y);quad(x+r*.1,y+r*.12,x,y+r);
        quad(x-r*.1,y+r*.12,x-r,y);quad(x-r*.1,y-r*.12,x,y-r);solid(c);
    }
    private void petal(Color c,double x,double y,double radius,int lobes,double u){
        for(int i=0;i<192;i++){
            double a=TAU*i/192,r=radius*(1+.07*Math.cos(lobes*a+TAU*u));
            double px=x+Math.cos(a)*r,py=y+Math.sin(a)*r;
            if(i==0)begin(px,py);else edge(px,py);
        }
        solid(c);
    }
    private void paper(double x,double y,double tilt,double k){
        push(x,y,tilt,k,k);
        box(shade,-10,-12,21,28,4);
        box(white,-11,-14,21,27,4);
        box(accent,-7,-9,7,5,1.8);
        box(ink,-7,0,13,1.8,.9);
        box(ink,-7,5,9,1.8,.9);pop();
    }
    private void foot(double step,int side){
        // The leg travels backwards in stance, then swings forward clear of the ground.
        double phase=step+(side<0?.5:0),swing=wave(phase);
        double up=Math.max(0,-wave(phase+.25));
        double x=side*13-11*swing,y=66-8.5*up*up;
        Color fur=side<0?shade:white;
        push(x,y,.23*up*swing,1,1);
        box(fur,-7,-15,14,18,7);
        oval(fur,3,0,12,7);
        oval(blush,8,1,3.8,2.4);pop();
    }
    private void ear(int side,double step){
        double bend=.19*side-.14+.105*wave(2*step-.18)+.045*side*wave(step);
        push(16*side,-16,bend,1,1+.046*wave(2*step-.24));
        box(white,-11,-44,22,52,11);
        box(blush,-5,-37,10,31,5);
        pop();
    }
    private void character(double t){
        double step=4*t,bob=wave(2*step-.25),sway=wave(step);
        double lift=2.6*bob,lean=.05*sway;
        oval(ground,1,72,35-3*bob,4.2);
        foot(step,-1);
        oval(white,-28,43+lift+2*sway,10,10);
        oval(shade,-27,46+lift+2*sway,8,7);
        foot(step,1);
        push(0,lift,lean,1,1);
        oval(shade,-2,31,25,26);
        oval(white,0,29,24,26);
        // Scarf tails trail the neck with a short delay.
        push(-12,10,.16*wave(2*step-.2),1,1);
        box(ink,-34,-2,37,9,4);
        push(0,0,-.37,1,1);box(accent,-27,-1,30,8,4);pop();pop();
        box(ink,-21,6,42,12,6);
        push(0,-11+wave(2*step-.12),-.046*sway,1,1);
        ear(-1,step);ear(1,step);
        oval(white,0,0,37,29);
        oval(blush,-19,8,5.1,2.5);oval(blush,24,8,5.1,2.5);
        double blink=pulse(t,.32,.022),wink=pulse(t,.77,.063);
        oval(ink,-11,1,3.6,Math.max(1,6.6*(1-blink)));
        if(wink>.85){
            begin(10,3);quad(15,-3,20,2);stroke(ink,3.7);
        }else oval(ink,15,1,3.6,Math.max(1,6.6*(1-Math.max(blink,wink))));
        begin(0,7);quad(-1,5,1,5);edge(6,5);quad(8,5,7,7);
        edge(4.5,10);quad(3.5,11,2.5,10);solid(ink);
        twinkle(accent,25+9*wink,-6-7*wink,5+5*wink);
        pop();
        // Both paws follow the folder as it rocks; the loose sheet moves independently.
        push(6,37+1.6*wave(2*step-.2),-.08+.055*sway,1,1);
        box(ink,-26,-16,24,13,4);box(ink,-26,-11,52,28,5);
        push(1,-5+1.5*wave(2*step-.32),.065*sway,1,1);
        box(white,-20,-9,41,20,3);box(shade,-17,-6,26,2,1);pop();
        box(ink,-26,-6,52,26,6);box(cover,-24.5,-5,49,23.5,5);
        twinkle(ink,1,6,6);
        oval(shade,-24,5,7.2,8.5);oval(white,-25,3,7,8);
        oval(shade,23,5,7.2,8.5);oval(white,24,3,7,8);
        pop();pop();
    }
    private void scene(double t){
        double wave=wave(t),bounce=wave(t*2);
        petal(halo,0,0,72+2*wave,12,t*3);
        for(int i=0;i<8;i++){
            double u=frac(i/8.-t),x=290*(u-.5),k=Math.sin(Math.PI*u);
            box(ground,x,70,15*k,2.5,1.25);
        }
        for(int i=0;i<3;i++){
            double f=frac(t*2+i/3.),x=148-296*f,k=Math.pow(Math.sin(Math.PI*f),2);
            for(int j=0;j<2;j++)box(halo,x-15*k,29+18*j+3*wave(f),30*k,5,2.5);
        }
        paper(-98+4*wave,-12+6*bounce,-.22+.12*wave,.9);
        paper(99+5*bounce,9-7*wave,.24-.12*bounce,1.08);
        twinkle(accent,-64,20+6*wave,7+2*bounce);
        twinkle(ink,-125,-44-4*bounce,6-1.6*wave);
        twinkle(ink,76,-36+5*wave,10+2*bounce);
        twinkle(accent,96,-47+3*wave,5-1.4*bounce);
        oval(ground,-71,-45+4*bounce,3,3);
        oval(ground,126,37-4*bounce,3,3);
        push(4*wave,0,0,1,1);character(t);pop();
    }
}
