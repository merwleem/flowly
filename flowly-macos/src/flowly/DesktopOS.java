package ru.pereliv.flow;

import java.awt.Desktop;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.crypto.*;
import javax.crypto.spec.*;
import javax.swing.*;

final class DesktopOS {
    static final boolean MAC=true;
    static final String VERSION="2.18.1", ADB="adb", FFMPEG="ffmpeg";
    static final boolean ARM=Set.of("aarch64","arm64").contains(System.getProperty("os.arch"));
    static final String PLATFORM="macOS · "+(ARM?"Apple Silicon":"Intel");
    static final String SUFFIX="-macOS-"+(ARM?"arm64":"x86_64")+".zip";
    static final String APPLE="Подключите устройство к Mac", PEN="Перо · Quartz";
    static final String SETTINGS="x-apple.systempreferences:com.apple.preference.displays";
    static final String CAPTURE_FAILURE="Разрешите запись экрана для flowly в настройках macOS и перезапустите приложение.";
    static final String CONTROL_FAILURE="Чтобы управлять Mac, разрешите flowly универсальный доступ в настройках macOS.\nПодключитесь заново. Пока доступен только показ.";
    static Path data(){return Path.of(System.getProperty("user.home"),"Library","Application Support","flowly");}
    static String name(){
        try{
            Process p=new ProcessBuilder("/usr/sbin/scutil","--get","ComputerName").start();
            if(!p.waitFor(1,TimeUnit.SECONDS)){p.destroyForcibly();return "Mac";}
            String s=new String(p.getInputStream().readNBytes(512),StandardCharsets.UTF_8)
                .replaceAll("[|<>\\p{C}]","").strip();
            if(!s.isEmpty()&&s.length()<=32)return s;
        }catch(Exception ignored){}
        return "Mac";
    }

    // The pair file contains a version, nonce and ciphertext. The wrapping
    // key never goes into Preferences, arguments or the application bundle.
    private static SecretKey master;
    private static synchronized SecretKey master(boolean create)throws GeneralSecurityException{
        if(master!=null)return master;
        byte[] raw=new byte[32];
        try{
            if(MacNative.API.flow_key(raw,create?1:0)!=0)throw new GeneralSecurityException("Связка ключей недоступна");
            return master=new SecretKeySpec(raw,"AES");
        }finally{Arrays.fill(raw,(byte)0);}
    }
    static byte[] seal(SecretKey key,byte[] plain)throws GeneralSecurityException{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key);
        byte[] iv=cipher.getIV();
        if(iv.length!=12)throw new GeneralSecurityException();
        byte[] data=cipher.doFinal(plain);
        return ByteBuffer.allocate(13+data.length).put((byte)1).put(iv).put(data).array();
    }
    static byte[] open(SecretKey key,byte[] buf)throws GeneralSecurityException{
        if(buf.length<29||buf[0]!=1)throw new GeneralSecurityException();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,buf,1,12));
        return cipher.doFinal(buf,13,buf.length-13);
    }
    static byte[] protect(byte[] b)throws GeneralSecurityException{return seal(master(true),b);}
    static byte[] unprotect(byte[] b)throws GeneralSecurityException{return open(master(false),b);}
    static Socket apple()throws IOException{
        try{return MacMux.connect(Path.of("/var/run/usbmuxd"));}
        catch(IOException e){throw new IOException("Проверьте, виден ли iPhone или iPad в Finder, и подтвердите доверие к Mac.",e);}
    }
    static boolean canCapture(){return MacNative.API.flow_access(1)!=0;}
    static boolean canControl(){return MacNative.API.flow_access(2)!=0;}
    static boolean hasSound(){
        try{return Integer.parseInt(System.getProperty("os.version").split("\\.")[0])>=13;}
        catch(NumberFormatException e){return false;}
    }
    static void privacy(App app){
        String[] panes={"ScreenCapture","Accessibility","LocalNetwork"};
        int answer=JOptionPane.showOptionDialog(app,
            "Для показа Mac разрешите запись экрана, для управления — универсальный доступ.\nДля поиска по Wi-Fi на macOS 15 и новее разрешите локальную сеть.\nПосле изменения доступа перезапустите flowly.",
            "Разрешения macOS",JOptionPane.DEFAULT_OPTION,JOptionPane.INFORMATION_MESSAGE,null,
            new String[]{"Запись экрана","Универсальный доступ","Локальная сеть","Готово"},"Готово");
        if(answer<0||answer>=panes.length)return;
        try{Desktop.getDesktop().browse(URI.create("x-apple.systempreferences:com.apple.preference.security?Privacy_"+panes[answer]));}
        catch(Exception e){app.status.setText("Откройте Системные настройки → Конфиденциальность и безопасность.");}
    }
    static void setupDisplay(App app){
        var outputs=DisplayTarget.list();
        LinkedHashMap<String,String> labels=new LinkedHashMap<>();
        labels.put("Создать виртуальный дисплей flowly","");
        outputs.forEach((key,info)->labels.put(key+"   ·   "+info,key));
        String last=App.pref.get("vddOutput","");
        String selected=(String)JOptionPane.showInputDialog(app,
            "Выберите дисплей для режима «Второй монитор».\nВиртуальный экран создаётся на время сеанса.\nМожно выбрать подключённый дисплей без видеоповтора.",
            "Менеджер мониторов",JOptionPane.PLAIN_MESSAGE,null,labels.keySet().toArray(),
            labels.entrySet().stream().filter(e->e.getValue().equals(last)).map(Map.Entry::getKey).findFirst().orElse(labels.keySet().iterator().next()));
        if(selected!=null)App.pref.put("vddOutput",labels.get(selected));
    }
    static Release latest()throws Exception{return Release.latest(SUFFIX,VERSION);}
    static void install(File file)throws IOException{
        new ProcessBuilder("/usr/bin/open","-R",file.getAbsolutePath()).start();
    }
}
