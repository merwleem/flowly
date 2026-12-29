package ru.merwleem.flowly;

import android.app.*;
import android.content.*;
import android.os.*;
import java.net.*;
import java.nio.*;
import java.util.Arrays;

public final class Standby extends Service {
    static volatile Standby running;
    static final int SERVICE=318,INCOMING=319;
    volatile DatagramSocket socket;
    volatile boolean stopped,listening;
    private NotificationManager manager;
    private android.net.wifi.WifiManager.MulticastLock wifi;
    static void example(Context context){
        PendingIntent open=PendingIntent.getActivity(context,66,new Intent(context,MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        context.getSystemService(NotificationManager.class).notify(321,new Notification.Builder(context,"invite")
            .setSmallIcon(R.drawable.ic_cast).setContentIntent(open).setContentTitle("flowly · Проверка уведомлений")
            .setContentText("Здесь появится приглашение на просмотр").setTimeoutAfter(20000).setAutoCancel(true).build());
    }
    private Session pending;
    @Override public IBinder onBind(Intent intent){return null;}
    private Notification.Builder notice(String channel,String title,String body){
        PendingIntent open=PendingIntent.getActivity(this,27,new Intent(this,MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,channel).setSmallIcon(R.drawable.ic_cast).setContentTitle(title)
            .setContentText(body).setContentIntent(open).setVisibility(Notification.VISIBILITY_PRIVATE);
    }
    @Override public void onCreate(){
        super.onCreate();manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("listen","Ожидание устройств",NotificationManager.IMPORTANCE_LOW));
        manager.createNotificationChannel(new NotificationChannel("invite","Приглашения на просмотр",NotificationManager.IMPORTANCE_HIGH));
        PendingIntent stop=PendingIntent.getService(this,33,new Intent(this,Standby.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder ongoing=notice("listen","flowly · Ожидание","Только доверенные устройства в локальной сети")
            .setOngoing(true).addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"Остановить",stop).build());
        if(Build.VERSION.SDK_INT>=31)ongoing.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        startForeground(SERVICE,ongoing.build());
        try{
            wifi=getApplicationContext().getSystemService(android.net.wifi.WifiManager.class).createMulticastLock("Pereliv:waiting");
            wifi.setReferenceCounted(false);wifi.acquire();
        }catch(RuntimeException ignored){}
        running=this;
        Lan.work("standby",this::listen);
        changed();
    }
    private void changed(){if(Session.ui instanceof MainActivity)((MainActivity)Session.ui).standbyChanged();}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null&&"stop".equals(intent.getAction())){
            Trusted.store(this).edit().putBoolean("listen",false).apply();stopSelf();
        }
        return START_NOT_STICKY;
    }
    private void listen(){
        try(DatagramSocket udp=new DatagramSocket(Trusted.PORT)){
            socket=udp;listening=true;Session.main.post(this::changed);
            while(!stopped){
                byte[] bytes=new byte[61];DatagramPacket p=new DatagramPacket(bytes,bytes.length);udp.receive(p);
                Session current=Session.active;
                if(p.getLength()!=60||!Lan.local(p.getAddress())||(current!=null&&!current.closed))continue;
                String key=Trusted.verify(this,bytes);
                if(key==null)continue;
                Session.main.post(()->accept(key,Arrays.copyOf(bytes,28),p.getAddress().getHostAddress(),p.getPort()));
            }
        }catch(Exception e){if(!stopped)Session.main.post(()->{
            android.widget.Toast.makeText(this,"Не удалось включить ожидание",android.widget.Toast.LENGTH_LONG).show();stopSelf();
        });}
    }
    // Discovery is already active while the app is visible. A foreground-service
    // notification may be unavailable, but the same signed challenge still works.
    static void receiveForeground(MainActivity ui,DatagramPacket packet){
        receiveForeground(ui,packet,null);
    }
    static void receiveForeground(MainActivity ui,DatagramPacket packet,java.util.concurrent.CompletableFuture<byte[]> reply){
        if(packet.getLength()!=60||!Lan.local(packet.getAddress()))return;
        try{
            byte[] data=Arrays.copyOf(packet.getData(),60);
            String key=Trusted.verify(ui,data);
            if(key==null)return;
            String address=packet.getAddress().getHostAddress();
            int port=packet.getPort();
            Session.main.post(()->{
                if(Session.ui!=ui||!ui.canReceiveHere()||!ui.availableForInvite()||ui.near==null||
                    !Trusted.store(ui).getBoolean("listen",true))return;
                accept(ui,running,key,Arrays.copyOf(data,28),address,port,reply);
            });
        }catch(Exception invalid){/* Ignore invalid discovery packets. */}
    }
    private void accept(String key,byte[] challenge,String ip,int port){
        if(stopped||running!=this)return;
        accept(this,this,key,challenge,ip,port,null);
    }
    private static void accept(Context context,Standby service,String key,byte[] challenge,String ip,int port,java.util.concurrent.CompletableFuture<byte[]> reply){
        if(Trusted.name(context,key).isEmpty())return;
        if(Session.ui instanceof MainActivity&&!((MainActivity)Session.ui).availableForInvite())return;
        long at=ByteBuffer.wrap(challenge).getLong(4);
        if(at<=Trusted.store(context).getLong("last."+key,0))return;
        if(Session.active!=null){
            if(!Session.active.closed)return;
            Session.active.dismiss();
        }
        if(Session.ui instanceof MainActivity){
            MainActivity ui=(MainActivity)Session.ui;
            if(ui.canReceiveHere()&&!ui.expecting(key))ui.prepareWireless();
        }
        Trusted.store(context).edit().putLong("last."+key,at).apply();
        boolean request=ByteBuffer.wrap(challenge).getInt()==Trusted.REQUEST;
        Session s=new Session(context,request,"",ip,History.prefs(context).getInt("quality",1));
        s.reverse=request;s.replyPort=port;
        s.directReply=reply;
        s.trusted=key;s.nonce=challenge;s.peer=Trusted.name(context,key);
        s.monitor=service!=null&&!request&&Trusted.monitor(context,key)&&(!visible()||
            (Session.ui instanceof MainActivity&&((MainActivity)Session.ui).expecting(key)));
        if(service!=null)service.pending=s;
        s.start();
        if(!request&&reply!=null)reply.complete(new byte[]{1});
        if(!request&&!s.monitor&&visible())ViewerService.keep(s);
    }
    static void announce(Session s){
        Standby service=running;
        if(service==null||service.pending!=s||s.closed)return;
        if(s.host){
            if(!visible())service.manager.notify(INCOMING,service.notice("invite","Запрос вашего экрана",
                "«"+s.peer+"» хочет посмотреть ваш экран. Откройте приложение.").setTimeoutAfter(120000).setAutoCancel(true).build());
            return;
        }
        if(s.monitor){
            if(!Trusted.monitor(service,s.trusted)){s.dismiss();return;}
            Intent show=MonitorActivity.intent(s);
            PendingIntent tap=PendingIntent.getActivity(service,(int)s.id,show,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            service.manager.notify(INCOMING,service.notice("invite","Беспроводной монитор","Нажмите, чтобы открыть трансляцию")
                .setContentIntent(tap).setTimeoutAfter(90000).setAutoCancel(true).build());
            // Android may decline a background start. Leave the notification until the surface is ready.
            try{service.startActivity(show);}catch(RuntimeException ignored){}
            return;
        }
        if(!visible())service.manager.notify(INCOMING,service.notice("invite","Входящая трансляция",
                "«"+s.peer+"» · Нажмите, чтобы открыть просмотр").setTimeoutAfter(90000).setAutoCancel(true).build());
    }
    static boolean visible(){
        return Session.ui instanceof MainActivity&&((MainActivity)Session.ui).readyToWatch();
    }
    static void clear(Session s){
        Standby service=running;
        if(service!=null&&service.pending==s){service.pending=null;service.manager.cancel(INCOMING);}
    }
    @Override public void onDestroy(){
        stopped=true;Lan.close(socket);
        try{if(wifi!=null&&wifi.isHeld())wifi.release();}catch(RuntimeException ignored){}
        Session s=Session.active;
        if(pending!=null&&!pending.closed)pending.dismiss();
        manager.cancel(INCOMING);running=null;changed();super.onDestroy();
    }
}
