package ru.pereliv.flow;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Only the USB transport (-d). Never run shell commands on Android or change ADB settings. */
final class UsbBridge {
    record Peer(Socket socket,boolean host){}
    static Path bundled(){
        try{
            Path location=Path.of(UsbBridge.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path root=Files.isDirectory(location)?location:location.getParent();
            Path dir=root.resolve("adb");
            if(DesktopOS.MAC)return Files.isExecutable(dir.resolve("adb"))?dir.resolve("adb"):null;
            for(String file:List.of("adb.exe","AdbWinApi.dll","AdbWinUsbApi.dll")){
                if(!Files.isRegularFile(dir.resolve(file)))return null;
            }
            return dir.resolve("adb.exe");
        }catch(Exception e){return null;}
    }
    static Path find(String selected){
        Path builtin=bundled();
        if(builtin!=null)return builtin;
        try{
            Path file=Path.of(selected);
            if(file.isAbsolute()&&file.getFileName().toString().equalsIgnoreCase(DesktopOS.ADB)
                    &&Files.isRegularFile(file)&&(!DesktopOS.MAC||Files.isExecutable(file)))return file;
        }catch(InvalidPathException ignored){}
        return null;
    }
    // ADB's localabstract endpoint is separate from the screen stream.
    // Readiness alone never grants screen access. A ticket only exists after tapping Connect.
    static String probe(Path exe,String selector)throws IOException{
        if(!"device".equals(run(exe,selector,"get-state")))throw new IOException("Подтвердите отладку по USB на Android.");
        String raw=run(exe,selector,"forward","tcp:0","localabstract:ru.merwleem.flowly.stable.cable.v1");
        if(!raw.matches("[0-9]{1,5}"))throw new IOException("Не удалось открыть канал ADB");
        try(Socket s=new Socket()){
            s.connect(new InetSocketAddress("127.0.0.1",Integer.parseInt(raw)),1200);s.setSoTimeout(1600);
            DataInputStream in=new DataInputStream(s.getInputStream());
            if(in.readInt()!=0x46555332)throw new IOException();
            String ticket=in.readUTF();
            if(ticket.isEmpty())return "";
            if(!ticket.matches("[0-9a-f]{32}"))throw new IOException();
            return ticket;
        }catch(Exception e){throw new IOException("Откройте «Кабель» в flowly на Android. Можно ввести код вручную.");}
        finally{try{run(exe,selector,"forward","--remove","tcp:"+raw);}catch(IOException ignored){}}
    }
    static String run(Path exe,String... args)throws IOException{
        var cmd=new ArrayList<String>();cmd.add(exe.toString());cmd.addAll(List.of(args));
        Process process=new ProcessBuilder(cmd).directory(exe.toAbsolutePath().getParent().toFile()).redirectErrorStream(true).start();
        try{
            if(!process.waitFor(12,TimeUnit.SECONDS))throw new IOException("ADB не отвечает. Проверьте отладку по USB.");
            String out=new String(process.getInputStream().readNBytes(4096),StandardCharsets.UTF_8).trim();
            if(process.exitValue()!=0){
                if(out.contains("unauthorized"))throw new IOException("Разрешите отладку на Android. Ждём подтверждения…");
                if(out.contains("more than one"))throw new IOException("Оставьте подключённым одно устройство USB.");
                throw new IOException(DesktopOS.MAC?"ADB не видит Android. Проверьте кабель и отладку по USB.":"ADB не видит устройство. Проверьте кабель, отладку и драйвер USB.");
            }
            return out.substring(out.lastIndexOf('\n')+1).trim();
        }catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IOException("Подключение отменено",ex);}
        finally{process.destroyForcibly();}
    }
    static Peer open(Path exe)throws IOException{
        if(!run(exe,"-d","get-state").equals("device"))throw new IOException("Подтвердите отладку на Android.");
        return forward(exe,"-d");
    }
    static Peer forward(Path exe,String selector)throws IOException{
        String raw=run(exe,selector,"forward","tcp:0","tcp:42782");
        if(!raw.matches("[0-9]{1,5}"))throw new IOException("Обновите Platform-Tools.");
        try{return acceptRole(Integer.parseInt(raw));}
        finally{
            try{run(exe,selector,"forward","--remove","tcp:"+raw);}
            catch(IOException ignored){/* ADB also releases the mapping when the cable is removed. */}
        }
    }
    static Peer acceptRole(int port)throws IOException{
        Socket s=new Socket();
        try{
            s.connect(new InetSocketAddress("127.0.0.1",port),3000);
            s.setSoTimeout(5000);
            return readRole(s);
        }catch(IOException e){
            s.close();throw new IOException("На Android нажмите «Подключиться по USB» и оставьте код открытым.",e);
        }
    }
    static Peer readRole(Socket s)throws IOException{
        var in=new DataInputStream(s.getInputStream());
        if(in.readInt()!=0x46555331)throw new IOException("Неизвестный ответ USB");
        int role=in.readUnsignedByte();
        if(role!=1&&role!=2)throw new IOException("Неизвестный режим USB");
        return new Peer(s,role==2);
    }
}
