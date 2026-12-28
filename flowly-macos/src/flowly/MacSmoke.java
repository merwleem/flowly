package ru.pereliv.flow;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import javax.swing.*;

/** CI entry point invoked only with --self-test. No capture, pairing, input or LAN activity. */
public final class MacSmoke {
    public static void main(String[] args){
        try{
            if(!System.getProperty("os.name").startsWith("Mac")||Runtime.version().feature()!=21)
                throw new AssertionError("Unexpected platform");
            if(!Path.of(System.getProperty("java.home")).toRealPath().equals(Path.of("runtime").toRealPath()))
                throw new AssertionError("Wrong Java home");
            for(Path exe:new Path[]{Path.of(DesktopOS.FFMPEG).toAbsolutePath(),UsbBridge.bundled()}){
                if(exe==null||!Files.isExecutable(exe))throw new AssertionError("Missing executable");
                var p=new ProcessBuilder(exe.toString(),exe.endsWith("adb")?"version":"-version")
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                if(!p.waitFor(10,TimeUnit.SECONDS)||p.exitValue()!=0)throw new AssertionError(exe);
            }
            MacNative.API.flow_primary();
            Net.identity();
            SwingUtilities.invokeAndWait(()->{
                App.appearance();App app=new App();
                try{
                    app.step(2,0);app.cableTimer.stop();
                    app.root.setSize(1000,700);
                    var image=new BufferedImage(1000,700,BufferedImage.TYPE_INT_RGB);
                    Graphics2D g=image.createGraphics();
                    try{app.root.doLayout();app.root.printAll(g);}finally{g.dispose();}
                    if(app.isShowing()||app.near!=null||app.listening)throw new AssertionError("Unexpected startup");
                }finally{app.dispose();}
            });
            System.out.println("flowly "+DesktopOS.VERSION+" "+DesktopOS.PLATFORM+": bundled JVM, bridge, Swing, TLS identity, FFmpeg and ADB OK");
            System.exit(0);
        }catch(Throwable failure){failure.printStackTrace();System.exit(1);}
    }
}
