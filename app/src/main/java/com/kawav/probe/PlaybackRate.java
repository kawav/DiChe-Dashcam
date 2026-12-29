package com.kawav.probe;

/** Store rates in tenths to avoid accumulating floating point error. */
final class PlaybackRate {
    static final int MIN=1,NORMAL=10,MAX=50;
    static int step(int rate,int direction){
        if(direction==0)return NORMAL;
        if(direction>0&&rate==MIN)return 2;
        return Math.max(MIN,Math.min(MAX,rate+direction*2));
    }
    static long wall(long mediaMs,int rate){return mediaMs*NORMAL/rate;}
    static long media(long wallMs,int rate){return wallMs*rate/NORMAL;}
}
