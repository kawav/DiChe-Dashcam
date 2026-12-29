package com.kawav.probe;

import android.graphics.SurfaceTexture;
import android.opengl.*;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import java.nio.*;
import java.util.concurrent.*;
import static android.opengl.EGL14.*;
import static android.opengl.GLES20.*;

final class GlPipe implements AutoCloseable {
    private EGLDisplay display;
    private EGLContext context;
    private EGLSurface window;
    private SurfaceTexture texture;
    private final Semaphore ready = new Semaphore(0);
    private final HandlerThread listener = new HandlerThread("frames");
    private final float[] matrix = new float[16];
    private int program;
    Surface input;
    String renderer;
    private final FloatBuffer vertices = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder())
            .asFloatBuffer().put(new float[]{-1,-1, 1,-1, -1,1, 1,1});

    private static void require(boolean ok, String where) {
        if (!ok) throw new IllegalStateException(where + " EGL 0x" + Integer.toHexString(eglGetError()));
    }
    private static int shader(int kind, String code) {
        int id = glCreateShader(kind);
        glShaderSource(id,code);
        glCompileShader(id);
        int[] status = new int[1];
        glGetShaderiv(id,GL_COMPILE_STATUS,status,0);
        require(status[0]!=0,glGetShaderInfoLog(id));
        return id;
    }
    void init(Surface out, int sw, int sh, int x, int y, int w, int h) {
        init(out,sw,sh,x,y,w,h,w,h);
    }
    void init(Surface out,int sw,int sh,int x,int y,int w,int h,int targetW,int targetH){
        display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        int[] a = new int[2];
        require(eglInitialize(display,a,0,a,1),"initialize");
        EGLConfig[] cfg = new EGLConfig[1];
        int[] attrs = {EGL_RENDERABLE_TYPE,EGL_OPENGL_ES2_BIT,EGL_SURFACE_TYPE,out==null?EGL_PBUFFER_BIT:EGL_WINDOW_BIT,
                EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,0x3142,1,EGL_NONE};
        boolean recordable=eglChooseConfig(display,attrs,0,cfg,0,1,a,0) && a[0]>0;
        if(!recordable) {
            // Some EGL implementations omit EGL_ANDROID_recordable even for working surfaces.
            eglGetError();
            attrs[attrs.length-3]=EGL_NONE;
            require(eglChooseConfig(display,attrs,0,cfg,0,1,a,0) && a[0]>0,"window config");
        }
        context = eglCreateContext(display,cfg[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,2,EGL_NONE},0);
        window = out==null?eglCreatePbufferSurface(display,cfg[0],new int[]{EGL_WIDTH,targetW,EGL_HEIGHT,targetH,EGL_NONE},0):eglCreateWindowSurface(display,cfg[0],out,new int[]{EGL_NONE},0);
        require(eglMakeCurrent(display,window,window,context),"make current");
        renderer = glGetString(GL_VENDOR)+" / "+glGetString(GL_RENDERER)+" / "+glGetString(GL_VERSION);
        glGetIntegerv(GL_MAX_TEXTURE_SIZE,a,0);
        renderer += " maxTexture="+a[0]+" recordableConfig="+recordable;
        program = glCreateProgram();
        glAttachShader(program,shader(GL_VERTEX_SHADER,
                "attribute vec2 p;uniform mat4 m;uniform vec4 r;varying vec2 uv;void main(){"+
                "gl_Position=vec4(p,0.,1.);uv=(m*vec4(r.xy+(.5*p+.5)*r.zw,0.,1.)).xy;}"));
        glAttachShader(program,shader(GL_FRAGMENT_SHADER,
                "#extension GL_OES_EGL_image_external : require\nprecision mediump float;"+
                "varying vec2 uv;uniform samplerExternalOES s;void main(){gl_FragColor=texture2D(s,uv);}"));
        glLinkProgram(program);
        glGetProgramiv(program,GL_LINK_STATUS,a,0);
        require(a[0]!=0,glGetProgramInfoLog(program));
        glUseProgram(program);
        int loc = glGetAttribLocation(program,"p");
        vertices.position(0);
        glVertexAttribPointer(loc,2,GL_FLOAT,false,0,vertices);
        glEnableVertexAttribArray(loc);
        // Pixel rectangles use a top-left origin, OpenGL UV uses bottom-left.
        region=glGetUniformLocation(program,"r");
        body=new float[]{(float)x/sw,(float)(sh-y-h)/sh,(float)w/sw,(float)h/sh};
        glUniform4fv(region,1,body,0);
        // Readback starts at the bottom. Flip the preview before copying into a top-down bitmap.
        if(out==null)glUniform4f(glGetUniformLocation(program,"r"),0,1,1,-1);
        glViewport(0,0,targetW,targetH);
        glGenTextures(1,a,0);
        int target = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
        glBindTexture(target,a[0]);
        glTexParameteri(target,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        glTexParameteri(target,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(target,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
        glTexParameteri(target,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        texture = new SurfaceTexture(a[0]);
        if(!live){
            listener.start();
            texture.setOnFrameAvailableListener(t -> ready.release(),new Handler(listener.getLooper()));
        }
        input = new Surface(texture);
    }
    private boolean live;
    private final android.graphics.Rect bounds=new android.graphics.Rect();
    void initPreview(Surface output,int sw,Handler handler,Runnable frame){
        live=true;
        init(output,sw,1080,0,0,sw,1080);
        texture.setDefaultBufferSize(sw,1080);
        texture.setOnFrameAvailableListener(t->frame.run(),handler);
    }
    void preview(Framing layout,int w,int h,boolean update){
        if(update)texture.updateTexImage();
        layout.fit(w,h,bounds);
        int[] b=layout.crop;
        body[0]=(float)b[0]/layout.sourceWidth;
        body[1]=(float)(1080-b[1]-b[3])/1080;
        body[2]=(float)b[2]/layout.sourceWidth;
        body[3]=b[3]/1080f;
        glUniform4fv(region,1,body,0);
        glClearColor(.043f,.094f,.137f,1);
        glClear(GL_COLOR_BUFFER_BIT);
        outputWidth=bounds.width();outputHeight=bounds.height();
        bar=layout.stripPixels(outputHeight);
        left=bounds.left;bottom=h-bounds.bottom;
        glViewport(left,bottom,outputWidth,outputHeight-bar);
        paint();
        require(eglSwapBuffers(display,window),"preview");
    }
    private int left,bottom;
    private int region;
    private float[] body;
    private int bar,outputWidth,outputHeight;
    void statusStrip(int width,int height,int pixels){
        outputWidth=width;outputHeight=height;bar=pixels;
        glViewport(0,0,width,height-pixels);
    }
    private void draw() throws Exception {
        if (!ready.tryAcquire(3,TimeUnit.SECONDS)) throw new TimeoutException("SurfaceTexture");
        texture.updateTexImage();
        paint();
    }
    private void paint(){
        texture.getTransformMatrix(matrix);
        glUniformMatrix4fv(glGetUniformLocation(program,"m"),1,false,matrix,0);
        glDrawArrays(GL_TRIANGLE_STRIP,0,4);
        if(bar>0){
            // Both rectangles sample the same decoded frame before the encoder swap.
            glViewport(left,bottom+outputHeight-bar,outputWidth,bar);
            float top=(float)Framing.STRIP_HEIGHT/Framing.HEIGHT;
            glUniform4f(region,0,1-top,Framing.MAIN_WIDTH/3520f,top);
            glDrawArrays(GL_TRIANGLE_STRIP,0,4);
            glViewport(left,bottom,outputWidth,outputHeight-bar);
            glUniform4fv(region,1,body,0);
        }
        int err = glGetError();
        require(err==GL_NO_ERROR,"draw "+err);
    }
    void read(android.graphics.Bitmap frame,ByteBuffer buffer)throws Exception{
        draw();
        buffer.rewind();
        glReadPixels(0,0,frame.getWidth(),frame.getHeight(),GL_RGBA,GL_UNSIGNED_BYTE,buffer);
        require(glGetError()==GL_NO_ERROR,"read pixels");
        buffer.rewind();
        frame.copyPixelsFromBuffer(buffer);
    }
    void render(long pts) throws Exception {
        draw();
        require(EGLExt.eglPresentationTimeANDROID(display,window,pts*1000L),"timestamp");
        require(eglSwapBuffers(display,window),"swap");
    }
    @Override public void close() {
        if (input!=null) input.release();
        if (texture!=null) texture.release();
        if (listener.isAlive()) listener.quitSafely();
        if (display==null || display==EGL_NO_DISPLAY) return;
        eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
        if (window!=null) eglDestroySurface(display,window);
        if (context!=null) eglDestroyContext(display,context);
        eglReleaseThread();
        eglTerminate(display);
    }
}
