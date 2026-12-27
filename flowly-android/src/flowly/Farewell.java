package ru.merwleem.flowly;

/** All times in seconds. Use the same timeline on the overlay and at rest. */
final class Farewell {
    static final float END=2.10f;
    static float ease(double seconds,double start,double end){
        double x=Math.max(0,Math.min(1,(seconds-start)/(end-start)));
        return (float)(x*x*(3-2*x));
    }
    static float arrive(double t){return ease(t,.19,.56);}
    static float slide(double t){return ease(t,1.19,END);}
    static float reveal(double t){return ease(t,1.24,2.01);}
    static float dim(double t){return (.34f+.44f*ease(t,0,.4f))*(1-reveal(t));}
    static float zoom(double t){
        return .72f+.28f*arrive(t)+.055f*(ease(t,.29,.51)-ease(t,.51,.73));
    }
    static float wink(double t){
        double u=t%3.8;
        return ease(u,.52,.67)-ease(u,.83,1.02);
    }
    static float drop(double t){return ease(t%3.8,.66,1.51);}
    static float opacity(double t){
        double u=t%3.8;
        return ease(u,.58,.81)-ease(u,1.17,1.51);
    }
    private Farewell(){}
}
