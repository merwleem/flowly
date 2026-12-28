package ru.pereliv.flow;

import com.sun.jna.Pointer;
import java.awt.*;
import java.io.IOException;
import java.util.*;
import static ru.pereliv.flow.MacNative.API;

/** Coordinates shared by Quartz and AWT are points, including on Retina screens.
 * The native capture is filtered by display ID, never by its position in a list. */
final class DisplayTarget implements AutoCloseable {
    final int id;
    final Rectangle area;
    final String key;
    private Pointer owned;
    private volatile boolean closed;
    private Robot mouse;
    private record Screen(int id,Rectangle area,String key){}

    static Rectangle primaryPixels(GraphicsDevice display){
        return display.getDefaultConfiguration().getBounds();
    }
    private static Screen screen(int id){
        int[] rect=new int[4];byte[] uuid=new byte[16];
        if(id==0||API.flow_bounds(id,rect,uuid)==0||rect[2]<32||rect[3]<32)return null;
        var area=new Rectangle(rect[0],rect[1],rect[2],rect[3]);
        return new Screen(id,area,"Дисплей "+Integer.toUnsignedString(id)+" · "+HexFormat.of().formatHex(uuid));
    }
    private static java.util.List<Screen> screens(){
        var out=new ArrayList<Screen>();
        int[] ids=new int[64];
        int count=API.flow_displays(ids,ids.length);
        for(int i=0;i<count;i++){
            Screen sc=screen(ids[i]);
            if(sc!=null&&sc.id!=API.flow_primary())out.add(sc);
        }
        return out;
    }
    static Map<String,String> list(){
        var out=new LinkedHashMap<String,String>();
        for(Screen sc:screens())out.put(sc.key,sc.area.width+" × "+sc.area.height);
        return out;
    }
    static Dimension dimensions(int w,int h,int limit){
        double aspect=w>0&&h>0?Math.max(1,Math.min(2.4,w/(double)h)):16./9;
        int width=Math.min(limit,Math.max(960,w>0?w:1280))&~1;
        return new Dimension(width,(int)Math.round(width/aspect/2)*2);
    }
    static DisplayTarget open(int w,int h,boolean wired)throws IOException{
        String selection=App.pref.get("vddOutput","");
        if(!selection.isEmpty()){
            for(Screen sc:screens())if(sc.key.equals(selection))return new DisplayTarget(sc,null);
            throw new IOException("Выбранный дисплей недоступен. Проверьте менеджер мониторов и отключите видеоповтор.");
        }
        Dimension size=dimensions(w,h,App.videoLimit(wired));
        int[] id={0};
        Pointer display=API.flow_create(size.width,size.height,Math.max(60,App.monitorFPS()),id);
        if(display==null)throw new IOException("Не удалось создать виртуальный дисплей. Выберите второй экран в менеджере мониторов.");
        try{
            for(int i=0;i<40;i++){
                Screen sc=screen(id[0]);
                if(sc!=null&&id[0]!=API.flow_primary()&&sc.area.width==size.width&&sc.area.height==size.height){
                    DisplayTarget target=new DisplayTarget(sc,display);
                    display=null;return target;
                }
                Thread.sleep(100);
            }
            throw new IOException("Отдельный дисплей недоступен. Отключите видеоповтор и повторите подключение.");
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
        finally{if(display!=null)API.flow_remove(display);}
    }
    private DisplayTarget(Screen sc,Pointer display){
        id=sc.id;area=sc.area;key=sc.key;owned=display;
    }
    boolean canStream(){
        if(closed||API.flow_primary()==id)return false;
        Screen sc=screen(id);
        return sc!=null&&key.equals(sc.key)&&area.equals(sc.area)&&!closed;
    }
    boolean valid(){return canStream();}
    void move(int x,int y){
        if(closed||!area.contains(x,y))return;
        try{
            if(mouse==null){mouse=new Robot();mouse.setAutoDelay(0);}
            mouse.mouseMove(x,y);
        }catch(AWTException e){throw new IllegalStateException(e);}
    }
    public synchronized void close(){
        closed=true;
        if(owned!=null){API.flow_remove(owned);owned=null;}
    }
}
