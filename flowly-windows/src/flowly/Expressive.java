package ru.pereliv.flow;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import javax.swing.*;
import static ru.pereliv.flow.App.*;

/** The navigation surface stays mounted as the content underneath it changes. */
final class Expressive {
    private static Graphics2D smooth(Graphics graphics){
        Graphics2D g=(Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
        return g;
    }
    static final class Navigation extends JPanel {
        final JButton[] items=new JButton[4];
        double at,from;
        int selected;
        long started;
        final Pulse tick=new Pulse(this::animate);
        Navigation(App app){
            super(new GridLayout(1,4,0,0));setOpaque(false);pad(this,5,5);
            String[] labels={"Экран","Файлы","Устройства","Настройки"};
            for(int i=0;i<4;i++){
                int id=i;
                JButton b=items[i]=new JButton(labels[i],Artwork.tab(i));
                b.setBorder(BorderFactory.createEmptyBorder(11,7,11,7));
                b.setContentAreaFilled(false);b.setOpaque(false);b.setFont(font(14,true));
                b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));b.setIconTextGap(7);
                b.addActionListener(e->{if(app.job==null&&app.tab!=id)app.home(id);});
                add(b);
            }
            setPreferredSize(new Dimension(562,58));
        }
        void select(int page){
            from=at;selected=page;started=System.nanoTime();tick.stop();
            if(pref.getBoolean("motion",true)&&at!=page)tick.start();else at=page;
            for(int i=0;i<4;i++){
                items[i].setSelected(i==page);
                items[i].setToolTipText(items[i].getText());
            }
            colors();
        }
        void colors(){
            for(int i=0;i<4;i++){
                boolean on=Math.abs(i-at)<.48;
                items[i].setForeground(on?onPrimary:INK);items[i].setBackground(on?PURPLE:surface);
            }
            repaint();
        }
        boolean animate(){
            double t=Math.min(1,(System.nanoTime()-started)/390000000.);
            at=selected+(from-selected)*Math.pow(1-t,3)*Math.cos(4.5*t);
            at=Math.max(0,Math.min(3,at));colors();return t<1;
        }
        protected void paintComponent(Graphics graphics){
            Graphics2D g=smooth(graphics);
            int w=getWidth(),h=getHeight();
            Artwork.rect(g,surface,0,0,w,h,h/2.);
            double step=(w-10)/4.,s=Math.abs(Math.sin(at*Math.PI));
            Artwork.rect(g,PURPLE,5+at*step-6*s,5+2*s,step+12*s,h-10-4*s,24-9*s);
            g.dispose();
        }
    }

    static JButton choice(String title,String detail,boolean cable,Runnable run){
        JButton b=button("",cable?SOFT:PURPLE,cable?INK:onPrimary,run);
        b.getAccessibleContext().setAccessibleName(title+" · "+detail);
        b.setPreferredSize(new Dimension(275,92));b.setLayout(new BorderLayout(15,0));
        b.setMargin(new Insets(10,14,10,14));
        JComponent symbol=new JComponent(){
            protected void paintComponent(Graphics graphics){
                Graphics2D g=smooth(graphics);
                g.translate(getWidth()/2.,getHeight()/2.);
                Color fg=b.getForeground();
                Artwork.bloom(g,mix(b.getBackground(),fg,15),0,0,23,cable?8:12,.3);
                g.setStroke(new BasicStroke(2.2f,1,1));g.setColor(fg);
                if(cable){
                    g.drawRoundRect(-7,-6,14,11,5,5);g.drawLine(-4,-6,-4,-11);g.drawLine(4,-6,4,-11);
                    g.drawLine(0,5,0,8);g.drawArc(0,4,8,8,180,180);g.drawLine(8,8,8,7);
                }else{
                    for(int r:new int[]{7,12,17})g.drawArc(-r,7-r,2*r,2*r,48,84);
                    g.fillOval(-2,6,4,4);
                }
                g.dispose();
            }
        };
        symbol.setPreferredSize(new Dimension(52,52));b.add(symbol,BorderLayout.WEST);
        JPanel copy=col();copy.add(Box.createVerticalGlue());
        App.add(copy,label(title,20,b.getForeground()),0);
        App.add(copy,label(detail,13,b.getForeground()),2);copy.add(Box.createVerticalGlue());
        b.add(copy);b.add(label("›",24,b.getForeground()),BorderLayout.EAST);return b;
    }

    static final class Switch extends JCheckBox {
        double pos;
        final Pulse tick=new Pulse(this::step);
        Switch(String title,boolean value){
            super(title,value);pos=value?1:0;setIcon(new Icon(){
                public int getIconWidth(){return 46;}
                public int getIconHeight(){return 30;}
                public void paintIcon(Component c,Graphics gg,int x,int y){
                    Graphics2D g=smooth(gg);g.translate(x+1,y+3);
                    int n=(int)(pos*100);
                    Artwork.rect(g,mix(mix(surface,INK,22),PURPLE,n),0,0,42,24,12);
                    double radius=7+2*pos;
                    g.setColor(mix(FAINT,onPrimary,n));
                    g.fill(new Ellipse2D.Double(12+18*pos-radius,12-radius,2*radius,2*radius));g.dispose();
                }
            });
            setIconTextGap(10);setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addItemListener(e->{if(pref.getBoolean("motion",true))tick.start();else{pos=isSelected()?1:0;repaint();}});
        }
        boolean step(){
            double end=isSelected()?1:0;pos+=(end-pos)*.28;
            if(Math.abs(end-pos)<.01)pos=end;
            repaint();return pos!=end;
        }
    }

    static final class Mascot extends JComponent {
        final int mood;
        long start=System.nanoTime();
        final Pulse animation=new Pulse(()->{repaint();return isShowing();});
        boolean inFlight;
        static final Path2D dropPath=new Path2D.Float();
        static {
            dropPath.moveTo(0,-6);dropPath.curveTo(-1,-4,-4.5,0,-4.5,2);
            dropPath.curveTo(-4.5,8,4.5,8,4.5,2);dropPath.curveTo(4.5,0,1,-4,0,-6);
        }
        static void goodbye(Graphics graphics,double x,double y,double size,double t,float tile,float alpha){
            if(alpha<=0)return;
            Graphics2D g=smooth(graphics);
            g.translate(x,y);g.scale(size/108,size/108);
            g.setComposite(AlphaComposite.SrcOver.derive(alpha*tile));
            g.setColor(mix(bunnyTile,new Color(0x102045),45));g.fillRoundRect(0,0,108,108,68,68);
            g.setComposite(AlphaComposite.SrcOver.derive(alpha));
            double bob=Math.sin(t*Math.PI/1.9);
            g.translate(0,-1.7*bob);g.rotate(Math.toRadians(-4+2*bob),54,64);
            g.setColor(Color.WHITE);g.fill(Bunny.head);
            g.setColor(new Color(0x172546));g.fill(Bunny.eye);g.fill(Bunny.nose);
            float k=Farewell.wink(t);
            g.fill(new Ellipse2D.Double(60,59+4.7*k,6,10-9.4*k));
            g.setComposite(AlphaComposite.SrcOver.derive(k*alpha));g.fill(Bunny.wink);
            g.setComposite(AlphaComposite.SrcOver.derive(alpha));g.setStroke(new BasicStroke(2,1,1));
            g.drawArc(49,77,10,8,20,140);
            float u=Farewell.drop(t),a=Farewell.opacity(t);
            g.translate(68+4*u,68+21*u*u);g.scale(.65+.35*a,.68+.42*a);
            g.setComposite(AlphaComposite.SrcOver.derive(a*alpha));
            g.setColor(new Color(0x249eee));g.fill(dropPath);
            g.setColor(new Color(255,255,255,210));g.fill(new Ellipse2D.Double(-2.6,0,2,2));
            g.dispose();
        }
        Mascot(int reaction,int size){
            mood=reaction;
            setPreferredSize(new Dimension(size,size));setMaximumSize(getPreferredSize());
            addHierarchyListener(e->{if(isShowing()&&pref.getBoolean("motion",true))animation.start();else animation.stop();});
        }
        protected void paintComponent(Graphics g){
            int d=Math.min(getWidth(),getHeight());
            double t=pref.getBoolean("motion",true)?(System.nanoTime()-start)*1e-9:0;
            if(inFlight)return;
            if(mood==2)goodbye(g,0,0,d,t==0?.76:t,1,1);
            else Bunny.draw(g,0,0,d,t,bunnyTile,bunnyFace,bunnySpark,mood);
        }
    }

    /** Video occupies the entire stage. Drag the handle, never forward toolbar input. */
    static final class Stage extends JLayeredPane {
        final App app;
        final Flow flow;
        final JPanel dock=card(surface);
        final JLabel metrics=label("",13,Color.WHITE);
        final Timer timer=new Timer(500,e->sample());
        double x=pref.getDouble("dockX",.5),y=pref.getDouble("dockY",.96);
        long last,painted;
        int fps;
        boolean compact;
        Stage(App a,Flow f){
            app=a;flow=f;add(a.canvas,DEFAULT_LAYER);
            dock.setLayout(new BorderLayout(4,0));pad(dock,5,7);
            JComponent handle=new JComponent(){
                @Override protected void paintComponent(Graphics graphics){
                    Graphics2D g=smooth(graphics);
                    g.setColor(FAINT);
                    for(int i=-1;i<=1;i++)
                        g.fill(new Ellipse2D.Double(getWidth()*.5-2,getHeight()*.5+i*6.5-2,4,4));
                    g.dispose();
                }
            };
            handle.setPreferredSize(new Dimension(32,38));
            handle.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));handle.setToolTipText("Перетащите панель");
            MouseAdapter drag=new MouseAdapter(){
                Point origin;
                public void mousePressed(MouseEvent e){origin=SwingUtilities.convertPoint(handle,e.getPoint(),dock);}
                public void mouseDragged(MouseEvent e){
                    if(origin==null)return;
                    Point p=SwingUtilities.convertPoint(handle,e.getPoint(),Stage.this);
                    x=clamp((p.x-origin.x)/(double)Math.max(1,getWidth()-dock.getWidth()));
                    y=clamp((p.y-origin.y)/(double)Math.max(1,getHeight()-dock.getHeight()));
                    doLayout();repaint();
                }
                public void mouseReleased(MouseEvent e){pref.putDouble("dockX",x);pref.putDouble("dockY",y);}
            };
            handle.addMouseListener(drag);handle.addMouseMotionListener(drag);dock.add(handle,BorderLayout.WEST);
            a.bar.setVisible(true);dock.add(a.bar);
            JButton fold=button("−",SOFT,INK,()->{});
            fold.setToolTipText("Свернуть или раскрыть панель");
            fold.setMargin(new Insets(7,11,7,11));
            fold.addActionListener(e->{compact=!compact;a.bar.setVisible(!compact);fold.setText(compact?"+":"−");revalidate();repaint();});
            dock.add(fold,BorderLayout.EAST);
            add(dock,PALETTE_LAYER);add(metrics,MODAL_LAYER);
            metrics.setBorder(BorderFactory.createEmptyBorder(7,12,7,12));
            metrics.setOpaque(true);metrics.setBackground(new Color(0x191b25));
            metrics.setVisible(pref.getBoolean("streamStats",false));
            last=System.nanoTime();painted=a.canvas.painted;
        }
        static double clamp(double n){return Math.max(0,Math.min(1,n));}
        public void addNotify(){super.addNotify();if(metrics.isVisible())timer.start();}
        public void removeNotify(){timer.stop();super.removeNotify();}
        void sample(){
            long now=System.nanoTime(),elapsed=now-last;
            if(elapsed>=950000000L){
                fps=(int)Math.round((app.canvas.painted-painted)*1e9/elapsed);
                last=now;painted=app.canvas.painted;
            }
            metrics.setText(flow.link.stats.label(fps));doLayout();
        }
        public void doLayout(){
            int w=getWidth(),h=getHeight();app.canvas.setBounds(0,0,w,h);
            int dw=Math.min(w,dock.getPreferredSize().width),dh=dock.getPreferredSize().height;
            if(!compact&&dw<dock.getPreferredSize().width)dh+=app.bar.getPreferredSize().height;
            dock.setBounds((int)((w-dw)*x),Math.max(0,(int)((h-dh)*y)),dw,dh);
            Dimension size=metrics.getPreferredSize();
            metrics.setBounds(14,dock.getY()<54?h-size.height-14:14,size.width,size.height);
        }
    }
}
