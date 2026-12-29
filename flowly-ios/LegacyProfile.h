#pragma once
#include <math.h>

typedef struct { int width,height,jpeg; } LegacyProfile;
static inline LegacyProfile legacyProfile(int extend,int arm32,int limit,int longer,int shorter,int jpeg){
    // Use the driver's 960x720 mode on Retina 4:3 iPads. Avoid 1280x960
    // AVC at desktop frame rates on the A5X, even over USB.
    if(extend&&arm32){
        if(limit>960)limit=960;
        jpeg=1;
    }
    int w=limit<longer?limit:longer;
    return (LegacyProfile){w,(int)lround((double)w*shorter/longer),jpeg};
}
