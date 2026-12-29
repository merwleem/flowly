package ru.merwleem.flowly;

import java.net.*;

// Compile against the Android Link and Touch sources.
public final class KeyboardClient {
    public static void run(int port,String password,boolean cable,boolean tablet,boolean enabled)throws Exception{
        for(String bad:new String[]{"","\0","a\nb","\t","\u007f","\ud800","\udc00","x".repeat(1025)})
            if(new Touch(42,bad).valid())throw new AssertionError("Invalid text accepted");
        if(new Touch(0,"test").valid()||!new Touch(42,"🌙".repeat(512)).valid())
            throw new AssertionError("Grant or UTF-16 limit");
        try(Socket s=new Socket(InetAddress.getLoopbackAddress(),port); Link link=new Link(s,null,password)){
            link.tls.setSoTimeout(6000);
            String name=(tablet?"\u200c":"\u200d")+"Android"+(cable?"":Link.V_IOS_POINTER+Link.V_IOS_ACK)+Link.V_TEXT;
            if(!"Windows".equals(link.names(name,cable))||link.keyboard!=enabled||!link.controlsSupported)
                throw new AssertionError("Android negotiation");
            // Unsupported and rejected packets must not desynchronise the stream.
            if(!enabled)link.touch(new Touch(42,"unsupported"));
            link.touch(new Touch(0,"no grant"));
            link.touch(new Touch(42,"x".repeat(1025)));
            link.signal(Link.PING);
            if(!enabled)return;
            if(link.in.readUnsignedByte()!=Link.CONTROL||link.in.readLong()!=42)throw new AssertionError();
            link.touch(new Touch(42,"Привет 🌙"));
            if(link.in.readUnsignedByte()!=Link.NO_EDITOR)throw new AssertionError();
            if(link.in.readUnsignedByte()!=Link.CONTROL||link.in.readLong()!=0)throw new AssertionError();
        }
    }
}
