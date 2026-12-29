package ru.merwleem.flowly;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.util.Log;
import android.view.*;
import java.io.IOException;
import java.nio.ByteBuffer;

public final class ScreenService extends Service {
    private static final String CHANNEL="show_screen";
    private Session owner;
    private volatile MediaProjection projection;
    private volatile Point input=new Point();
    private volatile Point encoded=new Point();
    private volatile boolean confirmedSize=Build.VERSION.SDK_INT<34;
    boolean matchesScreen(Point screen){
        return running&&confirmedSize&&input.equals(screen)&&encoded.equals(screen);
    }
    private void sizeChanged(Point size){
        if(!size.equals(input)&&owner!=null)owner.inputGrant=0;
        input=size;
    }
    private volatile boolean running;
    private DisplayManager displays;
    private boolean registered;
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))finishShow("Экран выключен. Трансляция остановлена.");
        }
    };
    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        public void onStop(){finishShow(Session.ENDED);}
        public void onCapturedContentResize(int width,int height){
            if(width>0&&height>0){
                sizeChanged(new Point(width,height));
                confirmedSize=true;
            }
        }
    };
    private final DisplayManager.DisplayListener rotation=new DisplayManager.DisplayListener(){
        public void onDisplayAdded(int id){}
        public void onDisplayRemoved(int id){}
        public void onDisplayChanged(int id){
            if(id==Display.DEFAULT_DISPLAY&&Build.VERSION.SDK_INT<34)measureScreen();
        }
    };
    private void measureScreen(){
        WindowManager wm=getSystemService(WindowManager.class);
        if(Build.VERSION.SDK_INT>=30){
            Rect r=wm.getMaximumWindowMetrics().getBounds();
            sizeChanged(new Point(r.width(),r.height()));
        }else{
            Point p=new Point();wm.getDefaultDisplay().getRealSize(p);sizeChanged(p);
        }
    }
    public IBinder onBind(Intent intent){return null;}

    void beginSound(Session s){
        MediaProjection p=projection;
        if(Build.VERSION.SDK_INT>=29&&s==owner&&running&&p!=null&&s.sendAudio)
            Lan.work("sound",()->Sound.Capture.run(s,p));
    }
    void refreshNotice(Session s){
        if(running&&owner==s&&!s.closed)try{foreground(s);}catch(Exception ignored){}
    }
    private void foreground(Session s){
        NotificationManager manager=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Показ экрана",NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Управление активной трансляцией");
        manager.createNotificationChannel(channel);
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),flags);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,ScreenService.class)
                .setAction("STOP").putExtra("id",s.id),flags);
        Notification.Builder b=new Notification.Builder(this,CHANNEL)
                .setContentTitle(s.allowInput?"Показ и управление экраном":"Идёт показ экрана")
                .setContentText((s.allowInput?"Может управлять · ":"Смотрит · ")+s.peer+(s.sendAudio?" · Со звуком":""))
                .setSmallIcon(R.drawable.ic_cast).setContentIntent(open)
                .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"Остановить",stop).build())
                .setColor(Colors.seed(this,History.prefs(this).getInt("palette",0))).setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE).setOngoing(true).setShowWhen(true).setUsesChronometer(true);
        if(s.allowInput){
            PendingIntent disable=PendingIntent.getService(this,2,new Intent(this,ScreenService.class)
                    .setAction("REVOKE").putExtra("id",s.id),flags);
            b.addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"Запретить управление",disable).build());
        }
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if(Build.VERSION.SDK_INT>=29)startForeground(11,b.build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(11,b.build());
    }

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        long id=intent==null?0:intent.getLongExtra("id",0);
        if(intent!=null&&"REVOKE".equals(intent.getAction())){
            if(owner!=null&&owner.id==id)owner.revoke();
            else if(owner==null)stopSelf();
            return START_NOT_STICKY;
        }
        if(intent!=null&&"STOP".equals(intent.getAction())){
            if(owner!=null&&owner.id==id)finishShow(Session.ENDED);
            else if(owner==null)stopSelf();
            return START_NOT_STICKY;
        }
        Session s=Session.active;
        if(owner!=null)return START_NOT_STICKY;
        if(s==null||s.id!=id||s.closed||s.phase!=Session.Phase.PERMIT||intent==null){
            stopSelf();return START_NOT_STICKY;
        }
        owner=s;s.service=this;
        try{
            if(!TouchService.available())s.allowInput=false;
            foreground(s);
            Intent data=intent.getParcelableExtra("consent");
            if(data==null)throw new IllegalStateException();
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,data);
            if(projection==null)throw new IllegalStateException();
            projection.registerCallback(callback,Session.main);
            displays=getSystemService(DisplayManager.class);
            displays.registerDisplayListener(rotation,Session.main);
            measureScreen();
            IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,f,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenOff,f);
            registered=true;
            running=true;
            s.live();
            Lan.work("video",()->encode(s));
        }catch(Exception e){
            Log.w("Pereliv","Projection",e);
            finishShow("Android не разрешил захват экрана. Повторите подключение и подтвердите показ.");
        }
        return START_NOT_STICKY;
    }
    private void finishShow(String why){
        if(owner!=null&&!owner.closed)owner.end(why,Link.END);
    }
    void halt(Session s){
        if(s!=owner)return;
        running=false;
        if(registered){try{unregisterReceiver(screenOff);}catch(Exception ignored){}registered=false;}
        if(displays!=null)displays.unregisterDisplayListener(rotation);
        MediaProjection p=projection;projection=null;
        if(p!=null){
            try{p.unregisterCallback(callback);p.stop();}catch(Exception ignored){}
        }
        s.service=null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    @Override public void onTaskRemoved(Intent i){finishShow(Session.ENDED);}
    @Override public void onDestroy(){
        finishShow(Session.ENDED);
        super.onDestroy();
    }

    private static byte[] parameter(MediaFormat format,String key){
        ByteBuffer b=format.getByteBuffer(key);
        if(b==null)return new byte[0];
        ByteBuffer copy=b.duplicate();
        byte[] data=new byte[copy.remaining()];copy.get(data);return data;
    }

    private final class Encoder {
        int w,h;
        MediaCodec codec;
        Surface surface;
        int ceiling;
        boolean dynamic;
        void open(Point p,int mode,int fps,boolean desktop,boolean usb) throws Exception {
            int edge=new int[]{960,1280,1920}[mode];
            int shortSide=new int[]{540,720,1080}[mode];
            int bitrate=FrameRate.bitrate(mode,fps);
            if(desktop&&usb)bitrate=new int[]{8000000,15000000,28000000}[mode]*(fps>=60?4:3)/4;
            if(fps>60)bitrate=(int)(bitrate*(fps==120?1.52:1.28));
            if(desktop&&usb&&History.prefs(getApplicationContext()).getBoolean("sharpUsb",false))
                bitrate=Math.min(64000000,(int)(bitrate*1.6));
            float scale=Math.min(1f,Math.min(edge/(float)Math.max(p.x,p.y),shortSide/(float)Math.min(p.x,p.y)));
            w=Math.max(32,Math.round(p.x*scale/16f)*16);
            h=Math.max(32,Math.round(p.y*scale/16f)*16);
            MediaFormat f=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,w,h);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            f.setInteger(MediaFormat.KEY_BIT_RATE,bitrate);
            f.setInteger(MediaFormat.KEY_FRAME_RATE,fps);
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
            f.setInteger(MediaFormat.KEY_PRIORITY,0);
            if(desktop){
                f.setInteger(MediaFormat.KEY_LATENCY,0);
                f.setInteger(MediaFormat.KEY_OPERATING_RATE,fps);
                f.setInteger(MediaFormat.KEY_PROFILE,MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
                f.setFloat(MediaFormat.KEY_I_FRAME_INTERVAL,.5f);
            }
            if(Build.VERSION.SDK_INT>=29)f.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
            f.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER,100000L);
            if(Build.VERSION.SDK_INT>=29)f.setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER,(float)fps);
            codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            if(fps>30){
                MediaCodecInfo.VideoCapabilities video=codec.getCodecInfo()
                        .getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).getVideoCapabilities();
                if(video!=null&&!video.areSizeAndRateSupported(w,h,fps))
                    throw new IllegalArgumentException("Frame rate unsupported at this resolution");
            }
            int max=codec.getCodecInfo().getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                .getVideoCapabilities().getBitrateRange().getUpper();
            ceiling=Math.min(bitrate,max);
            f.setInteger(MediaFormat.KEY_BIT_RATE,ceiling);
            dynamic=History.prefs(getApplicationContext()).getBoolean("adaptiveRate",true);
            codec.configure(f,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface=codec.createInputSurface();
            codec.start();
        }
        void close(){
            if(codec!=null){
                try{codec.stop();}catch(Exception ignored){}
                try{codec.release();}catch(Exception ignored){}
            }
            if(surface!=null)surface.release();
        }
    }

    // Old iOS viewers lack an H.264 display layer. Use only one projection
    // and a bounded ImageReader, and sample the newest image at most 12 times/s.
    private void legacyPictures(Session s,int dpi)throws IOException,InterruptedException{
        VirtualDisplay vd=null;
        ImageReader reader=null;
        Point current=new Point();
        Bitmap bitmap=null;ByteBuffer packed=null;
        java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream(65536);
        try{
            while(running&&!s.closed){
                Point next=input;
                if(reader==null||!next.equals(current)){
                    s.inputGrant=0;
                    if(vd!=null)vd.setSurface(null);
                    if(reader!=null)reader.close();
                    current=next;
                    double k=Math.min(1.,800./Math.max(current.x,current.y));
                    int w=Math.max(32,(int)Math.round(k*current.x)),h=Math.max(32,(int)Math.round(k*current.y));
                    reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,3);
                    if(vd==null)vd=projection.createVirtualDisplay("flowly",w,h,dpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,Session.main);
                    else{vd.resize(w,h,dpi);vd.setSurface(reader.getSurface());}
                    if(vd==null)throw new IOException("No projection");
                    if(bitmap!=null)bitmap.recycle();
                    bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                    data.reset();encoded=current;s.encoderFps=12;s.resized(w,h);
                    s.link.legacySize(w,h);
                }
                long start=SystemClock.elapsedRealtime();
                boolean fresh=false;
                try(Image frame=reader.acquireLatestImage()){
                    if(frame!=null&&!s.hidden){
                        Image.Plane plane=frame.getPlanes()[0];
                        if(plane.getPixelStride()!=4)throw new IOException("Pixel format");
                        ByteBuffer raw=plane.getBuffer();
                        int row=bitmap.getWidth()*4,stride=plane.getRowStride();
                        if(row==stride)bitmap.copyPixelsFromBuffer(raw);
                        else{
                            if(packed==null||packed.capacity()!=row*bitmap.getHeight())packed=ByteBuffer.allocate(row*bitmap.getHeight());
                            packed.clear();
                            for(int y=0;y<bitmap.getHeight();y++){
                                raw.limit(y*stride+row);raw.position(y*stride);packed.put(raw);
                            }
                            packed.flip();bitmap.copyPixelsFromBuffer(packed);
                        }
                        fresh=true;
                    }
                }
                if(fresh&&current.equals(input)){
                    data.reset();
                    if(!bitmap.compress(Bitmap.CompressFormat.JPEG,72,data))throw new IOException("JPEG");
                    s.link.legacyFrame(data);s.videoStarted();
                }
                if(data.size()>0&&s.allowInput&&s.inputGrant==0&&confirmedSize&&current.equals(input)){
                    if(matchesScreen(TouchService.realSize(getSystemService(WindowManager.class))))s.giveInput();
                    else s.post(s::revoke);
                }
                Thread.sleep(Math.max(1,84-(SystemClock.elapsedRealtime()-start)));
            }
        }finally{
            if(vd!=null)vd.release();
            if(reader!=null)reader.close();
            if(bitmap!=null)bitmap.recycle();
        }
    }

    private void encode(Session s){
        VirtualDisplay display=null;
        Encoder enc=null;
        StreamBudget budget=new StreamBudget();
        int mode=-1,rate=-1;
        Point current=new Point();
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        byte[] bytes=new byte[256*1024];
        int dpi=getResources().getConfiguration().densityDpi;
        boolean sentConfig=false;
        long started=0;
        try{
            if(s.link.legacyViewer){legacyPictures(s,dpi);return;}
            boolean skipUntilSync=false;
            while(running&&!s.closed){
                Point next=input;
                if(enc==null||!next.equals(current)||mode!=s.quality||rate!=s.rateIndex){
                    s.inputGrant=0;
                    if(display!=null)display.setSurface(null);
                    if(enc!=null)enc.close();
                    current=next;mode=s.quality;rate=s.rateIndex;
                    int attempt=rate;
                    budget=new StreamBudget();
                    for(;;){
                        enc=new Encoder();
                        try{
                            int fps=FrameRate.RATES[attempt];
                            try{enc.open(current,mode,fps,s.link!=null&&"pc".equals(s.link.peerType),s.wired);}
                            catch(Exception unsupported){
                                if(s.link==null||!"pc".equals(s.link.peerType))throw unsupported;
                                enc.close();enc=new Encoder();enc.open(current,mode,fps,false,s.wired);
                            }
                            s.encoderFps=fps;
                            break;
                        }catch(Exception problem){
                            enc.close();enc=null;
                            attempt=FrameRate.slower(attempt);
                            if(attempt>=0)continue;
                            if(mode==0)throw problem;
                            attempt=rate;mode--;s.quality=mode;
                        }
                    }
                    if(!running||s.closed)break;
                    if(display==null){
                        display=projection.createVirtualDisplay("flowly",enc.w,enc.h,dpi,
                                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,enc.surface,null,Session.main);
                        if(display==null)throw new IllegalStateException("Display failed");
                    }else{
                        display.resize(enc.w,enc.h,dpi);
                        display.setSurface(enc.surface);
                    }
                    sentConfig=false;started=SystemClock.elapsedRealtime();
                    encoded=current;
                    s.resized(enc.w,enc.h);
                }
                MediaCodec codec=enc.codec;
                if(s.requestFrame){
                    s.requestFrame=false;
                    Bundle sync=new Bundle();sync.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME,0);
                    try{codec.setParameters(sync);}catch(RuntimeException ignored){}
                }
                int index=codec.dequeueOutputBuffer(info,21000);
                if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat f=codec.getOutputFormat();
                    byte[] sps=parameter(f,"csd-0"),pps=parameter(f,"csd-1");
                    if(sps.length>0){
                        s.link.config(enc.w,enc.h,sps,pps);sentConfig=true;
                    }
                }else if(index>=0){
                    try{
                        if(info.size<=0)continue;
                        ByteBuffer b=codec.getOutputBuffer(index);
                        if(b==null||info.size>Link.MAX_FRAME)throw new IllegalStateException("Invalid encoder buffer");
                        if((info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)!=0){
                            if(!sentConfig){
                                byte[] csd=new byte[info.size];b.get(csd);
                                s.link.config(enc.w,enc.h,csd,new byte[0]);sentConfig=true;
                            }
                            continue;
                        }
                        if(!sentConfig)throw new IllegalStateException("Missing AVC configuration");
                        if(bytes.length<info.size)bytes=new byte[info.size];
                        b.get(bytes,0,info.size);
                    }finally{codec.releaseOutputBuffer(index,false);}
                    if(!s.closed&&!s.hidden){
                        boolean key=(info.flags&MediaCodec.BUFFER_FLAG_KEY_FRAME)!=0;
                        if(skipUntilSync&&!key)continue;
                        long writeStart=System.nanoTime();
                        skipUntilSync=!s.link.readyVideo(key?95:38);
                        if(!skipUntilSync)s.link.frame(bytes,info.size,info.presentationTimeUs,info.flags);
                        if(enc.dynamic&&budget.sample(writeStart,skipUntilSync)){
                            Bundle settings=new Bundle();
                            settings.putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE,(int)((long)enc.ceiling*budget.percent()/100));
                            try{codec.setParameters(settings);}catch(RuntimeException refused){enc.dynamic=false;}
                        }
                        if(skipUntilSync){s.requestFrame=true;continue;}
                        s.videoStarted();
                        if(s.allowInput&&s.inputGrant==0&&confirmedSize){
                            Point screen=TouchService.realSize(getSystemService(WindowManager.class));
                            if(matchesScreen(screen))s.giveInput();
                            else if(encoded.equals(input)){
                                s.post(()->{
                                    if(!matchesScreen(TouchService.realSize(getSystemService(WindowManager.class))))s.revoke();
                                });
                            }
                        }
                    }
                }else if(!sentConfig&&SystemClock.elapsedRealtime()-started>15000){
                    throw new IllegalStateException("Encoder timed out");
                }
            }
        }catch(Exception e){
            if(!s.closed){
                Log.w("Pereliv","Encoder",e);
                s.fail(e instanceof IOException?Session.DISCONNECTED:
                        "Не удалось запустить передачу видео. Выберите качество «Лёгкое» и повторите подключение.");
            }
        }finally{
            if(display!=null)try{display.release();}catch(Exception ignored){}
            if(enc!=null)enc.close();
        }
    }
}
