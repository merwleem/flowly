package ru.pereliv.flow;

import com.sun.jna.platform.win32.Crypt32Util;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;

/** Platform bindings selected at build time. macOS supplies its own implementation. */
final class DesktopOS {
    static final boolean MAC=false;
    static final String VERSION="2.19.11", PLATFORM="Windows x64", ADB="adb.exe", FFMPEG="ffmpeg.exe";
    static final String APPLE="Apple Devices или iTunes", PEN="Windows Ink";
    static final String SETTINGS="ms-settings:display", CAPTURE_FAILURE="Проверьте дисплей и разблокируйте Windows.";
    static final String CONTROL_FAILURE="Нет доступа к мыши. Доступен только показ.";
    static Path data(){return Path.of(System.getenv("LOCALAPPDATA"),"Pereliv");}
    static String name(){return Optional.ofNullable(System.getenv("COMPUTERNAME")).orElse("Windows");}
    static byte[] protect(byte[] b){return Crypt32Util.cryptProtectData(b);}
    static byte[] unprotect(byte[] b){return Crypt32Util.cryptUnprotectData(b);}
    static Socket apple() throws IOException {
        Socket s=new Socket();
        try {
            s.connect(new InetSocketAddress("127.0.0.1",27015),1200);
            s.setSoTimeout(3500);
            return s;
        }catch(IOException e){
            s.close();
            throw new IOException("Запустите Apple Devices или iTunes и службу Apple Mobile Device.");
        }
    }
    static void setupDisplay(App app){Driver.offer(app);}
    static boolean canCapture(){return true;}
    static boolean canControl(){return true;}
    static boolean hasSound(){return true;}
    static void privacy(App app){}
    static Release latest()throws Exception{return Release.latest(true);}
    static void install(File installer)throws IOException{
        new ProcessBuilder(installer.getAbsolutePath()).directory(installer.getParentFile()).start();
        System.exit(0);
    }
}
