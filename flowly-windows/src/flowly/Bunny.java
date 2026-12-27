package ru.pereliv.flow;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;

public final class Bunny {
    static final Color BLUE=new Color(0x040961);
    static final Path2D head=new Path2D.Float();
    static {
        head.moveTo(39f,47f);
        head.lineTo(35f,33f);
        head.curveTo(32f,22f,48f,19f,50f,30f);
        head.lineTo(52f,42f);
        head.quadTo(54f,41.6f,56f,42f);
        head.lineTo(58f,30f);
        head.curveTo(60f,19f,76f,22f,73f,33f);
        head.lineTo(69f,47f);
        head.curveTo(76f,51f,80f,58f,80f,65f);
        head.curveTo(80f,77f,68f,86f,54f,86f);
        head.curveTo(40f,86f,28f,77f,28f,65f);
        head.curveTo(28f,58f,32f,51f,39f,47f);
        head.closePath();
    }
    static final Path2D eye=new Path2D.Float();
    static {
        eye.moveTo(40f,64f);
        eye.curveTo(40f,56.5f,46.5f,56.5f,46.5f,64f);
        eye.curveTo(46.5f,71.5f,40f,71.5f,40f,64f);
        eye.closePath();
    }
    static final Path2D wink=new Path2D.Float();
    static {
        wink.moveTo(57f,64f);
        wink.curveTo(60f,60f,65f,60f,68.5f,63f);
        wink.quadTo(70f,65f,67.5f,66f);
        wink.quadTo(67f,66.3f,66f,65.5f);
        wink.quadTo(63f,63f,59.5f,66.3f);
        wink.quadTo(56f,68f,57f,64f);
        wink.closePath();
    }
    static final Path2D nose=new Path2D.Float();
    static {
        nose.moveTo(52f,70f);
        nose.lineTo(56f,70f);
        nose.quadTo(58f,70f,56.6f,72f);
        nose.lineTo(55f,74.2f);
        nose.quadTo(54f,75.5f,53f,74.2f);
        nose.lineTo(51.4f,72f);
        nose.quadTo(50f,70f,52f,70f);
        nose.closePath();
    }
    static final Path2D star=new Path2D.Float();
    static {
        star.moveTo(72.5f,55f);
        star.quadTo(73f,53f,73.5f,55f);
        star.quadTo(74.5f,58f,77f,58.5f);
        star.quadTo(79f,59f,77f,59.7f);
        star.quadTo(74.5f,60.5f,73.5f,63f);
        star.quadTo(73f,65f,72.5f,63f);
        star.quadTo(71.5f,60.5f,69f,59.7f);
        star.quadTo(67f,59f,69f,58.5f);
        star.quadTo(71.5f,58f,72.5f,55f);
        star.closePath();
    }
    static void draw(Graphics graphics,double x,double y,double size,double t,Color tile,Color face,Color spark){
        draw(graphics,x,y,size,t,tile,face,spark,0);
    }
    static void draw(Graphics graphics,double x,double y,double size,double t,Color tile,Color face,Color spark,int mood){
        Graphics2D g=(Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(x,y);g.scale(size/108,size/108);
        g.setColor(tile);g.fillRoundRect(0,0,108,108,68,68);
        double bob=Math.sin(t*3);
        g.translate(0,-bob*3);g.rotate(.105*bob,54,68);
        g.setColor(face);g.fill(head);
        g.setColor(tile);g.fill(nose);
        if(mood==0||mood==1&&(t==0||Math.abs(t%2.8-.48)<.23))g.fill(wink);
        else g.fillOval(60,59,6,10);
        if(mood==2||mood==4){
            g.setStroke(new BasicStroke(2,1,1));g.drawArc(49,77,10,8,10,160);
            g.setColor(spark);g.fillOval(65,70+(int)((t%1.6)*5),4,6);g.setColor(tile);
        }
        AffineTransform saved=g.getTransform();
        g.translate(43,64);g.scale(1,.12+.88*Math.min(1,Math.abs(t%2.8-1.6)*9));g.translate(-43,-64);
        g.fill(eye);g.setTransform(saved);
        if(mood==3){
            int fy=77+(int)(bob*2);
            g.setColor(spark);g.fillRoundRect(44,fy-5,16,13,7,7);
            g.fillRoundRect(44,fy,40,22,10,10);
            g.setColor(tile);g.fillRoundRect(50,fy+5,28,2,2,2);
            g.setColor(face);g.fillOval(39,fy+5,10,10);g.fillOval(79,fy+5,10,10);
        }
        if(mood==4){
            int y0=20+(int)(3*bob);g.setColor(new Color(0xa32b25));
            g.fillOval(74,y0,26,26);g.setColor(Color.WHITE);
            g.fillRoundRect(85,y0+5,4,10,4,4);g.fillOval(85,y0+17,4,4);
        }
        double k=mood==2||mood==4?0:1+.22*Math.sin(t*5);
        g.translate(73,59);g.scale(k,k);g.translate(-73,-59);
        g.setColor(spark);g.fill(star);g.dispose();
    }
    public static void main(String[] args)throws Exception{
        BufferedImage image=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=image.createGraphics();draw(g,0,0,256,0,BLUE,Color.WHITE,new Color(0x23dcff));g.dispose();
        ImageIO.write(image,"PNG",new File(args[0]));
    }
}
