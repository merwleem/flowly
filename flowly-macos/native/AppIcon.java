package ru.pereliv.flow;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;

/** PNG-backed ICNS, rendered at each native size from the shared Фолли artwork. */
public final class AppIcon {
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]);
        var buffer=new ByteArrayOutputStream();
        try(var blocks=new DataOutputStream(buffer)){
            int[] sizes={16,32,64,128,256,512,1024,32,64,256,512};
            String[] types={"icp4","icp5","icp6","ic07","ic08","ic09","ic10","ic11","ic12","ic13","ic14"};
            for(int i=0;i<sizes.length;i++){
                int n=sizes[i];
                var image=new BufferedImage(n,n,BufferedImage.TYPE_INT_ARGB);
                Graphics2D g=image.createGraphics();
                try{Bunny.draw(g,n*.06,n*.06,n*.88,0,Bunny.BLUE,Color.WHITE,new Color(0x23dcff));}
                finally{g.dispose();}
                var png=new ByteArrayOutputStream();ImageIO.write(image,"png",png);
                blocks.writeBytes(types[i]);blocks.writeInt(8+png.size());png.writeTo(blocks);
                if(n==512)Files.write(root.resolve("mark.png"),png.toByteArray());
            }
        }
        try(var file=new DataOutputStream(Files.newOutputStream(root.resolve("flowly.icns")))){
            file.writeBytes("icns");file.writeInt(buffer.size()+8);buffer.writeTo(file);
        }
    }
}
