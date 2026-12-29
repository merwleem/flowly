package ru.merwleem.flowly;

import android.bluetooth.*;
import android.content.Context;
import android.content.Intent;
import android.view.MotionEvent;
import android.os.Handler;
import android.os.Looper;

/** One foreground viewing session, one locally confirmed Bluetooth host. */
@android.annotation.TargetApi(28)
final class IPhoneMouse implements BluetoothProfile.ServiceListener {
    // HID Generic Desktop / Mouse, 3 buttons + relative X/Y/wheel, no report ID.
    private static final byte[] MOUSE={
        5,1,9,2,(byte)161,1,9,1,(byte)161,0,5,9,25,1,41,3,21,0,37,1,
        117,1,(byte)149,3,(byte)129,2,117,5,(byte)149,1,(byte)129,3,
        5,1,9,48,9,49,9,56,21,(byte)129,37,127,117,8,(byte)149,3,
        (byte)129,6,(byte)192,(byte)192};
    final MainActivity owner;
    final Session session;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final MousePad pad=new MousePad(this::report);
    private BluetoothAdapter adapter;
    private BluetoothHidDevice hid;
    private BluetoothDevice pending,target;
    private boolean closed,registered;
    private final Runnable timeout=()->fail("Мышь не подключена. Повторите сопряжение в AssistiveTouch.");
    IPhoneMouse(MainActivity owner,Session session){this.owner=owner;this.session=session;}
    boolean active(){return !closed&&target!=null&&valid();}
    private boolean valid(){return !closed&&Session.active==session&&!session.closed&&session.phase==Session.Phase.WATCH;}
    void start(){
        try{
            adapter=owner.getSystemService(BluetoothManager.class).getAdapter();
            if(adapter!=null&&adapter.isEnabled()&&adapter.getProfileProxy(owner,this,BluetoothProfile.HID_DEVICE)){
                main.postDelayed(timeout,135000);return;
            }
        }catch(RuntimeException ignored){}
        fail("Включите Bluetooth и проверьте поддержку HID на Android.");
    }
    public void onServiceConnected(int type,BluetoothProfile profile){
        if(!valid()){adapter.closeProfileProxy(type,profile);return;}
        hid=(BluetoothHidDevice)profile;
        try{
            BluetoothHidDeviceAppSdpSettings info=new BluetoothHidDeviceAppSdpSettings(
                "flowly","Bluetooth mouse","merwleem",BluetoothHidDevice.SUBCLASS1_MOUSE,MOUSE);
            if(hid.registerApp(info,null,null,owner.getMainExecutor(),events))return;
        }catch(RuntimeException ignored){}
        fail("Android не разрешил режим Bluetooth-мыши.");
    }
    public void onServiceDisconnected(int type){fail("Служба Bluetooth отключена.");}
    private final BluetoothHidDevice.Callback events=new BluetoothHidDevice.Callback(){
        @Override public void onAppStatusChanged(BluetoothDevice host,boolean ok){
            if(!valid())return;
            registered=ok;
            if(!ok){fail("Режим мыши отключён.");return;}
            try{
                if(host!=null&&hid.getConnectionState(host)==BluetoothProfile.STATE_CONNECTED){ask(host);return;}
                owner.startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                    .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,120),95);
            }catch(RuntimeException e){fail("Не удалось включить видимость Bluetooth.");}
        }
        @Override public void onConnectionStateChanged(BluetoothDevice device,int state){
            if(!valid()||device==null)return;
            if(state==BluetoothProfile.STATE_CONNECTED)ask(device);
            if(state==BluetoothProfile.STATE_DISCONNECTED&&(device.equals(target)||device.equals(pending)))fail("Мышь отключена.");
        }
    };
    private void ask(BluetoothDevice device){
        if(target!=null||pending!=null)return;
        try{
            pending=device;
            String name=device.getName();
            owner.confirmMouse(this,name==null?"Bluetooth":name,()->{
                if(!valid()||!device.equals(pending))return;
                try{
                    if(hid.getConnectionState(device)==BluetoothProfile.STATE_CONNECTED&&device.getBondState()==BluetoothDevice.BOND_BONDED){
                        main.removeCallbacks(timeout);target=device;pending=null;
                        owner.mouseReady(this);return;
                    }
                }catch(RuntimeException ignored){}
                fail("Сначала завершите сопряжение по Bluetooth.");
            });
        }catch(RuntimeException e){fail("Не удалось подтвердить устройство.");}
    }
    private void report(int buttons,int dx,int dy,int wheel){
        if(!active()||!owner.hasWindowFocus())return;
        try{if(hid.sendReport(target,0,new byte[]{(byte)buttons,(byte)dx,(byte)dy,(byte)wheel}))return;}
        catch(RuntimeException ignored){}
        main.post(()->fail("Не удалось передать движение мыши."));
    }
    void handle(MotionEvent event,float density){
        int action=event.getActionMasked();
        double x=event.getX()/density,y=event.getY()/density;
        if(action==MotionEvent.ACTION_DOWN)pad.begin(x,y,event.getEventTime());
        else if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_POINTER_DOWN)
            pad.move(x,y,event.getPointerCount()>1,event.getEventTime());
        else if(action==MotionEvent.ACTION_UP)pad.end();
        else pad.cancel();
    }
    void release(){
        pad.cancel();
        if(target!=null&&hid!=null)try{hid.sendReport(target,0,new byte[4]);}catch(RuntimeException ignored){}
    }
    private void fail(String message){if(!closed)owner.stopMouse(this,message);}
    void close(){
        if(closed)return;
        closed=true;main.removeCallbacks(timeout);release();
        if(hid!=null){
            try{if(registered)hid.unregisterApp();}catch(RuntimeException ignored){}
            try{adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE,hid);}catch(RuntimeException ignored){}
        }
        target=pending=null;hid=null;
    }
}
