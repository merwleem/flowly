#include "../SwitchState.h"
#include "../Trackpad.h"
#include "../PairLayout.h"
#include "../Palette.h"
#include "../Pacing.h"
#include <assert.h>
#include <stdio.h>

static void checkColors(void){
    for(int dark=0;dark<2;dark++){
        Palette red=paletteFor(0xb42400,dark);
        Palette blue=paletteFor(0x1464da,dark);
        assert(red.paper!=blue.paper&&red.surface!=blue.surface);
        assert((red.paper>>16)>(red.paper&255)+30);
        assert((blue.paper&255)>(blue.paper>>16)+30);
        assert((red.surface>>16)>(red.surface&255));
        assert((red.tonal>>16)>(red.tonal&255));
        printf("#B42400 → %s paper #%06x, cards #%06x, primary #%06x\n",
            dark?"dark":"light",red.paper,red.surface,red.primary);
    }
    unsigned n=0;
    for(unsigned r=0;r<=255;r+=17)for(unsigned g=0;g<=255;g+=17)for(unsigned b=0;b<=255;b+=17){
        for(int dark=0;dark<2;dark++){
            assert(contrastRatio(chromeColor(r<<16|g<<8|b),0xffffff)>=5.2);
            Palette p=paletteFor(r<<16|g<<8|b,dark);
            assert(contrastRatio(p.primary,p.onPrimary)>=4.5);
            assert(contrastRatio(p.primary,p.soft)>=4.5);
            assert(contrastRatio(p.primary,p.paper)>=4.5);
            assert(contrastRatio(p.primary,p.surface)>=4.5);
            assert(contrastRatio(p.ink,p.tonal)>=4.5);
            assert(contrastRatio(p.ink,p.soft)>=4.5);
            assert(contrastRatio(p.muted,p.soft)>=4.5);
            assert(contrastRatio(p.muted,p.surface)>=4.5);
            assert(contrastRatio(p.warning,p.paper)>=4.5);
            n++;
        }
    }
    printf("%u light and dark palettes: text contrast >= 4.5:1\n",n);
}
static void checkFrames(void){
    uint8_t bytes[21];
    uint64_t grant=0x2847af0123456789ULL;
    double xy[]={0,1,.5,.75};
    assert(!pointerFrame(bytes,0,Click,xy,1,0));
    assert(!pointerFrame(bytes,grant,Click,NULL,1,0));
    assert(!pointerFrame(bytes,grant,TouchDown,xy,2,0));
    assert(!pointerFrame(bytes,grant,TouchMove,xy,3,0));
    assert(!pointerFrame(bytes,grant,TouchAdd,xy,1,0));
    assert(!pointerFrame(bytes,grant,TouchUp,xy,0,0));
    assert(!pointerFrame(bytes,grant,Wheel,xy,1,0));
    assert(!pointerFrame(bytes,grant,ZoomWheel,xy,1,5));
    assert(!pointerFrame(bytes,grant,Wheel,xy,1,-5));
    assert(!pointerFrame(bytes,grant,255,xy,1,0));
    assert(pointerFrame(bytes,grant,TouchCancel,NULL,0,0)==13);
    assert(bytes[0]==9&&!memcmp(bytes+1,&grant,8)&&bytes[9]==18&&!bytes[10]&&!bytes[11]&&!bytes[12]);
    assert(pointerFrame(bytes,grant,TouchAdd,xy,2,0)==21);
    assert(!memcmp(bytes+9,"\7\0\20\2\0\0\377\377\200\0\277\377",12));
    xy[0]=NAN;
    assert(!pointerFrame(bytes,grant,TouchMove,xy,1,0));
    puts("Gesture serialization and bounds OK");
}
static void checkPad(void){
    Pad pad={.x=.5,.y=.5};
    padBegin(&pad,1,115,237,0,1);
    assert(!padMove(&pad,116,237,0,1.08,375,667,1));
    assert(padEnd(&pad,1.1)==Click);
    padBegin(&pad,1,114,236,0,1.2);
    assert(pad.second&&padEnd(&pad,1.26)==Click);
    padBegin(&pad,1,114,236,0,2);
    assert(padEnd(&pad,2.7)==RightClick);
    padBegin(&pad,2,105,78,50,3);
    assert(padEnd(&pad,3.12)==RightClick);
    assert(!padEnd(&pad,3.13));
    padBegin(&pad,1,20,20,0,4);
    assert(padEnd(&pad,4.08)==Click);
    padBegin(&pad,1,21,21,0,4.21);
    assert(padMove(&pad,31,20,0,4.25,375,667,1)==BeginDrag);
    assert(padMove(&pad,32,28,0,4.3,375,667,1)==MoveDrag);
    assert(pad.x>.5&&pad.y>.5&&padEnd(&pad,4.48)==EndDrag);
    padBegin(&pad,1,40,40,0,5);
    assert(padMove(&pad,31,40,0,5.6,375,667,1)==BeginDrag);
    padCancel(&pad);
    assert(!padEnd(&pad,5.8)&&!pad.drag&&!pad.tapTime);
    padBegin(&pad,1,5,600,0,6);
    assert(padMove(&pad,375,0,0,6.1,375,667,1)==Hover);
    assert(pad.x==1&&pad.y==0&&!padEnd(&pad,6.11));
    padBegin(&pad,2,180,180,70,7);
    assert(!padMove(&pad,181,187,70,7.1,375,667,1));
    assert(padMove(&pad,181,195,70,7.2,375,667,1)==Wheel&&pad.steps==1);
    assert(padMove(&pad,181,165,83,7.3,375,667,1)==Wheel&&pad.steps==-2);
    assert(!padEnd(&pad,7.4));
    padBegin(&pad,2,180,180,70,8);
    assert(padMove(&pad,180,180,119,8.1,375,667,1)==ZoomWheel&&pad.steps==2);
    assert(padMove(&pad,180,190,20,8.2,375,667,1)==ZoomWheel&&pad.steps==-4);
    assert(!padEnd(&pad,8.4));
    assert(cursorDelta(10,700,1,375)>cursorDelta(10,100,1,375));
    assert(cursorDelta(10,300,1.58,375)>cursorDelta(10,300,.67,375));
    puts("Trackpad taps, drag, scroll, pinch, cancellation and sensitivity OK");
}
static void checkPacing(void){
    VideoPacing p={0};
    double t=41;
    assert(!acknowledgePicture(&p,t));
    assert(reservePicture(&p,t)&&reservePicture(&p,t+.01)&&!reservePicture(&p,t+.02));
    assert(!pictureDue(&p,t+.03,24));
    assert(acknowledgePicture(&p,t+.04)&&acknowledgePicture(&p,t+.05)&&!p.count);
    for(int i=0;i<80;i++){
        t+=.14;
        assert(reservePicture(&p,t)&&acknowledgePicture(&p,t+.13));
    }
    assert(p.level==3&&bitrateFor(0,0,p.level)==640000&&bitrateFor(0,1,p.level)==450000);
    assert(bitrateFor(1,1,p.level)==4000000);
    for(int i=0;i<600;i++){
        t+=.05;
        assert(reservePicture(&p,t)&&acknowledgePicture(&p,t+.01));
    }
    assert(!p.level&&bitrateFor(0,0,p.level)==1800000);
    for(int rate=30;rate<=60;rate+=30)for(int fps=20;fps<=30;fps+=2){
        VideoPacing stream={0};
        int total=0;
        for(int i=0;i<rate*20;i++)total+=pictureDue(&stream,1+i/(double)rate,fps);
        assert(total==20*fps);
    }
    assert(captureRate(0,0)==60&&captureRate(1,1)==60&&captureRate(0,1)==30);
    VideoPacing jitter={0};int admitted=0;
    for(int i=0;i<600;i++)admitted+=pictureDue(&jitter,1+i/60.+(i%2?.001:0),60);
    assert(admitted==600);
    assert(quarterTurns(1)==0&&quarterTurns(6)==1&&quarterTurns(3)==2&&quarterTurns(8)==3);
    puts("Pacing: 2 frames in flight, congestion and recovery, 20-60 fps targets OK");
}
static MorphRect interpolate(unsigned i,int side,MorphPart part,double t){
    MorphRect a=devicePart(i,side,part),b=devicePart(i+1,side,part);
    return (MorphRect){a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t,a.w+(b.w-a.w)*t,
                       a.h+(b.h-a.h)*t,a.r+(b.r-a.r)*t,a.alpha+(b.alpha-a.alpha)*t};
}
static void checkMorph(void){
    int seen[4][4]={0};
    for(unsigned i=0;i<PairCount;i++){
        const FormFactor *a=pairCycle[i],*b=pairCycle[(i+1)%PairCount];
        assert(a[0]!=a[1]&&!seen[a[0]][a[1]]++);
        assert((a[0]==b[0])!=(a[1]==b[1]));
        for(int step=0;step<=100;step++){
            double t=step/100.,middle=linkCenter(i)*(1-t)+linkCenter(i+1)*t;
            for(int side=0;side<2;side++){
                MorphRect body=interpolate(i,side,Rim,t);
                MorphRect screen=interpolate(i,side,Glass,t),icon=interpolate(i,side,Badge,t);
                assert(fabs((side?body.x-middle:middle-body.x-body.w)-30)<.001);
                assert(icon.x>screen.x&&icon.y>screen.y);
                assert(icon.x+icon.w<screen.x+screen.w&&icon.y+icon.h<screen.y+screen.h);
                for(MorphPart part=Neck;part<PartCount;part++){
                    MorphRect r=interpolate(i,side,part,t);
                    assert(r.w>0&&r.h>0&&r.x>=0&&r.y>=0&&r.x+r.w<=380&&r.y+r.h<=150);
                    assert(side?r.x>=middle+15:r.x+r.w<=middle-15);
                }
            }
        }
    }
    assert(seen[PadBlack][PhoneBlack]&&seen[PhoneBlack][PadBlack]);
    printf("%d unique device pairs, geometry, connection and loop seam OK\n",PairCount);
}
static void checkSwitch(void){
    for(int on=0;on<=1;on++){
        double x=on?65.5:13.5;
        int direction=on?-1:1;
        SwitchTouch tap={.start=x,.initial=on};
        assert(switchRelease(&tap,x,true)==!on);
        assert(switchRelease(&tap,x+direction*4,true)==!on);
        SwitchTouch drag={.start=x,.initial=on};
        assert(switchMove(&drag,x+direction*ThumbTravel/2)==.5);
        assert(switchRelease(&drag,x+direction*ThumbTravel,true)==!on);
        assert(switchRelease(&drag,x+direction*ThumbTravel,false)==on);
        assert(switchRelease(&drag,x,true)==on);
        SwitchTouch flick={.start=x,.initial=on};
        assert(switchRelease(&flick,x+direction*32,true)==!on);
        for(int inverse=0;inverse<=1;inverse++){
            bool stored=switchPreference(!on,inverse);
            assert(stored==(inverse?on:!on));
            assert(switchPreference(stored,inverse)==!on);
        }
    }
    puts("Switch: tap, drag, flick, release outside, reversal and preference round trip OK");
}
int main(void){
    checkSwitch();checkMorph();checkFrames();checkPad();checkColors();checkPacing();return 0;
}
