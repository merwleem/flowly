package ru.merwleem.flowly;

import android.content.*;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.*;
import java.io.*;

/** Foreground-only rendezvous. No LAN socket and no permanently stored USB credentials. */
final class CableStatus implements Closeable {
    private static final String ENDPOINT="ru.merwleem.flowly.stable.cable.v1";
    private final LocalServerSocket server;
    private volatile boolean closed;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable connected;
    CableStatus(Runnable connected)throws IOException{
        this.connected=connected;
        server=new LocalServerSocket(ENDPOINT);
        Lan.work("usb-status",this::listen);
    }
    static boolean debugging(Context ctx){
        // Some builds mask ADB_ENABLED even for enabled debugging. Zero is inconclusive.
        try{
            if(android.provider.Settings.Global.getInt(ctx.getContentResolver(),
                    android.provider.Settings.Global.ADB_ENABLED,0)==1)return true;
        }catch(RuntimeException ignored){}
        try{
            Intent i=ctx.registerReceiver(null,new IntentFilter("android.hardware.usb.action.USB_STATE"));
            return i!=null&&i.getBooleanExtra("adb",false);
        }catch(RuntimeException ignored){return false;}
    }
    private void listen(){
        while(!closed){
            try(LocalSocket peer=server.accept()){
                // Only adbd (shell). An ordinary Android app must not be able to obtain a ticket.
                if(closed||peer.getPeerCredentials().getUid()!=2000)continue;
                main.post(()->{if(!closed)connected.run();});
                DataOutputStream out=new DataOutputStream(peer.getOutputStream());
                out.writeInt(0x46555332);
                Session session=Session.active;
                String value=closed||session==null?"":session.offerTicket();
                out.writeUTF(value);out.flush();
            }catch(IOException e){if(!closed)SystemClock.sleep(120);}
        }
    }
    @Override public void close(){
        closed=true;
        try{android.system.Os.shutdown(server.getFileDescriptor(),android.system.OsConstants.SHUT_RDWR);}catch(Exception ignored){}
        try{server.close();}catch(IOException ignored){}
    }
}
