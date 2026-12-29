package ru.merwleem.flowly;
import java.net.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.io.*;
class Mobile {
    public static void main(String[] args)throws Exception{
        var ks=KeyStore.getInstance("PKCS12");
        try(var f=new FileInputStream(args[0])){ks.load(f,args[1].toCharArray());}
        var id=new Link.Identity((PrivateKey)ks.getKey("test",args[1].toCharArray()),(X509Certificate)ks.getCertificate("test"));
        for(String mode:new String[]{"tap","jpeg","feedbackSend","directSend"}){
            boolean direct=mode.equals("directSend"),host=!mode.endsWith("Send");
            try(var server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
                Process proc=new ProcessBuilder("build/session",mode,""+server.getLocalPort(),host?"0":direct?"3":"2").inheritIO().start();
                server.setSoTimeout(5000);
                try(var socket=server.accept();var ch=new Link(socket,host?id:null,"012345")){
                    socket.setSoTimeout(5000);
                    ch.names("\u200dAndroid"+(host?"":(direct?Link.V_IOS_POINTER:"")+Link.V_IOS_ACK+Link.V_TEXT),false);
                    ch.screenKey(host,"0123456789abcdef0123456789abcdef",java.util.Map.of(),"");
                    if(!ch.controlsSupported||ch.legacyViewer!=mode.equals("jpeg")||ch.iosFeedback==host)throw new AssertionError(mode);
                    if(host){
                        ch.signal(Link.WAIT);
                        if(ch.legacyViewer){
                            ch.legacySize(400,800);
                            var data=new ByteArrayOutputStream();data.write(new byte[]{1,2,3});
                            ch.legacyFrame(data);
                        }
                        long grant=0xfedcba9876543210L;
                        ch.control(grant);
                        for(int k:new int[]{4,5,6,2,3,18}){
                            if(ch.in.read()!=Link.GESTURE)throw new AssertionError();
                            Touch t=Touch.read(ch.in);
                            if(t.kind!=k||t.grant!=grant||(k==4&&Math.abs(t.xy[0]-.25)>.001))throw new AssertionError();
                        }
                        ch.control(0);
                    }else{
                        if(ch.in.read()!=Link.WAIT||ch.in.read()!=Link.FRAME||ch.in.readInt()!=3)throw new AssertionError();
                        ch.in.readFully(new byte[15]);ch.receivedVideo();
                        if(direct){
                            if(!ch.iosSender||ch.multi||!ch.liveGestures||!ch.holdUpdates)throw new AssertionError("iOS input flags");
                            if(ch.in.read()!=Link.CONTROL)throw new AssertionError("grant");
                            long g=ch.in.readLong();
                            if(g==0)throw new AssertionError();
                            ch.touch(new Touch(g,Touch.START,1,new float[]{0,1}));
                            ch.touch(new Touch(g,Touch.MOVE,16,new float[]{.5f,.5f}));
                            ch.touch(new Touch(g,Touch.UP,24,new float[]{1,0}));
                            ch.touch(new Touch(g,Touch.START,1,new float[]{0,1}));
                            ch.touch(new Touch(g,Touch.CANCEL,0,new float[0]));
                            if(ch.in.read()!=Link.CONTROL||ch.in.readLong()!=0)throw new AssertionError("revoke");
                        }
                    }
                    if(ch.in.read()!=Link.PING||proc.waitFor()!=0)throw new AssertionError();
                    System.out.println("Android / iOS "+mode+" OK");
                }
            }
        }
    }
}
