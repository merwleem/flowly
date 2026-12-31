package ru.merwleem.flowly;

import java.io.IOException;
import java.math.BigInteger;
import java.net.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.util.Date;
import javax.security.auth.x500.X500Principal;
import org.bouncycastle.cert.jcajce.*;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

final class Host {
    static ServerSocket screen(InetAddress primary) throws IOException,InterruptedException {
        try{return listenLan(ScreenPorts.DEFAULT,4,primary);}
        catch(BindException busy){
            // Retry the legacy port only once per offer cycle. The remaining
            // ports are independent of a previous session on the default port.
            for(int port:ScreenPorts.ALL){
                if(port==ScreenPorts.DEFAULT)continue;
                try{return bind(new InetSocketAddress(port),4);}
                catch(BindException occupied){
                    if(primary!=null)try{return bind(new InetSocketAddress(primary,port),4);}
                    catch(BindException alsoOccupied){}
                }
            }
            throw busy;
        }
    }

    // The certificate is pinned for one offer only. A shared AndroidKeyStore
    // alias can be replaced while another offer still needs its private key.
    static Link.Identity identity() throws Exception {
        KeyPairGenerator generator=KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair keys=generator.generateKeyPair();
        X500Principal name=new X500Principal("CN=flowly");
        long now=System.currentTimeMillis();
        JcaX509v3CertificateBuilder cert=new JcaX509v3CertificateBuilder(name,
            new BigInteger(128,new SecureRandom()).add(BigInteger.ONE),
            new Date(now-60000),new Date(now+86400000),name,keys.getPublic());
        X509Certificate leaf=new JcaX509CertificateConverter().getCertificate(
            cert.build(new JcaContentSignerBuilder("SHA256withECDSA").build(keys.getPrivate())));
        return new Link.Identity(keys.getPrivate(),leaf);
    }

    // A listener on loopback or another interface can block the wildcard bind
    // while the actual Wi-Fi address is free. Keep the port older viewers use.
    static ServerSocket listenLan(int port,int backlog,InetAddress primary) throws IOException,InterruptedException {
        try{return listen(new InetSocketAddress(port),backlog);}
        catch(BindException busy){
            if(primary==null)throw busy;
            return bind(new InetSocketAddress(primary,port),backlog);
        }
    }

    // Closing a cancelled offer runs on a worker. Allow it to release the port
    // before failing a quick refresh.
    static ServerSocket listen(InetSocketAddress endpoint,int backlog) throws IOException,InterruptedException {
        for(int attempt=0;;attempt++){
            try{return bind(endpoint,backlog);}
            catch(BindException busy){
                if(attempt>=4)throw busy;
                Thread.sleep(50L<<attempt);
            }
        }
    }

    private static ServerSocket bind(InetSocketAddress endpoint,int backlog)throws IOException{
        ServerSocket socket=new ServerSocket();
        try{
            socket.setReuseAddress(true);
            socket.bind(endpoint,backlog);
            return socket;
        }catch(IOException|RuntimeException ex){
            socket.close();
            throw ex;
        }
    }
}
