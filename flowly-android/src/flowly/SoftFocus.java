package ru.merwleem.flowly;

/** Three separable box passes, clamped edges, opaque RGB. */
final class SoftFocus {
    private SoftFocus(){}
    static void blur(int[] pixels,int w,int h,int radius){
        int[] temp=new int[pixels.length];
        for(int i=0;i<3;i++){
            horizontal(pixels,temp,w,h,radius);
            horizontal(temp,pixels,h,w,radius);
        }
    }
    private static void horizontal(int[] in,int[] out,int w,int h,int r){
        int span=2*r+1;
        for(int y=0;y<h;y++){
            int base=y*w,red=0,green=0,blue=0;
            for(int j=-r;j<=r;j++){
                int c=in[base+Math.min(w-1,Math.max(j,0))];
                red+=c>>16&255;green+=c>>8&255;blue+=c&255;
            }
            for(int x=0;x<w;x++){
                out[x*h+y]=0xff000000|(red/span<<16)|(green/span<<8)|blue/span;
                int a=in[base+Math.max(0,x-r)],b=in[base+Math.min(w-1,x+r+1)];
                red+=(b>>16&255)-(a>>16&255);
                green+=(b>>8&255)-(a>>8&255);
                blue+=(b&255)-(a&255);
            }
        }
    }
}
