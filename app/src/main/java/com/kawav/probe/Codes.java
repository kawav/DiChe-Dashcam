package com.kawav.probe;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.Camera;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class Codes {
    static Bitmap render(String text) throws Exception {
        BitMatrix matrix=new QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,720,720);
        int[] pixels=new int[720*720];
        for(int y=0;y<720;y++) for(int x=0;x<720;x++) pixels[y*720+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
        return Bitmap.createBitmap(pixels,720,720,Bitmap.Config.ARGB_8888);
    }
    static String read(Context ctx,Uri uri) throws Exception {
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;
        try(InputStream input=ctx.getContentResolver().openInputStream(uri)) {BitmapFactory.decodeStream(input,null,options);}
        if(options.outWidth<1 || options.outHeight<1) throw new IOException("不是图片");
        options.inJustDecodeBounds=false;
        options.inSampleSize=1;
        while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>2048) options.inSampleSize*=2;
        try(InputStream input=ctx.getContentResolver().openInputStream(uri)) {
            Bitmap bitmap=BitmapFactory.decodeStream(input,null,options);
            if(bitmap==null) throw new IOException("图片不可读");
            int w=bitmap.getWidth(),h=bitmap.getHeight();
            int[] pixels=new int[w*h];bitmap.getPixels(pixels,0,w,0,0,w,h);
            bitmap.recycle();
            return decode(new RGBLuminanceSource(w,h,pixels));
        }
    }
    private static String decode(LuminanceSource input) throws Exception {
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(input))).getText();
    }
    static void save(Context ctx,Bitmap image) throws Exception {
        ContentResolver cr=ctx.getContentResolver();
        ContentValues v=new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME,"DiChe_QR_"+System.currentTimeMillis()+".png");
        v.put(MediaStore.MediaColumns.MIME_TYPE,"image/png");
        if(Build.VERSION.SDK_INT>=29) {
            v.put(MediaStore.MediaColumns.RELATIVE_PATH,"Pictures/DiChe");
            v.put(MediaStore.MediaColumns.IS_PENDING,1);
        }
        Uri u=cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
        if(u==null) throw new IOException();
        try {
            try(OutputStream out=cr.openOutputStream(u)){
                if(out==null || !image.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException();
            }
            if(Build.VERSION.SDK_INT>=29) {
                v.clear();v.put(MediaStore.MediaColumns.IS_PENDING,0);
                if(cr.update(u,v,null,null)!=1) throw new IOException();
            }
        } catch(Exception e){cr.delete(u,null,null);throw e;}
    }

    interface Callback {void result(String qr);}
    @SuppressWarnings("deprecation")
    static void scan(Activity a,Callback cb) {
        SurfaceView view=new SurfaceView(a);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("对准车机的配对码").setView(view).setNegativeButton("取消",null).create();
        ExecutorService reader=Executors.newSingleThreadExecutor();
        AtomicBoolean busy=new AtomicBoolean();
        view.getHolder().addCallback(new SurfaceHolder.Callback(){
            Camera camera;
            public void surfaceChanged(SurfaceHolder h,int format,int w,int height){}
            public void surfaceDestroyed(SurfaceHolder h){
                if(camera!=null) {camera.setPreviewCallback(null);camera.release();camera=null;}
            }
            public void surfaceCreated(SurfaceHolder h){
                try {
                    camera=Camera.open();
                    Camera.Parameters p=camera.getParameters();
                    if(p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                        p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                    camera.setParameters(p);
                    Camera.Size size=camera.getParameters().getPreviewSize();
                    Camera.CameraInfo info=new Camera.CameraInfo();Camera.getCameraInfo(0,info);
                    camera.setDisplayOrientation((info.orientation-90*a.getWindowManager().getDefaultDisplay().getRotation()+360)%360);
                    camera.setPreviewDisplay(h);
                    camera.setPreviewCallback((bytes,cam)->{
                        if(bytes==null || reader.isShutdown() || !busy.compareAndSet(false,true)) return;
                        reader.execute(()->{
                            try {
                                String code=decode(new PlanarYUVLuminanceSource(bytes,size.width,size.height,0,0,size.width,size.height,false));
                                a.runOnUiThread(()->{if(dialog.isShowing()){dialog.dismiss();cb.result(code);}});
                            } catch(Exception ignored){} finally {busy.set(false);}
                        });
                    });
                    camera.startPreview();
                } catch(Exception e){
                    dialog.dismiss();Toast.makeText(a,"相机不可用，请从相册选码",Toast.LENGTH_LONG).show();
                }
            }
        });
        dialog.setOnDismissListener(d->reader.shutdownNow());
        dialog.show();
        dialog.getWindow().setLayout(-1,(int)(a.getResources().getDisplayMetrics().heightPixels*0.8));
    }
}
