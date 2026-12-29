package com.kawav.probe;

import android.graphics.SurfaceTexture;
import android.os.*;
import android.view.Surface;

/** Uses one decoder and the export shader. A paused frame can be redrawn without seeking. */
final class PreviewRenderer {
    interface Listener {
        void prepared(Surface input);
        void failed(RuntimeException cause);
    }
    private final HandlerThread thread=new HandlerThread("BYD-preview");
    private final Handler main=new Handler(Looper.getMainLooper()),gl;
    private final GlPipe pipe=new GlPipe();
    private final Listener listener;
    private volatile boolean closed;
    private boolean hasFrame,failed;
    private Framing plan;
    private int width,height;

    PreviewRenderer(SurfaceTexture target,int w,int h,Framing initial,Listener listener){
        this.listener=listener;
        width=w;height=h;plan=initial;
        thread.start();gl=new Handler(thread.getLooper());
        gl.post(()->{
            Surface output=new Surface(target);
            try{
                pipe.initPreview(output,initial.sourceWidth,gl,()->render(true));
                main.post(()->{if(!closed)listener.prepared(pipe.input);});
            }catch(RuntimeException e){fail(e);}
            finally{output.release();}
        });
    }
    void change(Framing layout,int w,int h){
        gl.post(()->{
            boolean resized=width!=w||height!=h;
            plan=layout;width=w;height=h;
            if(hasFrame){
                render(false);
                // EGL can keep the old back buffer until the first swap after a resize.
                if(resized)render(false);
            }
        });
    }
    private void render(boolean update){
        if(closed||failed||width<=0||height<=0)return;
        try{
            pipe.preview(plan,width,height,update);
            hasFrame=true;
        }catch(RuntimeException e){fail(e);}
    }
    private void fail(RuntimeException e){
        failed=true;
        main.post(()->{if(!closed)listener.failed(e);});
    }
    void close(SurfaceTexture target){
        if(closed)return;
        closed=true;
        gl.post(()->{
            pipe.close();
            target.release();
            thread.quitSafely();
        });
    }
}
