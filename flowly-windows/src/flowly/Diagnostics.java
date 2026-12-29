package ru.pereliv.flow;

import java.awt.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;

/** Windows + macOS. Never include a Throwable message, file path, peer name or invite. */
final class Diagnostics {
    private static volatile String stage="launch";
    private static final AtomicBoolean writing=new AtomicBoolean();
    private static Path file(){return DesktopOS.data().resolve("last-crash.txt");}
    static void phase(String value){stage=value;}
    static void install(){
        Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try{record(error);}finally{
                if(previous!=null)previous.uncaughtException(thread,error);
            }
        });
    }
    private static String header(){
        return "flowly "+DesktopOS.VERSION+" / "+DesktopOS.PLATFORM+" "+System.getProperty("os.version")
            +" / Java "+Runtime.version()+"\n"+Instant.now()+" / "+stage+"\n";
    }
    static void record(Throwable error){
        if(!writing.compareAndSet(false,true))return;
        Path tmp=null;
        try{
            Path dst=file();
            Files.createDirectories(dst.getParent());
            tmp=Files.createTempFile(dst.getParent(),"report-",".tmp");
            try(var writer=Files.newBufferedWriter(tmp,StandardCharsets.UTF_8)){
                writer.write(header());
                for(int n=0;error!=null&&n<5;n++,error=error.getCause()){
                    writer.write(error.getClass().getName()+"\n");
                    int lines=0;
                    for(var frame:error.getStackTrace()){
                        if(++lines>50)break;
                        writer.write("  "+frame.getClassName()+"."+frame.getMethodName()+":"+frame.getLineNumber()+"\n");
                    }
                }
            }
            try{Files.move(tmp,dst,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING);}
        }catch(Throwable ignored){}finally{
            writing.set(false);
            if(tmp!=null)try{Files.deleteIfExists(tmp);}catch(Exception ignored){}
        }
    }
    static String report()throws IOException{
        Path f=file();
        return header()+"\n"+(Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)&&Files.size(f)<256*1024?
            Files.readString(f):"Сохранённых отчётов о сбоях нет.\n");
    }
    static void show(JFrame owner){
        try{
            String content=report();
            var preview=new JTextArea(content,12,42);preview.setEditable(false);preview.setCaretPosition(0);
            Object[] body={"После сохранения отправьте файл @merwleem в Telegram.",new JScrollPane(preview)};
            int action=JOptionPane.showOptionDialog(owner,body,"Журнал сбоев",JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE,null,new String[]{"Сохранить .txt","Открыть Telegram","Очистить","Закрыть"},null);
            if(action==1){
                Desktop.getDesktop().browse(URI.create("https://t.me/merwleem"));return;
            }
            if(action==2){Files.deleteIfExists(file());return;}
            if(action!=0)return;
            JFileChooser chooser=new JFileChooser();
            chooser.setSelectedFile(new File(DesktopOS.MAC?"flowly-mac.txt":"flowly-windows.txt"));
            if(chooser.showSaveDialog(owner)!=JFileChooser.APPROVE_OPTION)return;
            Path dst=chooser.getSelectedFile().toPath();
            if(!dst.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".txt"))dst=Path.of(dst+".txt");
            if(Files.exists(dst)){
                if(JOptionPane.showConfirmDialog(owner,"Заменить существующий файл?","Журнал сбоев",JOptionPane.YES_NO_OPTION)!=0)return;
                Files.writeString(dst,content,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
            }else Files.writeString(dst,content,StandardOpenOption.CREATE_NEW);
            JOptionPane.showMessageDialog(owner,"Отчёт сохранён. Его можно прикрепить к сообщению @merwleem.");
        }catch(Exception e){JOptionPane.showMessageDialog(owner,"Не удалось выполнить действие. Проверьте доступ к файлу или браузеру.");}
    }
}
