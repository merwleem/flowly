package ru.merwleem.flowly;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

final class UsbGuide extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int tile,surface,ink,muted,primary,onPrimary,accent;
    private final boolean animate;
    private final long start=SystemClock.uptimeMillis();
    private Canvas g;
    UsbGuide(Context ctx,boolean motion,int tile,int surface,int ink,int muted,int primary,int onPrimary,int accent){
        super(ctx);
        this.tile=tile;this.surface=surface;this.ink=ink;this.muted=muted;
        this.primary=primary;this.onPrimary=onPrimary;this.accent=accent;
        animate=motion;
        p.setStrokeCap(Paint.Cap.ROUND);p.setTypeface(Typeface.DEFAULT_BOLD);
        setContentDescription("На Android откройте настройки разработчика, включите отладку по USB и разрешите подключение своего ПК. Если раздел скрыт, нажмите семь раз на номер сборки.");
    }
    protected void onDraw(Canvas canvas){
        g=canvas;
        float scale=Math.min(getWidth()/326f,getHeight()/154f);
        int save=g.save();
        g.translate((getWidth()-326*scale)/2,(getHeight()-154*scale)/2);g.scale(scale,scale);
        g.clipRect(0,0,326,154);
        drawGuide(animate?(SystemClock.uptimeMillis()-start)%10800/1000f:5.7f);
        g.restoreToCount(save);g=null;
        if(animate&&isShown()&&getWindowVisibility()==VISIBLE)postInvalidateOnAnimation();
    }
    private void box(int c,float x,float y,float w,float h,float r){
        p.setColor(c);g.drawRoundRect(x,y,x+w,y+h,r,r,p);
    }
    private void line(int c,float x,float y,float u,float v,float width){
        p.setColor(c);p.setStrokeWidth(width);g.drawLine(x,y,u,v,p);
    }
    private void caption(String s,float x,float y,int size,int c,float opacity){
        p.setColor(c);p.setAlpha(Math.round(255*opacity));p.setTextSize(size);
        float width=p.measureText(s);
        if(width>184)p.setTextSize(size*184/width);
        g.drawText(s,x,y,p);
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
