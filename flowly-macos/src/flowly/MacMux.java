package ru.pereliv.flow;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.channels.*;
import java.nio.file.Path;

/** JSSE requires a java.net.Socket. Pair two private loopback endpoints before
 * relaying the Apple daemon's Unix socket, then close the one-shot listener. */
final class MacMux {
    static Socket connect(Path path)throws IOException{
        var loop=InetAddress.getByName("127.0.0.1");
        SocketChannel unix=SocketChannel.open(StandardProtocolFamily.UNIX);
        SocketChannel client=null,relay=null;
        try(var listener=ServerSocketChannel.open(StandardProtocolFamily.INET)){
            unix.connect(UnixDomainSocketAddress.of(path));
            listener.bind(new InetSocketAddress(loop,0),1);
            client=SocketChannel.open(StandardProtocolFamily.INET);
            client.bind(new InetSocketAddress(loop,0));
            client.socket().connect(listener.getLocalAddress(),1200);
            relay=listener.accept();
            if(!client.getLocalAddress().equals(relay.getRemoteAddress())||
               !client.getRemoteAddress().equals(relay.getLocalAddress()))throw new IOException("USB socket mismatch");
            relay.socket().setTcpNoDelay(true);
            Socket socket=client.socket();
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(3500);
            SocketChannel channel=relay;
            Net.work(()->copy(unix,channel));
            Net.work(()->copy(channel,unix));
            return socket;
        }catch(IOException|RuntimeException e){
            Net.close(unix);Net.close(client);Net.close(relay);throw e;
        }
    }

    private static void copy(SocketChannel in,SocketChannel out){
        try{
            ByteBuffer block=ByteBuffer.allocateDirect(65536);
            while(in.read(block)>=0){
                block.flip();
                while(block.hasRemaining())out.write(block);
                block.clear();
            }
        }catch(IOException ignored){}
        finally{Net.close(in);Net.close(out);}
    }
}
