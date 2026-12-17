package com.kamay.admin;

import android.content.Context;
import android.graphics.*;
import android.hardware.Camera;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;

/** Camera frames stay in memory on the phone. Only valid KAMAY codes reach login. */
@SuppressWarnings("deprecation")
final class QrPanel extends FrameLayout implements TextureView.SurfaceTextureListener {
    interface Listener { void scanned(String code); void error(String message); }
    private final TextureView preview;
    private final Listener listener;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService reader=Executors.newSingleThreadExecutor();
    private Camera camera;
    private boolean closed, fixed;
    private int frameW,frameH,rotation;
    private final Runnable tick=this::frame;
    private final Runnable timeout=()->fail("La cámara se cerró por seguridad. Toca Escanear QR para volver a abrirla.");
    private final Runnable focus=new Runnable(){
        public void run(){
            if(closed||camera==null||!fixed)return;
            try{camera.autoFocus((ok,c)->{});}catch(RuntimeException ignored){}
            ui.postDelayed(this,2100);
        }
    };
    QrPanel(Context context,Listener l){
        super(context);
        listener=l;setBackgroundColor(Color.BLACK);
        preview=new TextureView(context);preview.setSurfaceTextureListener(this);
        addView(preview,new LayoutParams(-1,-1));
        View corners=new View(context){
            final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas canvas){
                super.onDraw(canvas);
                float w=getWidth(),h=getHeight(),margin=w*.115f,arm=w*.106f;
                pen.setColor(0xffedcb85);pen.setStrokeWidth(getResources().getDisplayMetrics().density*3.5f);
                pen.setStrokeCap(Paint.Cap.ROUND);
                for(int i=0;i<4;i++){
                    float x=i%2==0?margin:w-margin, y=i<2?margin:h-margin;
                    canvas.drawLine(x,y,x+(i%2==0?arm:-arm),y,pen);
                    canvas.drawLine(x,y,x,y+(i<2?arm:-arm),pen);
                }
            }
        };
        addView(corners,new LayoutParams(-1,-1));
        ui.postDelayed(timeout,90000);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int size=MeasureSpec.getSize(widthSpec);
        super.onMeasure(MeasureSpec.makeMeasureSpec(size,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(size,MeasureSpec.EXACTLY));
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture surface,int width,int height){
        if(closed)return;
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();
            int id=-1;
            for(int i=0;i<Camera.getNumberOfCameras();i++){
                Camera.getCameraInfo(i,info);
                if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;break;}
            }
            if(id<0){fail("Este dispositivo no tiene cámara trasera. Usa la clave manual.");return;}
            camera=Camera.open(id);
            Camera.Parameters p=camera.getParameters();
            Camera.Size best=null;
            for(Camera.Size s:p.getSupportedPreviewSizes()){
                if(s.width>1920||s.height>1080)continue;
                if(best==null || score(s)<score(best))best=s;
            }
            if(best!=null)p.setPreviewSize(best.width,best.height);
            if(p.getSupportedPreviewFormats().contains(ImageFormat.NV21))p.setPreviewFormat(ImageFormat.NV21);
            java.util.List<String> modes=p.getSupportedFocusModes();
            if(modes!=null&&modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            else if(modes!=null&&modes.contains(Camera.Parameters.FOCUS_MODE_AUTO)){
                fixed=true;p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            }
            camera.setParameters(p);
            Camera.Size real=camera.getParameters().getPreviewSize();frameW=real.width;frameH=real.height;
            int degrees=getDisplay().getRotation()*90;
            rotation=(info.orientation-degrees+360)%360;
            camera.setDisplayOrientation(rotation);
            camera.setPreviewTexture(surface);fit(width,height);camera.startPreview();
            if(fixed)ui.post(focus);
            ui.postDelayed(tick,330);
        } catch(Exception e){fail("No se pudo abrir la cámara. Cierra otras apps que la usen o introduce tu clave.");}
    }
    private int score(Camera.Size s){return Math.abs(s.width-1280)+Math.abs(s.height-720);}
    private void fit(int w,int h){
        if(frameH==0||w==0||h==0)return;
        float ratio=rotation%180==0?(float)frameW/frameH:(float)frameH/frameW;
        Matrix transform=new Matrix();
        transform.setScale(Math.max(1f,ratio),Math.max(1f,1f/ratio),w/2f,h/2f);
        preview.setTransform(transform);
    }
    private void frame(){
        if(closed||camera==null)return;
        try{
            camera.setOneShotPreviewCallback((bytes,c)->{
                if(closed)return;
                reader.execute(()->{
                    String raw=AccessCode.decode(bytes,frameW,frameH);
                    ui.post(()->{
                        if(closed)return;
                        if(raw==null){ui.postDelayed(tick,130);return;}
                        String value=AccessCode.parse(raw);
                        if(value==null){fail("Este QR no es de KAMAY Admin. Abre el acceso del escritorio.");return;}
                        close();listener.scanned(value);
                    });
                });
            });
        }catch(RuntimeException e){fail("No se pudo leer la cámara. Vuelve a intentarlo.");}
    }
    private void fail(String message){
        if(closed)return;
        close();ui.post(()->listener.error(message));
    }
    void close(){
        if(closed)return;
        closed=true;ui.removeCallbacksAndMessages(null);reader.shutdownNow();
        if(camera!=null){
            try{camera.setPreviewCallback(null);camera.stopPreview();}catch(RuntimeException ignored){}
            try{camera.release();}catch(RuntimeException ignored){}
            camera=null;
        }
    }
    @Override protected void onDetachedFromWindow(){close();super.onDetachedFromWindow();}
    public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){fit(w,h);}
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s){close();return true;}
    public void onSurfaceTextureUpdated(SurfaceTexture s){}
}
