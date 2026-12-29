package ru.pereliv.flow;

import com.formdev.flatlaf.FlatLightLaf;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.security.MessageDigest;
import javax.swing.*;
import javax.swing.border.*;
import static ru.pereliv.flow.Net.*;

public final class App extends JFrame {
    static Color BG=new Color(0xf7f5ff),INK=new Color(0x261e3c),FAINT=new Color(0x6a627e),PURPLE=new Color(0x5641bd),SOFT=new Color(0xe9e3ff),LIME=new Color(0xd1f690),WHITE=Color.WHITE,RED=new Color(0xffddd8);
    final Screen canvas=new Screen(this);
    final JCheckBox audio=new Expressive.Switch("Передавать звук компьютера",false);
    final JLabel status=label("Выберите способ подключения",14,FAINT);
    final JTextField pin=new JTextField(),ip=new JTextField();
    final JPanel root=new JPanel(new BorderLayout()),body=new MotionPane(),bar=row();
    final JLabel caption=label("",15,INK);
    final JButton remember=button("Доверять",SOFT,INK,this::remember);
    final JButton mute=button("Звук",SOFT,INK,()->toggleAudio());
    volatile Flow job;
    boolean max,listening;
    int tab;
    volatile DatagramSocket listener;
    final Map<Path,Long> seen=new ConcurrentHashMap<>();
    static Font font(int n,boolean bold){return new Font(DesktopOS.MAC?Font.SANS_SERIF:"Segoe UI",bold?Font.BOLD:Font.PLAIN,n);}
    static JLabel label(String s,int size,Color c){
        JLabel l=new JLabel(s);l.putClientProperty("html.disable",true);l.setFont(font(size,size>=19));l.setForeground(c);return l;
    }
    static void pad(JComponent c,int y,int x){c.setBorder(new EmptyBorder(y,x,y,x));}
    static JPanel row(){JPanel p=new JPanel(new FlowLayout(FlowLayout.LEFT,7,5));p.setOpaque(false);return p;}
    static JPanel col(){JPanel p=new JPanel();p.setOpaque(false);p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));return p;}
    static void add(JPanel p,JComponent c,int gap){
        if(gap>0)p.add(Box.createVerticalStrut(gap));
        c.setAlignmentX(0);c.setMaximumSize(new Dimension(2000,c.getPreferredSize().height));p.add(c);
    }
    static final class GlidePane extends JScrollPane {
        double target,position;
        long last;
        final Pulse glide=new Pulse(this::step);
        GlidePane(Component view){
            super(view);
            getVerticalScrollBar().addAdjustmentListener(e->{
                if(e.getValueIsAdjusting()||e.getValue()!=Math.round(position))glide.stop();
            });
        }
        protected void processMouseWheelEvent(MouseWheelEvent e){
            if(!pref.getBoolean("motion",true)||e.isShiftDown()||!getVerticalScrollBar().isVisible()){
                super.processMouseWheelEvent(e);return;
            }
            JScrollBar b=getVerticalScrollBar();
            double dy=e.getPreciseWheelRotation()*(e.getScrollType()==MouseWheelEvent.WHEEL_BLOCK_SCROLL
                ? b.getBlockIncrement() : e.getScrollAmount()*b.getUnitIncrement());
            if(!glide.isRunning()){
                position=target=b.getValue();last=System.nanoTime();
            }
            if((target-position)*dy<0)target=position;
            target=Math.max(b.getMinimum(),Math.min(b.getMaximum()-b.getVisibleAmount(),target+dy));
            e.consume();glide.start();
        }
        boolean step(){
            if(!isShowing())return false;
            JScrollBar b=getVerticalScrollBar();
            long now=System.nanoTime();
            target=Math.min(target,b.getMaximum()-b.getVisibleAmount());
            position+=(target-position)*(-Math.expm1(-(now-last)/53e6));last=now;
            boolean more=Math.abs(target-position)>.45;
            if(!more)position=target;
            b.setValue((int)Math.round(position));return more;
        }
        public void removeNotify(){glide.stop();super.removeNotify();}
    }
    static final class MotionPane extends JPanel {
        long start;
        java.awt.image.BufferedImage previous;
        void rememberPage(){
            previous=null;
            if(!isShowing()||!pref.getBoolean("motion",true)||getWidth()<1||getHeight()<1)return;
            int w=Math.min(1536,getWidth()),h=Math.min(1024,getHeight());
            previous=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D g=previous.createGraphics();
            g.scale(w/(double)getWidth(),h/(double)getHeight());g.setColor(BG);
            g.fillRect(0,0,getWidth(),getHeight());super.paintChildren(g);g.dispose();
        }
        int direction;
        double p=1;
        final Pulse timer=new Pulse(()->{
            p=Math.min(1,(System.nanoTime()-start)/360000000.);
            if(p>=1)previous=null;repaint();return p<1;
        });
        MotionPane(){super(new BorderLayout());}
        void enter(int dir){
            timer.stop();p=1;clearTransition();
            if(!pref.getBoolean("motion",true))return;
            start=System.nanoTime();p=0;direction=dir;timer.start();
        }
        java.awt.image.BufferedImage frost;
        java.awt.image.BufferedImage outgoing;
        long transitionStart;
        boolean opening;
        Expressive.Mascot landing;
        void clearTransition(){
            fade.stop();frost=null;outgoing=null;
            if(landing!=null){
                landing.inFlight=false;landing.repaint();landing=null;
            }
        }
        final Pulse fade=new Pulse(()->{
            double duration=landing==null?.46:Farewell.END;
            if(!isShowing()||(System.nanoTime()-transitionStart)*1e-9>=duration)clearTransition();
            else if(landing!=null&&System.nanoTime()>=transitionStart){
                outgoing=null;frost=null;
            }
            repaint();return frost!=null||landing!=null;
        });
        java.awt.image.BufferedImage snapshot(int max){
            double scale=Math.min(1,max/(double)Math.max(getWidth(),getHeight()));
            int w=Math.max(1,(int)Math.round(getWidth()*scale)),h=Math.max(1,(int)Math.round(getHeight()*scale));
            var image=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D g=image.createGraphics();
            g.setColor(BG);g.fillRect(0,0,w,h);
            g.scale(w/(double)getWidth(),h/(double)getHeight());super.paintChildren(g);g.dispose();
            return image;
        }
        void transition(boolean connect,Expressive.Mascot target,java.awt.image.BufferedImage last){
            clearTransition();timer.stop();p=1;previous=null;
            if(!pref.getBoolean("motion",true)||!isShowing()||getWidth()<2||getHeight()<2)return;
            if(!connect&&target!=null&&target.isShowing()){
                landing=target;target.inFlight=true;
            }
            outgoing=landing==null?null:last;
            var sample=outgoing!=null?outgoing:snapshot(600);
            int w=sample.getWidth(),h=sample.getHeight();
            double ratio=Math.min(1,600./Math.max(w,h));
            w=Math.max(1,(int)(w*ratio));h=Math.max(1,(int)(h*ratio));
            frost=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D brush=frost.createGraphics();
            brush.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            brush.drawImage(sample,0,0,w,h,null);brush.dispose();
            SoftFocus.blur(((java.awt.image.DataBufferInt)frost.getRaster().getDataBuffer()).getData(),w,h,Math.max(3,Math.max(w,h)/42));
            opening=connect;transitionStart=System.nanoTime()+(outgoing!=null?510000000L:0L);
            if(landing!=null)landing.start=transitionStart;
            fade.start();
        }
        protected void paintChildren(Graphics graphics){
            if(frost==null&&landing==null){paintPage(graphics);return;}
            super.paintChildren(graphics);
            if(landing!=null){
                double t=(System.nanoTime()-transitionStart)*1e-9;
                if(outgoing!=null&&t<0){
                    Graphics2D g=(Graphics2D)graphics.create();
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(outgoing,0,0,getWidth(),getHeight(),null);
                    g.setComposite(AlphaComposite.SrcOver.derive(Farewell.ease(t,-.51,-.12)));
                    g.drawImage(frost,0,0,getWidth(),getHeight(),null);
                    g.setComposite(AlphaComposite.SrcOver.derive(Farewell.ease(t,-.49,0)));
                    g.setColor(new Color(0x060d1f));g.fillRect(0,0,getWidth(),getHeight());g.dispose();
                    return;
                }
                outgoing=null;
                if(landing.isShowing()){
                    Point end=SwingUtilities.convertPoint(landing,0,0,this);
                    paintFarewell(graphics,getWidth(),getHeight(),frost,end,landing.getWidth(),
                        (System.nanoTime()-transitionStart)*1e-9);
                }
                return;
            }
            double t=Math.min(1,(System.nanoTime()-transitionStart)/460000000.);
            double u=t*t*(3-2*t);
            Graphics2D g=(Graphics2D)graphics.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int x=(int)(getWidth()*.045*(opening?u:1-u)),y=(int)(getHeight()*.045*(opening?u:1-u));
            g.setComposite(AlphaComposite.SrcOver.derive((float)(1-u)));
            g.drawImage(frost,-x,-y,getWidth()+2*x,getHeight()+2*y,null);
            g.setComposite(AlphaComposite.SrcOver.derive((float)(.28*(1-u))));
            g.setColor(SOFT);g.fillRect(0,0,getWidth(),getHeight());g.dispose();
        }
        static void paintFarewell(Graphics graphics,int w,int h,java.awt.image.BufferedImage sample,Point end,int d,double t){
            Graphics2D g=(Graphics2D)graphics.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            float reveal=Farewell.reveal(t),slide=Farewell.slide(t);

            g.setComposite(AlphaComposite.SrcOver.derive(Farewell.dim(t)));
            g.setColor(new Color(0x060d1f));g.fillRect(0,0,w,h);
            double size=Math.min(242,Math.min(w,h)*.54)*Farewell.zoom(t)*(1-slide)+slide*d;
            double x=(w-size)*.5+(end.x+(d-w)*.5)*slide;
            double y=(h-size)*.5+(end.y+(d-h)*.5)*slide-26*4*slide*(1-slide);
            Expressive.Mascot.goodbye(g,x,y,size,t,slide,Farewell.arrive(t));
            g.dispose();
        }
        private void paintPage(Graphics graphics){
            if(p>=1){super.paintChildren(graphics);return;}
            Graphics2D g=(Graphics2D)graphics.create();double k=Math.pow(1-p,3);
            if(previous!=null){
                g.setComposite(AlphaComposite.SrcOver.derive((float)k));
                g.drawImage(previous,(int)(-direction*55*(1-k)),0,getWidth(),getHeight(),null);
            }
            double spring=Math.exp(-5*p)*Math.cos(8*p)*(1-p);
            if(previous!=null){
                double inset=getWidth()*.19*k,arc=84*k;
                g.clip(new java.awt.geom.RoundRectangle2D.Double(direction>0?inset:0,0,
                    getWidth()-inset,getHeight(),arc,arc));
            }
            double scale=1-.032*spring;
            g.translate(direction*36*spring+getWidth()*(1-scale)/2,10*spring+getHeight()*(1-scale)/2);
            g.scale(scale,scale);g.setComposite(AlphaComposite.SrcOver.derive((float)(1-(previous==null?.62:1)*k)));
            super.paintChildren(g);g.dispose();
        }
    }
    static final class MotionButton extends JButton {
        double zoom=1,target=1;
        final Pulse motion=new Pulse(()->{
            zoom+=(target-zoom)*.32;
            if(Math.abs(target-zoom)<.001)zoom=target;
            repaint();return zoom!=target;
        });
        MotionButton(String title){
            super(title);setRolloverEnabled(true);
            getModel().addChangeListener(e->{
                target=!pref.getBoolean("motion",true)?1:getModel().isPressed()?.94:getModel().isRollover()?.978:1;
                if(!motion.isRunning()&&target!=zoom)motion.start();
            });
        }
        public void paint(Graphics graphics){
            Graphics2D g=(Graphics2D)graphics.create();g.translate(getWidth()*(1-zoom)/2,getHeight()*(1-zoom)/2);
            g.scale(zoom,zoom);super.paint(g);g.dispose();
        }
    }
    static JButton button(String name,Color bg,Color fg,Runnable r){
        JButton b=new MotionButton(name);b.setBackground(bg);b.setForeground(fg);b.setFont(font(15,true));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));b.setMargin(new Insets(10,18,10,18));
        b.setFocusPainted(false);b.addActionListener(e->r.run());return b;
    }
    static JPanel card(Color color){
        JPanel p=new JPanel(){protected void paintComponent(Graphics g){
            Graphics2D a=(Graphics2D)g.create();a.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            a.setColor(color);a.fillRoundRect(0,0,getWidth(),getHeight(),64,64);
            if(getHeight()>215&&color==SOFT){
                a.clip(new RoundRectangle2D.Double(0,0,getWidth(),getHeight(),64,64));
                Artwork.bloom(a,mix(color,PURPLE,7),getWidth()-6,getHeight()-26,86,12,.1);
                Artwork.star(a,getWidth()-74,getHeight()-103,13,mix(color,PURPLE,13));
            }
            a.dispose();
        }};
        p.setOpaque(false);p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));pad(p,24,26);return p;
    }
    void styleInputs(){
        for(JTextField field:new JTextField[]{pin,ip,usbCode}){
            field.updateUI();field.setBackground(mix(BG,INK,7));field.setForeground(INK);
            field.setCaretColor(INK);field.setSelectionColor(PURPLE);field.setSelectedTextColor(onPrimary);
        }
        audio.updateUI();audio.setForeground(INK);
    }
    int sharePermission(Flow f){
        JDialog dialog=new JDialog(this,"Показ экрана",true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel box=card(surface);dialog.setContentPane(box);dialog.getContentPane().setBackground(surface);
        int[] choice={0};
        add(box,label(f.extended?"Подключить второй монитор?":"Показать основной экран?",23,INK),0);
        add(box,deviceLabel(f.peer,f.link.peerType),15);
        if(f.extended){
            if(DesktopOS.MAC&&!pref.get("vddOutput","").isEmpty()){
                add(box,label("Будут видны все окна выбранного дисплея:",15,FAINT),12);
                add(box,label(pref.get("vddOutput",""),15,INK),4);
            }else{
                if(DesktopOS.MAC||pref.getBoolean("detachVdd",true))add(box,label("После сеанса flowly отключит этот виртуальный экран.",14,FAINT),10);
                add(box,label("На устройстве будут видны окна виртуального экрана.",15,FAINT),12);
            }
            add(box,label(f.sound?"Передаётся весь системный звук компьютера.":"Звук выключен.",15,FAINT),4);
        }else add(box,label(f.sound?"Будут видны экран и уведомления. Звук включён.":"Будут видны экран и уведомления. Без звука.",15,FAINT),12);
        add(box,button("Только показ",PURPLE,onPrimary,()->{choice[0]=1;dialog.dispose();}),20);
        if(f.link.controlsSupported){
            add(box,button("Показ и управление",SOFT,INK,()->{choice[0]=2;dialog.dispose();}),8);
            add(box,label("Управление даёт доступ ко всему компьютеру до конца сеанса.",14,FAINT),10);
            add(box,label("Выберите его только для своего устройства.",14,FAINT),4);
        }
        add(box,button("Отмена",RED,INK,dialog::dispose),16);
        dialog.getRootPane().registerKeyboardAction(e->dialog.dispose(),KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE,0),JComponent.WHEN_IN_FOCUSED_WINDOW);
        javax.swing.Timer expired=new javax.swing.Timer(300,e->{if(f.closed||job!=f)dialog.dispose();});
        dialog.pack();dialog.setLocationRelativeTo(this);
        expired.start();try{dialog.setVisible(true);}finally{expired.stop();}
        return choice[0];
    }
    JLabel brand;
    final Expressive.Navigation navStrip=new Expressive.Navigation(this);
    int reaction;
    Expressive.Mascot resultMark;
    App(){
        super("flowly");setIconImage(new ImageIcon("mark.png").getImage());
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter(){public void windowClosing(WindowEvent e){
            if(job!=null)job.stop("Завершено");close(listener);if(near!=null)near.close();dispose();System.exit(0);
        }});
        root.setBackground(BG);body.setOpaque(false);setContentPane(root);root.add(body);
        var foot=new JPanel(new BorderLayout());foot.setOpaque(false);pad(foot,12,28);foot.add(status);
        JButton credit=new JButton("developed by merwleem :P");
        credit.setFont(font(12,false).deriveFont(Map.of(java.awt.font.TextAttribute.UNDERLINE,java.awt.font.TextAttribute.UNDERLINE_ON)));
        credit.setForeground(FAINT);credit.setContentAreaFilled(false);credit.setBorder(new EmptyBorder(4,8,4,0));
        credit.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));credit.setToolTipText("https://t.me/merwleem");
        credit.addActionListener(e->{
            try{Desktop.getDesktop().browse(URI.create("https://t.me/merwleem"));}
            catch(Exception missing){status.setText("Откройте t.me/merwleem в браузере");}
        });
        foot.add(credit,BorderLayout.EAST);root.add(foot,BorderLayout.SOUTH);
        pin.putClientProperty("JTextField.placeholderText","000 000");pin.setFont(font(28,true));pin.setMargin(new Insets(8,14,8,14));
        ip.putClientProperty("JTextField.placeholderText","IP устройства · необязательно");ip.setMargin(new Insets(10,14,10,14));
        usbCode.addActionListener(e->usbConnect());pin.addActionListener(e->join());ip.addActionListener(e->join());
        audio.setOpaque(false);audio.setFont(font(14,false));
        styleInputs();setMinimumSize(new Dimension(848,654));setSize(1040,752);setLocationRelativeTo(null);
        audio.setSelected(DesktopOS.hasSound()&&pref.getBoolean("audio",false));
        if(!DesktopOS.hasSound()){audio.setEnabled(false);audio.setText("Звук компьютера доступен с macOS 13");}
        audio.addActionListener(e->pref.putBoolean("audio",audio.isSelected()));
    }
    void open(){
        home(0);setVisible(true);
        if(pref.getBoolean("listen",true))startStandby();
        new Welcome(this,brand).begin();
        new javax.swing.Timer(60000,e->{
            if(pref.getBoolean("updates",true)&&job==null&&System.currentTimeMillis()>=nextUpdate)update(false);
        }).start();
    }
    int medium,role;
    volatile int usbEpoch;
    final javax.swing.Timer cableTimer=new javax.swing.Timer(1200,e->{scanApple();scanCable();});
    enum Cable { AUTO, APPLE, ANDROID }
    Cable cable=Cable.AUTO;
    boolean scanning,appleScanning;
    String pcPin="";
    boolean pcHost;
    long pcUntil;
    JLabel pcTime,appleStatus;
    void chooseCable(Cable choice){
        pcPin="";manualCable=false;cable=choice;home(0);
    }
    void offerApple(boolean host){
        pcPin=code();pcHost=host;pcUntil=System.nanoTime()+120000000000L;
        home(0);
    }
    void scanApple(){
        if(job!=null||medium!=2||tab!=0||usbBusy||cable==Cable.ANDROID||!isShowing())return;
        String ticket=pcPin;
        if(!ticket.isEmpty()){
            long seconds=(pcUntil-System.nanoTime()+999999999L)/1000000000L;
            if(seconds<=0){chooseCable(Cable.APPLE);status.setText("Срок кода истёк. Создайте новый код.");return;}
            pcTime.setText("Код действует ещё "+seconds+" с");
        }
        if(appleScanning)return;
        appleScanning=true;
        int epoch=usbEpoch;
        work(()->{
            UsbBridge.Peer peer=null;
            String message=null;
            try{
                if(ticket.isEmpty())AppleUsb.device();
                else peer=AppleUsb.open(true);
            }catch(Exception e){message=e.getMessage()==null?"Нет ответа от службы Apple.":e.getMessage();}
            UsbBridge.Peer result=peer;
            String info=message;
            SwingUtilities.invokeLater(()->{
                appleScanning=false;
                if(epoch!=usbEpoch||job!=null||usbBusy||!isShowing()){
                    if(result!=null)close(result.socket());
                    return;
                }
                if(result!=null){
                    boolean expired=System.nanoTime()>=pcUntil;
                    pcPin="";
                    if(expired||result.host()!=pcHost){
                        close(result.socket());chooseCable(Cable.APPLE);
                        status.setText(expired?"Срок кода истёк":"Режимы не совпали. Выберите показ на одном устройстве и просмотр на другом.");
                    }else beginCable(result,ticket);
                }else if(cable==Cable.AUTO){
                    boolean detected=info==null;
                    appleStatus.setText(detected?"Устройство Apple подключено":DesktopOS.APPLE);
                    status.setText(detected?"Найден iPhone или iPad. Выберите его для подключения.":"Ищем iPhone, iPad и Android по USB…");
                }else if(cable==Cable.APPLE){
                    appleStatus.setText(info==null?"Устройство Apple подключено":
                        info.startsWith("Ждём ввода")?"Ждём ввода кода на iOS":"Проверьте подключение Apple");
                    if(!ticket.isEmpty()||!usbCode.hasFocus()&&usbCode.getText().isBlank())
                        status.setText(info==null?"iPhone или iPad подключён по USB":info);
                }
            });
        });
    }
    boolean manualCable;
    void scanCable(){
        if(job!=null||medium!=2||tab!=0||usbBusy||manualCable||cable==Cable.APPLE||scanning||!isShowing())return;
        Path path=UsbBridge.find(pref.get("adb",""));
        if(path==null)return;
        int epoch=usbEpoch;scanning=true;
        work(()->{
            String message="Android подключён. Выберите действие в flowly на Android.";
            String ticket="";
            try{ticket=UsbBridge.probe(path,"-d");}
            catch(Exception e){message=e.getMessage();}
            final String result=ticket,info=message;
            SwingUtilities.invokeLater(()->{
                scanning=false;
                if(epoch!=usbEpoch||job!=null||manualCable||usbBusy)return;
                if(result.isEmpty()){
                    if(cable==Cable.ANDROID)status.setText(info);
                }
                else connectCable(path,result);
            });
        });
    }
    final JTextField usbCode=new JTextField();
    boolean usbBusy;
    void step(int next,int action){
        medium=next;role=action;pcPin="";cable=Cable.AUTO;manualCable=false;
        status.setText(next==2?"USB · Android и iOS":next==1?"В одной сети":"Выберите способ подключения");home(0);
    }
    void browseAdb(){
        JFileChooser picker=new JFileChooser();
        picker.setDialogTitle("Выберите "+DesktopOS.ADB+" из Platform-Tools или scrcpy");
        if(picker.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        File exe=picker.getSelectedFile();
        if(!exe.isFile()||!exe.getName().equalsIgnoreCase(DesktopOS.ADB)||DesktopOS.MAC&&!exe.canExecute()){
            status.setText("Нужен исполняемый файл "+DesktopOS.ADB);return;
        }
        pref.put("adb",exe.getAbsolutePath());home(0);
    }
    void usbConnect(){
        if(job!=null||usbBusy||medium!=2||tab!=0)return;
        String code=usbCode.getText().replace(" ","");
        if(!code.matches("[0-9]{6}")){status.setText("Введите шесть цифр с устройства");return;}
        if(cable==Cable.APPLE){connectCable(null,code);return;}
        Path path=UsbBridge.find(pref.get("adb",""));
        if(path==null){status.setText("Укажите "+DesktopOS.ADB+" из Platform-Tools или scrcpy");return;}
        connectCable(path,code);
    }
    void beginCable(UsbBridge.Peer peer,String code){
        usbBusy=false;pcPin="";
        Flow flow=new Flow(this,peer.host(),false,null,code,"",null,null,null);
        flow.wired=true;flow.socket=peer.socket();usbCode.setText("");begin(flow);
    }
    void connectCable(Path path,String code){
        int epoch=usbEpoch;usbBusy=true;status.setText(path==null?"Подключаем iPhone по USB…":"Подключаем Android по USB…");
        work(()->{
            try{
                var peer=path==null?AppleUsb.open():UsbBridge.open(path);
                SwingUtilities.invokeLater(()->{
                    if(usbEpoch!=epoch||job!=null){close(peer.socket());return;}
                    beginCable(peer,code);
                });
            }catch(Exception e){
                SwingUtilities.invokeLater(()->{if(usbEpoch==epoch){usbBusy=false;status.setText(e.getMessage());}});
            }
        });
    }
    void connection(JPanel a,JPanel b){
        boolean usb=medium==2;
        String heading=medium==0?"Как подключиться?":usb?"Подключение по USB":role==0?"Что хотите сделать?":role==1?"Запросить экран":"Показать свой экран";
        add(a,label(heading,DesktopOS.MAC?23:27,INK),0);
        add(a,usb&&cable==Cable.ANDROID?new UsbGuide():new Artwork(false),10);
        if(medium!=0)add(a,button("Назад",surface,INK,()->{
            if(usb&&cable!=Cable.AUTO)chooseCable(Cable.AUTO);else step(role==0?0:1,0);
        }),12);
        if(medium==0){
            add(a,label("Один экран на двоих",23,INK),24);
            add(a,label("Покажите рабочий стол или подключите",15,FAINT),9);
            add(a,label("планшет как второй монитор.",15,FAINT),4);
            add(b,label("Подключение",26,INK),2);
            add(b,label("Откройте flowly на обоих устройствах",15,FAINT),8);
            add(b,Expressive.choice("По Wi-Fi","В одной сети",false,()->step(1,0)),24);
            add(b,Expressive.choice("Кабель USB","Android, iPhone или iPad",true,()->step(2,0)),12);
            JButton devices=button("Мои устройства",mix(surface,SOFT,45),INK,()->home(2));
            devices.setIcon(Artwork.tab(2));devices.setIconTextGap(10);add(b,devices,20);
        }else if(usb){
            cableTimer.setInitialDelay(100);
            if(cable==Cable.AUTO){
                add(a,label("Используйте кабель передачи данных.",15,FAINT),20);
                add(a,label("Разблокируйте телефон или планшет.",15,FAINT),6);
                add(b,label("Выберите устройство",24,INK),10);
                add(b,label("Поиск по USB уже идёт.",15,FAINT),8);
                add(b,button("iPhone или iPad",PURPLE,onPrimary,()->chooseCable(Cable.APPLE)),22);
                appleStatus=label(DesktopOS.APPLE,14,FAINT);add(b,appleStatus,8);
                add(b,button("Android",SOFT,INK,()->chooseCable(Cable.ANDROID)),20);
                add(b,label("Отладка по USB и ADB",14,FAINT),8);
                status.setText("Ищем iPhone, iPad и Android по USB…");cableTimer.start();return;
            }
            if(cable==Cable.APPLE){
                add(a,label(DesktopOS.MAC?"Проверьте устройство в Finder.":"Apple Devices или iTunes должны видеть",14,FAINT),16);
                add(a,label(DesktopOS.MAC?"Подтвердите доверие к этому Mac.":"одно устройство. Подтвердите доверие к ПК.",14,FAINT),4);
                add(b,label("iPhone и iPad",24,INK),4);
                appleStatus=label("Проверяем подключение…",14,FAINT);add(b,appleStatus,6);
                if(pcPin.isEmpty()){
                    add(b,label(DesktopOS.MAC?"Создать код на Mac":"Создать код на ПК",16,FAINT),16);
                    add(b,button(DesktopOS.MAC?"Показать экран Mac":"Показать экран ПК",PURPLE,onPrimary,()->offerApple(true)),8);
                    add(b,button("Смотреть экран iPhone или iPad",SOFT,INK,()->offerApple(false)),8);
                    add(b,label("Или введите код с устройства",16,FAINT),22);
                    usbCode.putClientProperty("JTextField.placeholderText","000 000");
                    usbCode.setFont(font(24,true));usbCode.setMargin(new Insets(8,14,8,14));
                    usbCode.setForeground(pin.getForeground());usbCode.setBackground(pin.getBackground());usbCode.setCaretColor(INK);
                    add(b,usbCode,7);add(b,button("Подключиться по коду",SOFT,INK,this::usbConnect),10);
                }else{
                    add(b,label(pcHost?"Показ рабочего стола":"Просмотр экрана iOS",18,INK),20);
                    add(b,label(pcPin.substring(0,3)+" "+pcPin.substring(3),48,INK),16);
                    pcTime=label("Код действует 120 с",15,FAINT);add(b,pcTime,5);
                    add(b,label("На iOS: «Кабель USB» →",15,FAINT),18);
                    add(b,label(pcHost?"«Запросить экран» или «Второй монитор»":"«Показать свой экран»",15,INK),5);
                    add(b,label("Выберите «Ввести код ПК» и введите код.",15,FAINT),5);
                    if(!pcHost)add(b,label("Затем запустите трансляцию flowly.",15,FAINT),5);
                    add(b,button("Отмена",SOFT,INK,()->chooseCable(Cable.APPLE)),18);
                }
                status.setText("Проверяем подключение Apple…");cableTimer.start();
                return;
            }
            add(a,audio,10);
            add(a,label("На Android откройте «Для разработчиков».",14,FAINT),12);
            add(a,label("Раздел скрыт? Нажмите 7 раз на номер сборки.",14,FAINT),5);
            add(b,label("Подключите Android",23,INK),2);
            add(b,label("Соедините устройства кабелем для передачи данных.",14,FAINT),10);
            add(b,label("Выберите действие на телефоне или планшете.",14,FAINT),4);
            var exe=UsbBridge.find(pref.get("adb",""));
            if(exe==null){
                add(b,label("ADB не найден. Переустановите flowly.",15,FAINT),16);
                add(b,button("Выбрать "+DesktopOS.ADB,SOFT,INK,this::browseAdb),10);
            }else if(!manualCable){
                add(b,label("ADB готов",18,PURPLE),20);
                add(b,label("Нажмите «Подключиться по USB» на Android.",14,FAINT),8);
                add(b,label("Соединение установится автоматически.",14,FAINT),4);
                add(b,button("Ввести код вручную",SOFT,INK,()->{manualCable=true;home(0);}),20);
                status.setText("Ищем Android по USB…");
                cableTimer.start();
            }else{
                add(b,label("Код с Android",16,INK),16);
                usbCode.setFont(font(24,true));usbCode.setMargin(new Insets(10,14,10,14));
                usbCode.setForeground(pin.getForeground());usbCode.setBackground(pin.getBackground());usbCode.setCaretColor(INK);
                add(b,usbCode,7);add(b,button("Подключиться по USB",PURPLE,onPrimary,this::usbConnect),12);
                add(b,button("Подключаться автоматически",SOFT,INK,()->{manualCable=false;home(0);}),8);
                status.setText("Введите код, показанный в flowly на Android.");
            }
            add(b,label("Подтвердите отладку только для своего ПК.",14,FAINT),12);
        }else if(role==0){
            add(b,button("Запросить экран",PURPLE,onPrimary,()->step(1,1)),18);
            add(b,button("Показать свой экран",SOFT,INK,()->step(1,2)),10);
            add(b,label("Второй монитор",22,INK),26);
            add(b,label("Выберите этот режим на планшете.",15,FAINT),8);
            add(b,button("Менеджер мониторов",SOFT,INK,this::monitorManager),10);
        }else{
            if(near!=null)nearby(b,130);
            if(role==2){
                add(a,audio,9);
                add(b,button("Создать код",SOFT,INK,()->offer(false)),16);
                add(b,label("IP   "+ips(),13,FAINT),8);
            }else{
                add(b,label("Код с другого устройства",16,FAINT),12);
                add(b,pin,8);add(b,ip,7);add(b,button("Подключиться по коду",SOFT,INK,this::join),10);
            }
        }
    }
    void home(int page){home(page,false);}
    void home(int page,boolean fromFiles){
        cableTimer.stop();if(medium!=2||page!=0){manualCable=false;pcPin="";}
        usbEpoch++;usbBusy=false;usbCode.setText("");
        MotionPane pane=(MotionPane)body;
        if((fromFiles||navStrip.isShowing())&&job==null)pane.rememberPage();else pane.previous=null;
        pane.enter(!fromFiles&&page>=tab?1:-1);nearList=null;tab=page;if(near==null)discover();body.removeAll();pin.setText("");
        JPanel top=new JPanel(new BorderLayout());top.setOpaque(false);pad(top,14,24);
        brand=label(" flowly",25,INK);
        brand.setToolTipText("Показать подсказки");
        brand.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        brand.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){if(job==null)Welcome.guide(App.this);}});
        brand.setIcon(bunnyIcon(42));top.add(brand,BorderLayout.WEST);
        if(pref.getBoolean("motion",true)){
            JLabel mark=brand;
            Pulse idle=new Pulse(()->{mark.repaint(0,0,44,mark.getHeight());return mark.isShowing();});
            mark.addHierarchyListener(e->{if(mark.isShowing())idle.start();else idle.stop();});
        }
        navStrip.select(page);
        top.add(navStrip,BorderLayout.EAST);body.add(top,BorderLayout.NORTH);
        resultMark=null;
        if(reaction!=0){
            int mood=reaction;reaction=0;
            resultMark=new Expressive.Mascot(mood,48);
            JPanel group=row();group.add(resultMark);group.add(label("flowly",25,INK));
            top.remove(brand);top.add(group,BorderLayout.WEST);
            javax.swing.Timer restore=new javax.swing.Timer(3600,e->{
                if(top.isShowing()){resultMark=null;top.remove(group);top.add(brand,BorderLayout.WEST);top.revalidate();top.repaint();}
            });
            restore.setRepeats(false);restore.start();
        }
        if(page==3){settings();refresh();return;}if(page==2){devices();refresh();return;}
        boolean files=page==1;
        JPanel columns=new JPanel(new GridLayout(1,2,16,0));columns.setOpaque(false);pad(columns,4,24);
        JPanel a=card(SOFT),b=card(surface);columns.add(a);columns.add(b);body.add(columns);
        if(!files){connection(a,b);refresh();return;}
        add(a,label("Отправить файл",27,INK),0);
        add(a,label("На Android или другой компьютер",15,FAINT),6);
        add(a,new Artwork(true),10);
        add(a,button("Выбрать файл",PURPLE,onPrimary,()->offer(true)),16);
        JLabel address=label("IP   "+ips(),13,FAINT);
        address.setToolTipText(address.getText());add(a,address,12);
        add(b,label("Получить файл",27,INK),0);
        add(b,label("Введите шесть цифр со второго устройства",15,FAINT),7);
        add(b,pin,16);add(b,ip,9);
        add(b,button("Получить по коду",LIME,INK,this::join),16);
        add(b,label("Оба устройства должны быть в одной сети.",14,FAINT),24);
        add(b,label("Сохранение в выбранную папку",14,FAINT),5);
        refresh();
    }
    void refresh(){root.revalidate();root.repaint();}
    void offer(boolean files){
        File path=null;
        if(files){JFileChooser c=new JFileChooser();if(c.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;path=c.getSelectedFile();if(!path.isFile())return;}
        begin(new Flow(this,true,files,path,"","",null,null,null));
    }
    void join(){
        String code=pin.getText().replace(" ",""),addr=ip.getText().trim();
        if(!code.matches("[0-9]{6}")||(!addr.isBlank()&&!addr.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))){status.setText("Проверьте код и локальный IPv4-адрес");return;}
        begin(new Flow(this,false,tab==1,null,code,addr,null,null,null));
    }
    void begin(Flow f){
        if(job!=null)return;
        cableTimer.stop();usbEpoch++;pcPin="";
        MotionPane pane=(MotionPane)body;
        if(f.files)pane.rememberPage();else pane.previous=null;
        pane.enter(1);job=f;status.setText("Соединяемся…");body.removeAll();
        JPanel panel=card(SOFT);
        add(panel,label(f.files?"Передача файла":f.host?"Показ рабочего стола":"Просмотр экрана",30,INK),8);
        if(f.files)add(panel,new Courier(172),6);
        if(f.wired)add(panel,label("USB  ·  Устанавливаем соединение…",20,INK),18);else if(f.host&&f.code.length()==32)add(panel,label("Ждём ответ от "+f.ip,19,INK),24);else if(f.host&&f.trusted==null){
            add(panel,label(f.code.substring(0,3)+" "+f.code.substring(3),58,INK),34);
            add(panel,label("Введите этот код на втором устройстве",17,INK),8);
            add(panel,label("IP компьютера   "+ips(),15,FAINT),14);
        }else add(panel,label(f.trusted==null?(f.code.length()==32?"Подключение по Wi-Fi…":"Проверяем код…"):"Устройство   "+f.trusted.name(),21,INK),26);
        add(panel,button("Отмена",surface,INK,this::disconnect),f.files?15:36);
        JPanel wrap=new JPanel(new BorderLayout());wrap.setOpaque(false);pad(wrap,f.files?12:48,70);wrap.add(panel);body.add(wrap);refresh();f.start();
    }
    void later(Flow f,Runnable action){SwingUtilities.invokeLater(()->{if(job==f)action.run();});}
    private JWindow marker;
    void identify(Flow f){
        if(f.closed||f.display==null||!f.display.valid())return;
        if(marker!=null)marker.dispose();
        Rectangle area=f.display.area;
        for(GraphicsDevice device:GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()){
            GraphicsConfiguration gc=device.getDefaultConfiguration();
            Rectangle b=gc.getBounds();
            if(b.x!=area.x||b.y!=area.y)continue;
            JWindow toast=new JWindow(gc);marker=toast;
            toast.setFocusableWindowState(false);
            JPanel card=card(SOFT);
            add(card,label("flowly   ·   Второй монитор",22,INK),6);
            add(card,label("Перетащите сюда окно с ПК",16,FAINT),10);
            toast.setContentPane(card);toast.pack();
            toast.setLocation(b.x+(b.width-toast.getWidth())/2,b.y+(b.height-toast.getHeight())/2);
            toast.setVisible(true);
            javax.swing.Timer timer=new javax.swing.Timer(300,e->{
                if(f.closed||marker!=toast||System.nanoTime()>((Long)card.getClientProperty("until"))){
                    toast.dispose();((javax.swing.Timer)e.getSource()).stop();
                }
            });
            card.putClientProperty("until",System.nanoTime()+4500000000L);
            timer.start();return;
        }
    }
    void monitorManager(){
        if(DesktopOS.MAC){DesktopOS.setupDisplay(this);return;}
        var outputs=DisplayTarget.list();
        if(outputs.isEmpty()){
            Object[] buttons={"Установить драйвер","Параметры дисплея","Закрыть"};
            int action=JOptionPane.showOptionDialog(this,"Нет доступного виртуального дисплея. Проверьте драйвер VDD и режим «Расширить».","Менеджер мониторов",JOptionPane.DEFAULT_OPTION,JOptionPane.INFORMATION_MESSAGE,null,buttons,buttons[1]);
            if(action==0)DesktopOS.setupDisplay(this);
            if(action==1)displaySettings();
            return;
        }
        var values=new LinkedHashMap<String,String>();
        values.put("Автоматически","");
        outputs.forEach((key,info)->values.put(key+"   ·   "+info,key));
        String current=pref.get("vddOutput","");
        Object selected=JOptionPane.showInputDialog(this,"Виртуальный дисплей для следующего подключения","Менеджер мониторов",
            JOptionPane.PLAIN_MESSAGE,null,values.keySet().toArray(),values.entrySet().stream().filter(e->e.getValue().equals(current)).map(Map.Entry::getKey).findFirst().orElse("Автоматически"));
        if(selected!=null)pref.put("vddOutput",values.get(selected));
    }
    Flow recorded;
    void active(Flow f){
        if(recorded!=f){
            if(!f.files)((MotionPane)body).transition(true,null,null);
            recorded=f;
            if(pref.getBoolean("history",true)){
                String when=java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy   HH:mm"));
                String rows=when+"    "+(f.extended?"Монитор → ":f.host?"Показ → ":"Просмотр ← ")+f.peer+"\n"+pref.get("recent","");
                pref.put("recent",rows.lines().limit(60).collect(java.util.stream.Collectors.joining("\n")));
            }
            if(!f.host&&pref.getBoolean("full",false)&&!max)maximize();
        }
        body.removeAll();bar.removeAll();caption.setText(f.extended?"Второй монитор":f.host?"Рабочий стол":"Просмотр");
        bar.setVisible(true);
        if(!f.host)bar.add(new Expressive.Mascot(1,42));
        if(f.host)bar.add(caption);
        if(f.pair!=null&&!f.link.ios){remember.setVisible(true);bar.add(remember);}
        if(!f.host){
            String[] modes={"Вместить","Заполнить","Растянуть"};
            var fit=button(modes[canvas.sizing],SOFT,INK,()->{});
            fit.setToolTipText("Сменить масштаб. Заполнение обрезает края, растяжение меняет пропорции.");
            fit.addActionListener(e->{canvas.release();canvas.sizing=(canvas.sizing+1)%3;pref.putInt("screenFit",canvas.sizing);fit.setText(modes[canvas.sizing]);canvas.repaint();});
            bar.add(fit);if(!f.link.ios)bar.add(mute);bar.add(button("F11",SOFT,INK,this::maximize));}
        bar.add(button("Отключиться",RED,INK,this::disconnect));
        if(f.host)body.add(bar,BorderLayout.NORTH);
        if(!f.host){body.add(new Expressive.Stage(this,f));control(f);canvas.requestFocusInWindow();}
        else{
            JPanel a=card(SOFT);
            JPanel session=row();
            session.add(new Expressive.Mascot(1,72));
            JPanel summary=col();
            add(summary,label(f.extended?"Второй монитор подключён":"Вы показываете экран",29,INK),0);
            add(summary,label((f.wired?"USB":"Wi-Fi")+"   ·   "+(f.sound?"Со звуком":"Без звука"),15,FAINT),4);
            session.add(summary);add(a,session,8);
            add(a,label(f.peer,24,INK),14);
            if(f.extended){
                add(a,label(DesktopOS.MAC?"Перетащите окно на второй экран.":"Перетащите окно на второй экран или нажмите Win + Shift + →.",16,FAINT),18);
                add(a,button("Определить монитор",PURPLE,onPrimary,()->identify(f)),12);
                add(a,button("Расположение экранов",surface,INK,this::displaySettings),12);
            }
            add(a,label("Можно свернуть это окно. Закрытие завершит показ.",16,FAINT),20);
            if(f.controlApproved){
                JLabel live=label("Управление разрешено",18,INK);add(a,live,20);
                JButton revoke=button("Отключить управление",RED,INK,f::revoke);
                revoke.addActionListener(e->{live.setText("Только показ");revoke.setVisible(false);});
                add(a,revoke,12);
            }
            body.add(a);status.setText(f.sound?"Рабочий стол и звук":"Только рабочий стол");
        }
        mute.setText(f.sound?"Без звука":"Включить звук");refresh();
    }
    void control(Flow f){
        status.setText(f.peer+(f.grant==0?"   ·   Только просмотр":f.link.ios?
            "   ·   Управление iOS   ·   ЛКМ — касание и свайп   ·   Колесо — прокрутка":
            "   ·   Мышь и колесо   ·   Назад — ПКМ   ·   Домой — Home   ·   Стрелки — прокрутка"));
    }
    static int videoLimit(boolean wired){
        int index=pref.getInt(wired?"usbQuality":"quality",wired?2:1);
        if(wired&&pref.getBoolean("sharpUsb",false))return 1920;
        return new int[]{960,1280,1920}[Math.max(0,Math.min(2,index))];
    }
    void toggleAudio(){if(job!=null){job.sound=!job.sound;mute.setText(job.sound?"Без звука":"Включить звук");}}
    void maximize(){
        max=!max;if(job==null||job.host)bar.setVisible(!max);setExtendedState(max?MAXIMIZED_BOTH:NORMAL);refresh();
    }
    void disconnect(){if(job!=null)job.stop("Отключено");}
    void finish(String msg){
        if(max)maximize();
        boolean leaving=recorded!=null&&!recorded.files;
        reaction="Файл передан".equals(msg)?1:
            (leaving||msg.contains("отмен")||msg.equals("Отключено"))?2:4;
        var last=leaving&&body.isShowing()&&pref.getBoolean("motion",true)&&
            (getExtendedState()&ICONIFIED)==0?((MotionPane)body).snapshot(1440):null;
        boolean fromFiles=job!=null&&job.files;
        canvas.release();canvas.clearFrame();recorded=null;job=null;status.setText(msg);home(tab,fromFiles);
        if(pendingUpdate!=null)SwingUtilities.invokeLater(this::offerUpdate);
        if(leaving){
            root.validate();
            ((MotionPane)body).transition(false,resultMark,last);
        }
    }
    void remember(){
        if(job==null||job.pair==null)return;
        if(!DesktopOS.MAC && pref.getBoolean("trustedControl",true)){
            Flow active=job;
            if(JOptionPane.showConfirmDialog(this,new Object[]{deviceLabel(active.peer,active.link.peerType),
                    "При взаимном доверии это устройство сможет запрашивать экран",
                    "и управлять всем ПК без подтверждения, пока включено ожидание.",
                    "Изменить это можно в разделе «Доверенные устройства»."},
                    "Доверять устройству?",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION ||
                    job!=active || active.closed || active.pair==null)return;
        }
        try{job.pair.save();job.pair=null;remember.setVisible(false);
            status.setText("Сохранено. Включите доверие и на втором устройстве.");
            if(!listening&&pref.getBoolean("listen",true))startStandby();}
        catch(Exception e){status.setText("Не удалось сохранить устройство");}
    }
    <T>T dialog(Flow f,Callable<T> action)throws Exception{
        FutureTask<T> t=new FutureTask<>(()->{if(job!=f||f.closed)throw new IOException();return action.call();});
        SwingUtilities.invokeLater(t);return t.get();
    }
    boolean confirm(Flow f,String title,String detail)throws Exception{
        return dialog(f,()->JOptionPane.showConfirmDialog(this,new Object[]{label(title,18,INK),label(detail,14,FAINT)},"flowly",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION);
    }
    File destination(Flow f,String name)throws Exception{
        return dialog(f,()->{
            String folderName=pref.get("folder","");
            if(!folderName.isBlank()&&new File(folderName).isDirectory()&&!name.contains("\\")&&!name.contains("/")&&!name.contains(":")){
                File file=new File(folderName,name);
                for(int i=1;file.exists()&&i<1000;i++)file=new File(folderName,i+" - "+name);
                if(!file.exists())return file;
            }
            JFileChooser c=new JFileChooser();c.setSelectedFile(new File(name));
            while(c.showSaveDialog(this)==JFileChooser.APPROVE_OPTION){
                File a=c.getSelectedFile();if(!a.exists())return a;
                JOptionPane.showMessageDialog(this,"Файл уже существует. Выберите другое имя.");
            }
            return null;
        });
    }
    Device route(Device saved){
        if(near!=null)for(Near.Peer p:near.peers.values())
            if(Near.pointsTo(p.beacon,saved.id()))return saved.at(p.ip);
        return saved;
    }
    void devices(){
        JPanel page=card(surface);
        if(near!=null)nearby(page,138);add(page,label("Доверенные устройства",26,INK),15);
        add(page,label("При первом подключении нажмите «Доверять» на ПК и телефоне.",15,FAINT),7);
        add(page,button(listening?"Прекратить ожидание":"Ждать приглашения",listening?LIME:SOFT,INK,this::standby),16);
        add(page,label("Ожидание работает, пока flowly открыто.",14,FAINT),8);
        if(!DesktopOS.MAC){
            add(page,check("trustedControl","Показ и управление без подтверждения",true,()->{}),12);
            add(page,label("Только для взаимно доверенных устройств в локальной сети.",14,FAINT),5);
            add(page,label("Они смогут видеть экран и управлять всем ПК.",14,FAINT),3);
        }
        for(Device entry:Net.devices()){
            Device d=route(entry);
            JPanel savedDevice=card(SOFT);
            add(savedDevice,deviceLabel(d.name()+(d.id().isEmpty()?"  ·  Старая привязка":""),d.kind().isEmpty()?pref.get("kind."+d.name(),Near.guess(d.name())):d.kind()),0);
            JPanel buttons=row();
            buttons.add(button("Показать мой экран",PURPLE,onPrimary,()->begin(new Flow(this,true,false,null,"","",route(d),null,null))));
            buttons.add(button("Запросить экран",SOFT,INK,()->begin(new Flow(this,false,false,null,"","",route(d),null,null))));
            buttons.add(button("Забыть",RED,INK,()->{
                try{synchronized(Net.class){Files.deleteIfExists(d.file());}
                    if(Net.devices().isEmpty()){listening=false;close(listener);}home(2);}catch(Exception e){status.setText("Ошибка удаления");}
            }));
            add(savedDevice,buttons,6);add(page,savedDevice,12);
        }
        JScrollPane sc=new GlidePane(page);sc.setBorder(new EmptyBorder(10,25,10,25));sc.getVerticalScrollBar().setUnitIncrement(21);
        sc.getViewport().setBackground(BG);sc.setBackground(BG);body.add(sc);
    }
    static final java.util.prefs.Preferences pref=java.util.prefs.Preferences.userNodeForPackage(App.class);
    static Color surface,onPrimary,bunnyTile,bunnyFace,bunnySpark;
    static Color contrastInk(Color c){
        double y=0;
        for(int i=0;i<3;i++){
            double v=((c.getRGB()>>(16-8*i))&255)/255.;
            y+=(i==0?.2126:i==1?.7152:.0722)*(v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4));
        }
        return y>.179?Color.BLACK:Color.WHITE;
    }
    static Icon bunnyIcon(int size){
        return new Icon(){
            public int getIconWidth(){return size;}
            public int getIconHeight(){return size;}
            public void paintIcon(Component c,Graphics g,int x,int y){
                double t=size==42&&pref.getBoolean("motion",true)?Math.floorMod(System.nanoTime(),5600000000L)*1e-9:0;
                Bunny.draw(g,x,y,size,t,bunnyTile,bunnyFace,bunnySpark);
            }
        };
    }
    static Color mix(Color a,Color b,int amount){
        int k=100-amount;
        return new Color((a.getRed()*k+b.getRed()*amount)/100,(a.getGreen()*k+b.getGreen()*amount)/100,(a.getBlue()*k+b.getBlue()*amount)/100);
    }
    static void appearance(){
        boolean dark=pref.getBoolean("dark",false);
        if(dark)com.formdev.flatlaf.FlatDarkLaf.setup();else FlatLightLaf.setup();
        Color seed=new Color(pref.getInt("accent",0x6344c5));
        int style=pref.getInt("scheme",0);
        float[] tone=Color.RGBtoHSB(seed.getRed(),seed.getGreen(),seed.getBlue(),null);
        if(style==1)seed=Color.getHSBColor((tone[0]+.92f)%1,.74f,dark?1:.76f);
        if(style==2)seed=Color.getHSBColor(tone[0],.33f,dark?.98f:.87f);
        if(style==3)seed=new Color(dark?0xd4d4d4:0x393939);
        PURPLE=seed;
        onPrimary=contrastInk(seed);
        BG=mix(new Color(dark?0x101010:0xffffff),seed,dark?10:8);
        float[] hsb=Color.RGBtoHSB(seed.getRed(),seed.getGreen(),seed.getBlue(),null);
        bunnyTile=Color.getHSBColor(hsb[0],hsb[1],dark?.92f:.82f);
        bunnyFace=contrastInk(bunnyTile);
        bunnySpark=Color.getHSBColor(hsb[1]<.05f?.11f:(hsb[0]+.85f)%1,.76f,bunnyFace==Color.WHITE?.65f:1f);
        surface=mix(new Color(dark?0x232327:0xffffff),seed,3);
        SOFT=mix(surface,seed,dark?26:15);LIME=mix(surface,seed,dark?32:22);
        INK=new Color(dark?0xf7f2ff:0x211d2b);FAINT=new Color(dark?0xd4cfe0:0x565166);
        if(style==1)LIME=mix(surface,Color.getHSBColor((tone[0]+.13f)%1,.72f,.89f),dark?29:32);
        if(style==3){
            LIME=mix(surface,seed,18);INK=new Color(dark?0xfafafa:0x202020);
            FAINT=new Color(dark?0xc6c6c6:0x555555);bunnySpark=Color.GRAY;
        }
        RED=new Color(dark?0x72393f:0xffddd8);
        for(String key:new String[]{"TextField","FormattedTextField","PasswordField","TextArea","EditorPane","TextPane","Spinner","ComboBox"}){
            UIManager.put(key+".background",new javax.swing.plaf.ColorUIResource(mix(BG,INK,7)));
            UIManager.put(key+".foreground",new javax.swing.plaf.ColorUIResource(INK));
            UIManager.put(key+".caretForeground",new javax.swing.plaf.ColorUIResource(INK));
            UIManager.put(key+".placeholderForeground",new javax.swing.plaf.ColorUIResource(FAINT));
            UIManager.put(key+".selectionBackground",new javax.swing.plaf.ColorUIResource(PURPLE));
            UIManager.put(key+".selectionForeground",new javax.swing.plaf.ColorUIResource(onPrimary));
        }
        UIManager.put("Button.arc",56);UIManager.put("Component.arc",28);UIManager.put("TextComponent.arc",30);
        UIManager.put("Button.borderWidth",0);UIManager.put("Button.innerFocusWidth",1);
        UIManager.put("Button.focusedBorderColor",PURPLE);UIManager.put("Button.hoverBorderColor",SOFT);
        UIManager.put("ComboBox.padding",new Insets(7,12,7,10));
        UIManager.put("ScrollBar.thumbArc",14);UIManager.put("ScrollBar.width",10);
        UIManager.put("ScrollBar.track",BG);UIManager.put("ScrollBar.thumb",mix(BG,INK,24));
        UIManager.put("Panel.background",surface);UIManager.put("OptionPane.background",surface);
        UIManager.put("OptionPane.messageForeground",INK);UIManager.put("Label.foreground",INK);
        UIManager.put("Component.focusColor",PURPLE);UIManager.put("defaultFont",font(15,false));
    }
    void applyTheme(){
        appearance();SwingUtilities.updateComponentTreeUI(this);styleInputs();
        for(Component part:((JPanel)((BorderLayout)root.getLayout()).getLayoutComponent(BorderLayout.SOUTH)).getComponents())part.setForeground(FAINT);
        root.setBackground(BG);status.setForeground(FAINT);caption.setForeground(INK);
        for(JButton b:new JButton[]{remember,mute}){b.setBackground(SOFT);b.setForeground(INK);}
        home(3);
    }
    JCheckBox check(String key,String text,boolean initial,Runnable then){
        JCheckBox c=new Expressive.Switch(text,pref.getBoolean(key,initial));c.setOpaque(false);c.setForeground(INK);c.setFont(font(15,false));
        c.addActionListener(e->{pref.putBoolean(key,c.isSelected());then.run();});return c;
    }
    void displaySettings(){
        try{Desktop.getDesktop().browse(URI.create(DesktopOS.SETTINGS));}
        catch(Exception e){status.setText(DesktopOS.MAC?"Откройте Системные настройки → Дисплеи.":"Откройте Параметры Windows → Система → Дисплей.");}
    }
    void settings(){
        JPanel cols=new JPanel(new GridLayout(1,2,16,0)){public Dimension getPreferredSize(){return new Dimension(Math.max(720,body.getWidth()-28),Math.max(740,super.getPreferredSize().height));}};cols.setOpaque(false);pad(cols,4,24);
        JPanel first=col(),second=col();cols.add(first);cols.add(second);
        JPanel a=card(surface),b=card(surface);
        JScrollPane scroll=new GlidePane(cols);scroll.setBorder(null);
        scroll.getViewport().setBackground(BG);scroll.getVerticalScrollBar().setUnitIncrement(28);
        body.add(scroll);
        add(a,label("Оформление",25,INK),0);
        add(a,check("dark","Тёмная тема",false,this::applyTheme),15);
        add(a,check("motion","Анимации",true,()->{}),6);
        add(a,label("Цветовая схема",15,FAINT),16);
        JComboBox<String> scheme=new JComboBox<>(new String[]{"Стандартная","Выразительная","Пастельная","Монохромная"});
        scheme.setSelectedIndex(pref.getInt("scheme",0));
        scheme.addActionListener(e->{pref.putInt("scheme",scheme.getSelectedIndex());applyTheme();});
        add(a,scheme,6);
        add(a,button("Свой цвет",PURPLE,onPrimary,()->{
            Color c=JColorChooser.showDialog(this,"Цвет приложения",new Color(pref.getInt("accent",0x6344c5)));
            if(c!=null){pref.putInt("accent",c.getRGB());applyTheme();}
        }),12);
        JPanel swatches=row();
        for(int rgb:new int[]{0x6344c5,0x166cbd,0x19735c,0xcf573d,0xae3864}){
            JButton sw=button(" ",new Color(rgb),INK,()->{pref.putInt("accent",rgb);applyTheme();});
            sw.setPreferredSize(new Dimension(38,38));sw.setToolTipText(String.format("#%06X",rgb));swatches.add(sw);
        }
        add(a,swatches,6);add(first,a,0);a=card(surface);
        add(a,label("Это устройство",21,INK),0);
        JTextField name=new JTextField(Net.name);name.setBackground(mix(BG,INK,7));name.setForeground(INK);name.setCaretColor(INK);name.setMargin(new Insets(7,12,7,12));add(a,name,9);
        add(a,button("Сохранить имя",SOFT,INK,()->{
            String n=name.getText().replaceAll("[|<>\\p{C}]","").strip();
            if(n.isBlank()||n.length()>32){status.setText("Имя должно содержать от 1 до 32 символов");return;}
            Net.name=n;pref.put("name",n);discover();status.setText("Имя сохранено");
        }),7);
        add(a,check("near","Показывать устройство в Wi-Fi",true,this::discover),9);
        if(DesktopOS.MAC)add(a,button("Разрешения macOS",SOFT,INK,()->DesktopOS.privacy(this)),10);
        add(first,a,12);
        add(b,label("Трансляция",25,INK),0);
        add(b,label("Разрешение рабочего стола по Wi-Fi",15,FAINT),14);
        JComboBox<String> quality=new JComboBox<>(new String[]{"Лёгкое · 960","Обычное · 1280","Чёткое · 1920"});
        quality.setSelectedIndex(pref.getInt("quality",1));quality.addActionListener(e->pref.putInt("quality",quality.getSelectedIndex()));add(b,quality,5);
        add(b,label("Разрешение рабочего стола по USB",15,FAINT),12);
        JComboBox<String> usbQuality=new JComboBox<>(new String[]{"Лёгкое · 960","Обычное · 1280","Чёткое · 1920"});
        usbQuality.setSelectedIndex(pref.getInt("usbQuality",2));
        usbQuality.addActionListener(e->pref.putInt("usbQuality",usbQuality.getSelectedIndex()));
        add(b,usbQuality,5);
        usbQuality.setEnabled(!pref.getBoolean("sharpUsb",false));
        add(b,check("sharpUsb","Максимальная чёткость USB",false,()->usbQuality.setEnabled(!pref.getBoolean("sharpUsb",false))),10);
        add(b,label("До 1920 пикселей · повышенный битрейт",13,FAINT),2);
        add(b,check("adaptiveRate","Автобитрейт при перегрузке",true,()->{}),6);
        add(b,check("streamStats","FPS, битрейт и RTT при просмотре",false,()->{}),6);
        add(b,label("Частота кадров при показе экрана",15,FAINT),12);
        JComboBox<String> rate=new JComboBox<>(new String[]{"60 кадр/с · Плавно","30 кадр/с · Баланс","20 кадр/с · Экономия","45 кадр/с · Комфорт","90 кадр/с","120 кадр/с"});
        rate.setSelectedIndex(pref.getInt("fps",0));rate.addActionListener(e->pref.putInt("fps",rate.getSelectedIndex()));add(b,rate,5);
        if(!DesktopOS.MAC)add(b,check("autoKeyboard","Нативные касания Windows (сенсорная клавиатура)",true,()->{}),8);
        if(!DesktopOS.MAC)add(b,check("dxgi","Ускоренный захват DXGI",true,()->{}),10);
        else add(b,label("Захват экрана · ScreenCaptureKit",14,FAINT),10);
        add(b,label("При задержках выберите 960 пикселей.",14,FAINT),6);
        add(b,label("Изменения применятся при новом показе.",14,FAINT),3);
        add(b,audio,12);
        add(b,check("mute","Начинать просмотр без звука",false,()->{}),6);
        add(b,check("fast","Минимальная задержка видео",true,()->{}),6);
        add(b,check("full","Открывать на весь экран",false,()->{}),6);
        add(second,b,0);b=card(surface);
        add(b,label("Второй монитор",22,INK),0);
        JComboBox<String> monitorRate=new JComboBox<>(new String[]{"Как при повторе","60 кадр/с","90 кадр/с","120 кадр/с"});
        monitorRate.setSelectedIndex(monitorRateIndex());
        monitorRate.addActionListener(e->pref.putInt("monitorRate",monitorRate.getSelectedIndex()));
        add(b,monitorRate,8);
        if(DesktopOS.MAC){
            add(b,label("Виртуальный экран создаётся на время",14,FAINT),8);
            add(b,label("сеанса. Можно выбрать другой дисплей.",14,FAINT),2);
        }else{
            add(b,check("detachVdd","Отключать VDD после сеанса",true,()->{}),8);
            add(b,label("При подключении flowly автоматически",14,FAINT),8);
            add(b,label("включит режим «Расширить».",14,FAINT),2);
        }
        add(b,button("Менеджер мониторов",SOFT,INK,this::monitorManager),10);
        if(!DesktopOS.MAC)add(b,button("Установить драйвер",PURPLE,onPrimary,()->DesktopOS.setupDisplay(this)),10);
        if(!DesktopOS.MAC)add(b,button("Сайт Virtual Display Driver ↗",SOFT,INK,()->{
            try{Desktop.getDesktop().browse(URI.create("https://github.com/VirtualDrivers/Virtual-Display-Driver/releases/latest"));}
            catch(Exception e){status.setText("Откройте github.com/VirtualDrivers/Virtual-Display-Driver");}
        }),10);
        add(b,button("Параметры дисплея",SOFT,INK,this::displaySettings),8);
        add(second,b,12);a=card(surface);
        add(a,label("Файлы и история",21,INK),0);
        boolean save=!pref.get("folder","").isEmpty();
        add(a,button(save?"Отключить автосохранение":"Выбрать папку для файлов",SOFT,INK,()->{
            if(save)pref.remove("folder");
            else{
                JFileChooser chooser=new JFileChooser();chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                if(chooser.showOpenDialog(this)==JFileChooser.APPROVE_OPTION)pref.put("folder",chooser.getSelectedFile().getAbsolutePath());
            }
            home(3);
        }),10);
        add(a,check("history","Сохранять историю",true,()->{}),8);
        add(a,button("История трансляций",SOFT,INK,()->{
            JTextArea log=new JTextArea(pref.get("recent","Нет записей"),12,38);
            log.setEditable(false);log.setFont(font(15,false));log.setCaretPosition(0);
            if(JOptionPane.showOptionDialog(this,new GlidePane(log),"История трансляций",JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,new String[]{"Закрыть","Очистить"},null)==1)pref.remove("recent");
        }),8);
        add(first,a,12);b=card(SOFT);
        add(b,label("Обновления · "+DesktopOS.VERSION,21,INK),0);
        add(b,check("updates","Скачивать обновления с GitHub",true,()->{}),8);
        add(b,button("Проверить обновления",PURPLE,onPrimary,()->update(true)),10);
        add(b,button("Журнал сбоев · .txt",surface,INK,()->Diagnostics.show(this)),10);
        add(b,label("О программе",20,INK),18);
        add(b,button(DesktopOS.MAC?"Компоненты и лицензии":"Лицензии и сертификаты",surface,INK,()->About.show(this)),10);
        add(first,b,12);first.add(Box.createVerticalGlue());second.add(Box.createVerticalGlue());
    }
    volatile Near near;
    JPanel nearList;
    boolean asking,updating;
    void discover(){
        if(near!=null)near.close();near=null;
        if(!pref.getBoolean("near",true))return;
        near=new Near(Net.id(),Net.name,"pc",new Near.Events(){
            public void changed(){SwingUtilities.invokeLater(()->renderNear());}
            public void trusted(DatagramPacket packet){
                DatagramSocket active=listener;
                if(active!=null&&!active.isClosed())trustedRequest(active,packet);
            }
            public void signed(DatagramPacket packet,CompletableFuture<byte[]> reply){
                DatagramSocket active=listener;
                if(active!=null&&!active.isClosed()&&near!=null&&near.events==this)trustedRequest(active,packet,reply);
            }
            public void invite(Near.Peer p,String key,Runnable shown){SwingUtilities.invokeLater(()->{
                if(near==null||near.events!=this||job!=null||asking)return;
                if((getExtendedState()&ICONIFIED)!=0)setExtendedState(getExtendedState()&~ICONIFIED);
                setVisible(true);toFront();
                asking=true;boolean host=key.equals("R");
                boolean ok;
                try{ok=invitation(p,host,shown);}finally{asking=false;}
                if(ok&&near!=null&&near.events==this)direct(p,host,key);
            });}
        });
    }
    boolean invitation(Near.Peer peer,boolean host,Runnable shown){
        JDialog dialog=new JDialog(this,"flowly",true);
        dialog.setUndecorated(true);dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel box=card(surface);dialog.setContentPane(box);
        dialog.setBackground(surface);
        JLabel header=deviceLabel(peer.name,peer.kind);
        header.setToolTipText(peer.name);header.setPreferredSize(new Dimension(354,34));
        add(box,header,0);add(box,label(peer.ip,14,FAINT),3);
        add(box,label(host?"Запрос экрана":"Приглашение к просмотру",23,INK),20);
        add(box,label(host?"Разрешить подключение к вашему ПК?":"Смотреть экран этого устройства?",15,INK),9);
        add(box,label(host?"Показ начнётся после подтверждения.":"Ваш экран останется скрытым.",14,FAINT),5);
        boolean[] ok={false};
        add(box,button(host?"Продолжить":"Смотреть экран",PURPLE,onPrimary,()->{ok[0]=true;dialog.dispose();}),20);
        add(box,button("Отклонить",SOFT,INK,dialog::dispose),7);
        dialog.getRootPane().registerKeyboardAction(e->dialog.dispose(),KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE,0),JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();dialog.setLocationRelativeTo(this);
        try{dialog.setShape(new RoundRectangle2D.Double(0,0,dialog.getWidth(),dialog.getHeight(),48,48));}catch(UnsupportedOperationException ignored){}
        dialog.setAlwaysOnTop(true);
        javax.swing.Timer expiry=new javax.swing.Timer(30000,e->dialog.dispose());expiry.setRepeats(false);expiry.start();
        dialog.addWindowListener(new WindowAdapter(){
            @Override public void windowOpened(WindowEvent e){shown.run();}
        });
        try{dialog.setVisible(true);}finally{expiry.stop();}
        return ok[0];
    }
    void direct(Near.Peer p,boolean host,String key){
        if(job!=null||near==null)return;
        medium=1;role=host?2:1;tab=0;
        begin(new Flow(this,host,false,null,host?Near.token():key,p.ip,null,null,null));
    }
    JLabel deviceLabel(String n,String k){
        JLabel l=label(n,16,INK);l.setIconTextGap(10);
        l.setIcon(new Icon(){
            public int getIconWidth(){return 30;}public int getIconHeight(){return 30;}
            public void paintIcon(Component c,Graphics g,int x,int y){
                Graphics2D a=(Graphics2D)g.create();a.translate(x,y);a.setColor(INK);a.setStroke(new BasicStroke(2));a.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                if(k.equals("pc")){a.drawRoundRect(2,4,26,17,5,5);a.drawLine(15,21,15,26);a.drawLine(9,26,21,26);}
                else{int m=k.equals("tablet")?4:8;a.drawRoundRect(m,2,30-2*m,26,6,6);a.drawLine(13,24,17,24);}a.dispose();
            }
        });return l;
    }
    void nearby(JPanel col,int height){
        add(col,label("Устройства в одной сети",22,INK),0);nearList=col();
        JScrollPane sc=new GlidePane(nearList);sc.setBorder(null);sc.setOpaque(false);sc.getViewport().setOpaque(false);sc.setPreferredSize(new Dimension(270,height));
        sc.getVerticalScrollBar().setUnitIncrement(32);add(col,sc,5);renderNear();
    }
    void renderNear(){
        if(nearList==null||near==null)return;
        nearList.removeAll();
        var saved=Net.devices();
        Set<String> shown=new HashSet<>();
        for(Near.Peer p:near.peers.values()){
            if(!shown.add(p.beacon))continue;
            Device known=Net.nearby(p,saved);
            if(known!=null){
                if(tab==2)continue;
                JButton entry=button(known.name()+"  ·  Без кода",SOFT,INK,()->{
                    if(!Files.exists(known.file())){renderNear();return;}
                    if(tab==0&&role!=0){begin(new Flow(this,role==2,false,null,"","",known,null,null));return;}
                    int choice=JOptionPane.showOptionDialog(this,deviceLabel(known.name()+"   ·   "+p.ip,known.kind()),
                        "Доверенное устройство",JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,
                        new String[]{"Показать мой экран","Запросить экран","Отмена"},null);
                    if(choice==0||choice==1)begin(new Flow(this,choice==0,false,null,"","",known,null,null));
                });
                entry.setIcon(deviceLabel("",known.kind()).getIcon());entry.setIconTextGap(10);
                entry.setHorizontalAlignment(SwingConstants.LEFT);entry.setToolTipText(p.ip);
                add(nearList,entry,4);
                if(tab==0&&role!=0)add(nearList,button("Подключиться с подтверждением",SOFT,INK,()->{
                    if(role==2)direct(p,true,"");
                    else if(near!=null){
                        status.setText("Запрос отправлен");
                        near.request(p.ip,()->SwingUtilities.invokeLater(()->{if(job==null)status.setText("Нет ответа от устройства");}));
                    }
                }),4);
                continue;
            }
            pref.put("kind."+p.name,p.kind);
            JButton item=button(p.name+(p.ios?"  ·  iOS":""),SOFT,INK,()->{
                int action=tab==0&&role!=0?(role==2?0:1):JOptionPane.showOptionDialog(this,deviceLabel(p.name+"   ·   "+p.ip,p.kind),"Подключение",JOptionPane.DEFAULT_OPTION,JOptionPane.PLAIN_MESSAGE,null,new String[]{"Показать мой экран","Запросить экран","Отмена"},null);
                if(p.ios){
                    if(action==0)offer(false);
                    else if(action==1){step(1,1);ip.setText(p.ip);pin.setText("");pin.requestFocusInWindow();status.setText("Введите код трансляции с iOS");}
                    return;
                }
                if(action==0)direct(p,true,"");else if(action==1&&near!=null){near.request(p.ip,()->SwingUtilities.invokeLater(()->{if(job==null)status.setText("Запрос показан на другом устройстве. Ждём ответа.");}),()->SwingUtilities.invokeLater(()->{if(job==null)status.setText("Нет ответа. Проверьте видимость устройства или введите код.");}));status.setText("Запрос отправлен");}
            });
            item.setIcon(deviceLabel("",p.kind).getIcon());item.setIconTextGap(10);item.setHorizontalAlignment(SwingConstants.LEFT);item.setToolTipText(p.ip);
            add(nearList,item,4);
        }
        if(nearList.getComponentCount()==0)add(nearList,label(shown.isEmpty()?"Ищем устройства в Wi-Fi…":"Знакомые устройства в списке ниже.",14,FAINT),6);
        nearList.revalidate();nearList.repaint();
    }
    static int monitorRateIndex(){return Math.max(0,Math.min(3,pref.getInt("monitorRate",pref.getBoolean("monitor60",true)?3:0)));}
    static int monitorFPS(){return new int[]{0,60,90,120}[monitorRateIndex()];}
    long nextUpdate;
    boolean manualUpdate;
    Release pendingUpdate;
    File pendingInstaller;
    void offerUpdate(){
        if(job!=null||pendingUpdate==null)return;
        Release release=pendingUpdate;File installer=pendingInstaller;
        pendingUpdate=null;pendingInstaller=null;
        String prompt=DesktopOS.MAC?"Показать архив flowly "+release.version+" в Finder?\nЗакройте flowly и замените приложение в «Программах».":"Установить flowly "+release.version+"? Приложение закроется.";
        if(JOptionPane.showConfirmDialog(this,prompt,"Обновление",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
        if(job!=null){pendingUpdate=release;pendingInstaller=installer;return;}
        status.setText("Проверяем обновление…");
        work(()->{
            try{
                if(!release.verified(installer))throw new IOException();
                SwingUtilities.invokeLater(()->{
                    if(job!=null){pendingUpdate=release;pendingInstaller=installer;return;}
                    try{DesktopOS.install(installer);status.setText("Архив обновления открыт в Finder");}
                    catch(IOException e){status.setText(DesktopOS.MAC?"Не удалось открыть Finder":"Не удалось запустить установщик");}
                });
            }catch(Exception e){SwingUtilities.invokeLater(()->status.setText("Проверка не прошла. Скачайте обновление заново."));}
        });
    }
    void update(boolean manual){
        manualUpdate|=manual;
        if(updating){if(manual)status.setText("Проверка или загрузка уже идёт…");return;}
        updating=true;if(manual)status.setText("Проверяем GitHub…");
        work(()->{
            try{
                Release r=DesktopOS.latest();
                if(r==null){
                    SwingUtilities.invokeLater(()->{
                        nextUpdate=System.currentTimeMillis()+3600000;
                        if(manualUpdate)status.setText("Установлена последняя версия");
                    });return;
                }
                SwingUtilities.invokeLater(()->status.setText("Скачиваем flowly "+r.version+"…"));
                Path dir=folder.getParent().resolve("updates");Files.createDirectories(dir);
                File file=dir.resolve(r.filename).toFile();r.download(file);
                SwingUtilities.invokeLater(()->{
                    nextUpdate=System.currentTimeMillis()+3600000;
                    pendingUpdate=r;pendingInstaller=file;
                    status.setText("Обновление "+r.version+" скачано");
                    offerUpdate();
                });
            }catch(Exception e){SwingUtilities.invokeLater(()->{
                nextUpdate=System.currentTimeMillis()+900000;
                if(job==null)status.setText("Обновление недоступно. Повтор через 15 минут.");
                if(manualUpdate&&JOptionPane.showConfirmDialog(this,"Не удалось получить обновление. Открыть GitHub?","flowly",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION)
                    try{Desktop.getDesktop().browse(URI.create(Release.page));}catch(Exception ignored){}
            });}finally{SwingUtilities.invokeLater(()->{updating=false;manualUpdate=false;});}
        });
    }
    void standby(){
        pref.putBoolean("listen",!listening);
        if(listening){listening=false;close(listener);}else startStandby();
        home(2);
    }
    void trustedRequest(DatagramSocket sock,DatagramPacket packet){trustedRequest(sock,packet,null);}
    synchronized void trustedRequest(DatagramSocket sock,DatagramPacket packet,CompletableFuture<byte[]> reply){
        try{
            if(job!=null||packet.getLength()!=60||!local(packet.getAddress()))return;
            byte[] data=packet.getData();
            byte[] nonce=Arrays.copyOf(data,28);ByteBuffer b=ByteBuffer.wrap(nonce);
            int kind=b.getInt();long when=b.getLong(),now=System.currentTimeMillis();
            if((kind!=SEND&&kind!=REQUEST)||when<now-90000||when>now+90000)return;
            for(Device dev:Net.devices()){
                if(when<=seen.getOrDefault(dev.file(),0L)||!MessageDigest.isEqual(Arrays.copyOfRange(data,28,60),dev.tag(1,nonce)))continue;
                seen.put(dev.file(),when);
                SwingUtilities.invokeLater(()->{
                    if(job!=null||listener!=sock||sock.isClosed()||!Files.exists(dev.file()))return;
                    setState(NORMAL);setVisible(true);toFront();
                    medium=1;role=kind==REQUEST?2:1;tab=0;
                    Flow f=new Flow(this,kind==REQUEST,false,null,"","",dev,nonce,(InetSocketAddress)packet.getSocketAddress());
                    f.directReply=reply;
                    begin(f);
                    if(kind==SEND&&reply!=null)reply.complete(new byte[]{1});
                });
                break;
            }
        }catch(Exception ignored){}
    }
    void startStandby(){
        if(listening)return;
        try{listener=new DatagramSocket(TRUST);}catch(IOException e){status.setText("Порт ожидания недоступен");return;}
        DatagramSocket sock=listener;listening=true;
        work(()->{
            try{
                while(!sock.isClosed()){
                    byte[] data=new byte[61];DatagramPacket packet=new DatagramPacket(data,61);sock.receive(packet);
                    trustedRequest(sock,packet);
                }
            }catch(Exception ignored){}
            finally{close(sock);SwingUtilities.invokeLater(()->{if(listener==sock){listening=false;if(tab==2&&job==null)home(2);}});}
        });
    }
    public static void main(String[] args){
        Diagnostics.install();
        appearance();UIManager.put("Button.arc",44);UIManager.put("Component.arc",22);
        UIManager.put("TextComponent.arc",22);UIManager.put("Component.focusWidth",1);
        UIManager.put("Component.focusColor",PURPLE);UIManager.put("defaultFont",font(15,false));
        SwingUtilities.invokeLater(()->new App().open());
    }
}
