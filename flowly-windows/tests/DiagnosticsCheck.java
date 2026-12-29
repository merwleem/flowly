package ru.pereliv.flow;

import java.nio.file.*;
import java.util.concurrent.atomic.AtomicBoolean;

// Run inside an isolated test profile only.
public class DiagnosticsCheck {
    public static void main(String[] args)throws Exception{
        if(!DesktopOS.data().normalize().startsWith(Path.of(args[0]).toAbsolutePath().normalize()))throw new AssertionError();
        if(args[1].equals("create")){
            AtomicBoolean delegated=new AtomicBoolean();
            Thread.setDefaultUncaughtExceptionHandler((thread,error)->delegated.set(true));
            Diagnostics.install();
            Diagnostics.phase("USB extend");
            Thread worker=new Thread(()->{
                throw new IllegalStateException("private message 192.168.3.12",new IOExceptionForTest("code 123456"));
            },"private-name");
            worker.start();worker.join();
            if(!delegated.get())throw new AssertionError();
        }else{
            String report=Diagnostics.report();
            if(!report.contains("USB extend")||!report.contains("IllegalStateException")||
                !report.contains("IOExceptionForTest")||!report.contains("DiagnosticsCheck.lambda")||
                report.contains("private")||report.contains("192.168")||report.contains("123456"))throw new AssertionError();
            Files.delete(DesktopOS.data().resolve("last-crash.txt"));
            if(Diagnostics.report().contains("USB extend"))throw new AssertionError();
            System.out.println(DesktopOS.PLATFORM+" crash, restart, redaction, cleanup OK");
        }
    }
    static class IOExceptionForTest extends RuntimeException{IOExceptionForTest(String value){super(value);}}
}
