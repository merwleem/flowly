package ru.merwleem.flowly;

import java.net.*;
import java.util.Map;

// Exercise the Android transport without requiring an Android UI.
public final class TrustedTablet {
    public static void request(int port,String password,String key,String pc,String tablet,int mode)throws Exception{
        try(Socket s=new Socket(InetAddress.getLoopbackAddress(),port); Link link=new Link(s,null,password)){
            link.names("\u200cTablet",false);
            link.screenKey(false,tablet,Map.of(key,pc),key);
            link.signal(Link.WAIT);
            if(link.in.readUnsignedByte()!=Link.WAIT)throw new AssertionError();
            link.signal(mode);
            link.out.writeInt(1600);link.out.writeInt(1000);link.out.writeBoolean(false);link.out.flush();
            for(long id:new long[]{42,0})
                if(link.in.readUnsignedByte()!=Link.CONTROL || link.in.readLong()!=id)throw new AssertionError();
        }
    }
}
