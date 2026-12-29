package ru.merwleem.flowly;

import java.net.*;

// Compile against the Android 2.19.10 Link and Touch sources.
public final class KeyboardClient {
    public static void run(int port,String password,boolean cable,boolean tablet,boolean enabled)throws Exception{
        try(Socket s=new Socket(InetAddress.getLoopbackAddress(),port); Link link=new Link(s,null,password)){
            link.tls.setSoTimeout(6000);
            String name=(tablet?"\u200c":"\u200d")+"Android"+(cable?"":Link.V_IOS_POINTER+Link.V_IOS_ACK)+Link.V_TEXT;
            if(!"Windows".equals(link.names(name,cable))||link.keyboard!=enabled||!link.controlsSupported)
                throw new AssertionError("Android negotiation");
            if(!enabled)return;
            if(link.in.readUnsignedByte()!=Link.CONTROL||link.in.readLong()!=42)throw new AssertionError();
            link.touch(new Touch(42,"Привет 🌙"));
            if(link.in.readUnsignedByte()!=Link.NO_EDITOR)throw new AssertionError();
            if(link.in.readUnsignedByte()!=Link.CONTROL||link.in.readLong()!=0)throw new AssertionError();
        }
    }
}
