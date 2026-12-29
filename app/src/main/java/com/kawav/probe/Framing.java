package com.kawav.probe;

import android.graphics.*;

/** One layout for encoding, live GPU preview and remote/still bitmap previews. */
final class Framing {
    static final int MAIN_WIDTH=1920, STRIP_HEIGHT=96, HEIGHT=1080;
    final int sourceWidth,width,height,strip;
    final int[] crop;
    Framing(int sourceWidth,int angle,boolean stretch,boolean status){
        this.sourceWidth=sourceWidth;
        crop=angle<0?new int[]{0,0,sourceWidth,HEIGHT}:(sourceWidth==3520?SplitJob.FIVE:SplitJob.FOUR)[angle];
        boolean aux=sourceWidth==3520&&angle>0;
        width=aux&&stretch?MAIN_WIDTH:crop[2];
        strip=aux&&status?STRIP_HEIGHT*width/MAIN_WIDTH:0;
        height=aux&&stretch?HEIGHT:crop[3]+strip;
    }
    static int[] views(int mask){
        int[] ids=new int[Integer.bitCount(mask)+1];
        ids[0]=-1;
        for(int i=1;mask!=0;i++,mask&=mask-1)ids[i]=Integer.numberOfTrailingZeros(mask);
        return ids;
    }
    void fit(int w,int h,Rect dest){
        float scale=Math.min((float)w/width,(float)h/height);
        int dw=Math.round(width*scale),dh=Math.round(height*scale);
        int left=(w-dw)/2,top=(h-dh)/2;
        dest.set(left,top,left+dw,top+dh);
    }
    int stripPixels(int displayHeight){return Math.round(strip*(float)displayHeight/height);}
    static final class Still extends android.view.View {
        private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect src=new Rect(),dst=new Rect();
        private Bitmap bitmap;
        private Framing layout;
        Still(android.content.Context context){super(context);}
        void show(Bitmap frame,Framing plan){bitmap=frame;layout=plan;invalidate();}
        @Override protected void onDraw(Canvas canvas){
            if(bitmap==null||layout==null)return;
            int[] b=layout.crop;
            layout.fit(getWidth(),getHeight(),dst);
            float sx=(float)bitmap.getWidth()/layout.sourceWidth,sy=(float)bitmap.getHeight()/HEIGHT;
            int split=dst.top+layout.stripPixels(dst.height()),bottom=dst.bottom;
            if(layout.strip>0){
                src.set(0,0,Math.round(MAIN_WIDTH*sx),Math.round(STRIP_HEIGHT*sy));
                dst.bottom=split;
                canvas.drawBitmap(bitmap,src,dst,paint);
            }
            src.set(Math.round(b[0]*sx),Math.round(b[1]*sy),Math.round((b[0]+b[2])*sx),Math.round((b[1]+b[3])*sy));
            dst.top=split;dst.bottom=bottom;
            canvas.drawBitmap(bitmap,src,dst,paint);
        }
    }
}
