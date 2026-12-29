package ru.merwleem.flowly;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Crash-only storage, independent of any Activity or active connection. */
public final class FlowlyApplication extends Application {
    static final String FILE="flowly-android.txt";
    private static volatile String stage="launch";
    private static final AtomicBoolean writing=new AtomicBoolean();
    static void phase(String value){stage=value;}
    private static File crash(Context c){return new File(c.getNoBackupFilesDir(),"last-crash.txt");}
    static String stamp(long time){
        SimpleDateFormat fmt=new SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'",Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));return fmt.format(new Date(time));
    }
    static String header(){
        return "flowly 2.19.12 / Android API "+Build.VERSION.SDK_INT+" / "+Build.SUPPORTED_ABIS[0];
    }
    @Override public void onCreate(){
        super.onCreate();
        Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try{
                if(writing.compareAndSet(false,true)){
                    try{record(error);}finally{writing.set(false);}
                }
            }catch(Throwable ignored){}finally{
                if(previous!=null)previous.uncaughtException(thread,error);
                else android.os.Process.killProcess(android.os.Process.myPid());
            }
        });
    }
    private void record(Throwable error)throws IOException{
        File dst=crash(this),tmp=new File(dst.getParentFile(),"last-crash.tmp");
        try(FileOutputStream file=new FileOutputStream(tmp)){
            PrintWriter out=new PrintWriter(new OutputStreamWriter(file,StandardCharsets.UTF_8));
            out.println(header());out.println(stamp(System.currentTimeMillis())+" / "+stage);
            // Exception messages can contain typed text, file names and endpoints.
            for(int n=0;error!=null&&n<4;n++,error=error.getCause()){
                out.println(error.getClass().getName());
                int count=0;
                for(StackTraceElement e:error.getStackTrace()){
                    if(++count>40)break;
                    out.println("  "+e.getClassName()+"."+e.getMethodName()+":"+e.getLineNumber());
                }
            }
            out.flush();if(out.checkError())return;file.getFD().sync();
        }
        Files.move(tmp.toPath(),dst.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    static void clear(Context c)throws IOException{
        Files.deleteIfExists(crash(c).toPath());
        if(!c.getSharedPreferences("diagnostics",0).edit().putLong("cleared",System.currentTimeMillis()).commit())throw new IOException();
    }
    static byte[] report(Context c)throws IOException{
        StringBuilder text=new StringBuilder(header()).append("\n").append(stamp(System.currentTimeMillis())).append(" / ").append(stage).append("\n\n");
        File f=crash(c);boolean found=false;
        if(f.isFile()){
            text.append(new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8));found=true;
        }
        if(Build.VERSION.SDK_INT>=30){
            try{
                long after=c.getSharedPreferences("diagnostics",0).getLong("cleared",0);
                ActivityManager am=c.getSystemService(ActivityManager.class);
                for(ApplicationExitInfo info:am.getHistoricalProcessExitReasons(c.getPackageName(),0,8)){
                    if(info.getTimestamp()<=after)continue;
                    int reason=info.getReason();
                    String kind=reason==ApplicationExitInfo.REASON_CRASH_NATIVE?"native crash":
                        reason==ApplicationExitInfo.REASON_ANR?"ANR":
                        reason==ApplicationExitInfo.REASON_CRASH?"Java crash":
                        reason==ApplicationExitInfo.REASON_LOW_MEMORY?"low memory":null;
                    if(kind!=null){
                        text.append("\nAndroid / ").append(stamp(info.getTimestamp())).append(" / ").append(kind)
                            .append(" / status ").append(info.getStatus()).append("\n");found=true;
                    }
                }
            }catch(RuntimeException ignored){}
        }
        if(!found)text.append("Сохранённых отчётов о сбоях нет.\n");
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }
    static void share(Activity a)throws IOException{
        Uri uri=Inbox.create(a,FILE);
        try{
            try(FileOutputStream f=new FileOutputStream(Inbox.items.get(uri))){f.write(report(a));}
            Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM,uri);
            send.setClipData(ClipData.newRawUri("flowly",uri));send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(send,"Отправить отчёт · @merwleem"));
        }catch(IOException|RuntimeException e){Inbox.discard(uri);throw e;}
    }
}
