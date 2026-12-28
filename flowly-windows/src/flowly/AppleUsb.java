package ru.pereliv.flow;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import javax.xml.parsers.*;
import org.w3c.dom.*;

/** Apple Mobile Device Service, usbmux plist protocol. The tunnel carries the usual authenticated Link. */
final class AppleUsb {
    static final int PHONE_CODE=42782, PC_CODE=42783;
    static final class Waiting extends IOException {
        Waiting(String text){super(text);}
    }
    interface Service { Socket connect()throws IOException; }
    static Element query(Socket socket,String type,String fields) throws Exception {
        String text="<?xml version=\"1.0\" encoding=\"UTF-8\"?><plist version=\"1.0\"><dict>"
            +"<key>MessageType</key><string>"+type+"</string><key>ProgName</key><string>flowly</string>"
            +"<key>ClientVersionString</key><string>flowly 2.18</string><key>kLibUSBMuxVersion</key><integer>3</integer>"
            +fields+"</dict></plist>";
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
        socket.getOutputStream().write(ByteBuffer.allocate(bytes.length+16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(bytes.length+16).putInt(1).putInt(8).putInt(1).put(bytes).array());
        var in=new DataInputStream(socket.getInputStream());
        int n=Integer.reverseBytes(in.readInt());
        if(n<=16||n>262144||Integer.reverseBytes(in.readInt())!=1||Integer.reverseBytes(in.readInt())!=8
            ||Integer.reverseBytes(in.readInt())!=1)throw new IOException("Ошибка ответа Apple Mobile Device.");
        byte[] payload=new byte[n-16];in.readFully(payload);
        var f=DocumentBuilderFactory.newInstance();
        f.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING,true);
        f.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD,"");
        f.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd",false);
        f.setExpandEntityReferences(false);
        var root=f.newDocumentBuilder().parse(new ByteArrayInputStream(payload)).getDocumentElement();
        return (Element)root.getElementsByTagName("dict").item(0);
    }
    static Element value(Element dict,String key) throws IOException {
        boolean found=false;
        if(dict!=null)for(Node n=dict.getFirstChild();n!=null;n=n.getNextSibling()){
            if(!(n instanceof Element e))continue;
            if(found)return e;
            found=e.getTagName().equals("key")&&key.equals(e.getTextContent());
        }
        throw new IOException("В ответе Apple нет "+key);
    }
    static int device()throws Exception{return device(DesktopOS::apple);}
    static int device(Service service) throws Exception {
        try(Socket s=service.connect()){
            Element devices=value(query(s,"ListDevices",""),"DeviceList");
            int id=-1;
            for(Node n=devices.getFirstChild();n!=null;n=n.getNextSibling()){
                if(!(n instanceof Element device))continue;
                if(!"USB".equals(value(value(device,"Properties"),"ConnectionType").getTextContent()))continue;
                if(id!=-1)throw new IOException("Оставьте один iPhone или iPad по USB.");
                id=Integer.parseInt(value(device,"DeviceID").getTextContent());
            }
            if(id<0)throw new Waiting("Подключите iPhone и подтвердите «Доверять этому компьютеру».");
            return id;
        }
    }
    static UsbBridge.Peer open() throws Exception {
        return open(false);
    }
    // Never consume an existing phone-generated ticket while the desktop is waiting
    // for the user to enter a PC code. Both ports require the same authenticated Link.
    static UsbBridge.Peer open(boolean pcCode)throws Exception{return open(pcCode,DesktopOS::apple);}
    static UsbBridge.Peer open(boolean pcCode,Service service) throws Exception {
        int id=device(service);
        Socket s=service.connect();
        try{
            var result=query(s,"Connect","<key>DeviceID</key><integer>"+id+"</integer><key>PortNumber</key><integer>"
                +Short.toUnsignedInt(Short.reverseBytes((short)(pcCode?PC_CODE:PHONE_CODE)))+"</integer>");
            if(!"0".equals(value(result,"Number").getTextContent()))throw new Waiting(pcCode?
                "Ждём ввода кода на iPhone или iPad…":"На iPhone откройте код USB. Для показа запустите трансляцию.");
            return UsbBridge.readRole(s);
        }catch(Exception e){s.close();throw e;}
    }
}
