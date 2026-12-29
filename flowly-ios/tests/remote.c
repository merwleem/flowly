#include "ContactProbe.h"
#include <assert.h>
#include <stdio.h>
int main(void){
    const double expected[4][2]={{.125,.75},{.75,.875},{.875,.25},{.25,.125}};
    uint64_t grant=178;
    for(int r=0;r<4;r++){
        Probe record={0};
        LocalPointer p={.context=&record,.send=probe,.turns=r};
        uint8_t bytes[21];double xy[4]={.125,.75,.3,.2};
        int n=pointerFrame(bytes,grant,TouchDown,xy,1,0)-1;
        assert(n==16);
        assert(localPointerInput(&p,0,bytes+1,n)&&!record.calls);
        assert(localPointerInput(&p,grant+1,bytes+1,n)&&!record.calls);
        assert(!localPointerInput(&p,grant,bytes+1,n-1)&&!record.calls);
        assert(localPointerInput(&p,grant,bytes+1,n)&&record.calls==1&&p.held);
        assert(nearPoint(record,expected[r][0],expected[r][1]));
        assert(!localPointerInput(&p,grant,bytes+1,n));
        for(int i=0;i<60;i++){
            n=pointerFrame(bytes,grant,TouchMove,xy,1,0)-1;
            assert(localPointerInput(&p,grant,bytes+1,n)&&p.held);
        }
        n=pointerFrame(bytes,grant,TouchUp,xy,1,0)-1;
        assert(localPointerInput(&p,grant,bytes+1,n)&&!p.held);
        assert(!localPointerInput(&p,grant,bytes+1,n));
        n=pointerFrame(bytes,grant,TouchAdd,xy,2,0)-1;
        assert(!localPointerInput(&p,grant,bytes+1,n));
        n=pointerFrame(bytes,grant,TouchDown,xy,1,0)-1;
        record.fail=1;
        assert(!localPointerInput(&p,grant,bytes+1,n)&&!p.held);
        record.fail=0;
        assert(localPointerInput(&p,grant,bytes+1,n)&&p.held);
        localPointerClose(&p);
        assert(record.kind==TouchCancel&&!p.send&&!p.held);
        assert(localPointerInput(&p,grant,bytes+1,n)&&record.kind==TouchCancel);
    }
    puts("Direct touch: all rotations, grant, malformed frames, hold, release, cancellation and closed session OK");
}
