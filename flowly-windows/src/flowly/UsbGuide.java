package ru.pereliv.flow;

import java.awt.*;
import java.awt.geom.Line2D;
import javax.swing.JPanel;
import static ru.pereliv.flow.App.*;

final class UsbGuide extends JPanel {
    private final Color tile=SOFT,ink=INK,muted=FAINT,primary=PURPLE,accent=bunnySpark;
    private final boolean animate=pref.getBoolean("motion",true);
    private final Pulse clock=new Pulse(()->{repaint();return true;});
    private final long start=System.nanoTime();
    private Graphics2D g;
    UsbGuide(){
        setOpaque(false);setPreferredSize(new Dimension(326,184));
        getAccessibleContext().setAccessibleName("Включите отладку по USB в настройках разработчика Android и разрешите подключение своего ПК.");
        addHierarchyListener(e->{if(animate&&isShowing())clock.start();else clock.stop();});
    }
    public void removeNotify(){clock.stop();super.removeNotify();}
    protected void paintComponent(Graphics graphics){
        super.paintComponent(graphics);
        g=(Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        double scale=Math.min(getWidth()/326.,getHeight()/154.);
        g.translate((getWidth()-326*scale)/2,(getHeight()-154*scale)/2);g.scale(scale,scale);
        g.clipRect(0,0,326,154);
        drawGuide(animate?(System.nanoTime()-start)%10800000000L/1e9f:5.7f);
        g.dispose();g=null;
    }
    private void box(Color c,float x,float y,float w,float h,float r){
        Artwork.rect(g,c,x,y,w,h,r);
    }
    private void line(Color c,float x,float y,float u,float v,float width){
        g.setColor(c);g.setStroke(new BasicStroke(width,1,1));g.draw(new Line2D.Float(x,y,u,v));
    }
    private void caption(String s,float x,float y,int size,Color c,float opacity){
        g.setColor(c);g.setComposite(AlphaComposite.SrcOver.derive(opacity));
        g.setFont(font(size,true));
        int width=g.getFontMetrics().stringWidth(s);
        if(width>184)g.setFont(g.getFont().deriveFont(size*184f/width));
        g.drawString(s,x,y);
    }

    private static final String[] title={"Настройки","Для разработчиков","Подключение"};
    private static final String[] first={"Нажмите 7 раз","Включите","Разрешите отладку"};
    private static final String[] second={"на номер сборки","отладку по USB","для своего ПК"};
    private static float smooth(float u){
        u=Math.max(0,Math.min(1,u));return u*u*(3-2*u);
    }
    private void drawGuide(float time){
        int step=(int)(time/3.6f)%3;
        float t=time%3.6f;
        float show=smooth(t/.32f)*smooth((3.6f-t)/.32f);
        float enabled=step==0?0:step==1?smooth((t-1.08f)/.46f):1;
        float plug=step==2?smooth((t-.35f)/.65f)*smooth((3.6f-t)/.45f):0;
        float pulse=(float)Math.sin(time*Math.PI/1.8);
        box(tile,0,0,326,154,31);
        box(accent,17,28+pulse*3,87,87,44);
        box(ink,28,12,71,118,16);
        box(surface,32,16,63,110,12);
        box(ink,55,20,17,3,2);
        box(muted,39,33,38,4,2);
        box(tile,39,41,26,3,2);
        box(tile,37,52,53,25,8);
        if(step==0){
            int taps=Math.min(7,(int)(Math.max(0,t-.42f)/.33f));
            for(int j=0;j<7;j++)box(j<taps?primary:muted,40+j*7,62,5,5,3);
            float hit=(t-.42f)/.33f;
            if(hit>0&&hit<7){
                float r=3+6*(1-hit%1);
                box(primary,65-r,74-r,2*r,2*r,r);
            }
        }else{
            box(ink,41,62,13,4,2);
            box(enabled>.48?primary:muted,58,56,29,17,9);
            float k=enabled;
            if(step==1&&t>1.5f)k+=.1f*(float)(Math.sin((t-1.5)*12)*Math.exp(-(t-1.5)*6));
            box(enabled>.48?onPrimary:surface,61+12*k,59,11,11,6);
        }
        box(tile,39,86,42,4,2);
        box(tile,39,96,23,4,2);
        box(muted,55,119,17,2,1);
        if(plug>0){
            float y=130+25*(1-plug);
            box(ink,61,y+8,5,25,2);
            box(primary,55,y,17,13,4);
            float ok=smooth((t-1.2f)/.42f)*show;
            if(ok>0){
                box(primary,92-17*ok,94-17*ok,34*ok,34*ok,17*ok);
                line(onPrimary,92-7*ok,94,92-2*ok,94+5*ok,3*ok);
                line(onPrimary,92-2*ok,94+5*ok,92+8*ok,94-5*ok,3*ok);
            }
        }
        for(int i=0,x=123;i<3;i++){
            int length=i==step?31:9;
            box(i==step?primary:muted,x,120,length,6,3);x+=length+6;
        }
        float x=123+9*(1-show);
        if(show>0){
            caption(title[step],x,43,14,primary,show);
            caption(first[step],x,75,18,ink,show);
            caption(second[step],x,97,18,ink,show);
        }
    }
}
