package com.kamay.admin;

import android.graphics.*;
import android.text.*;

/** Identical pixels in the preview and in the image sent by the Android chooser. */
final class AccessCard {
    private static final int GREEN=0xff102c24, PAPER=0xfff8f6ed, GOLD=0xffecc785, MINT=0xffb2ecd0;
    private static TextPaint type(int size,int color,boolean bold){
        TextPaint p=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        p.setColor(color);p.setTextSize(size);
        p.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        return p;
    }
    private static StaticLayout lines(String s,int width,int size,int min,int color,boolean literal){
        TextPaint p=type(size,color,true);
        if(literal)p.setTypeface(Typeface.MONOSPACE);
        while(p.measureText(s)>width&&size>min)p.setTextSize(--size);
        return StaticLayout.Builder.obtain(s,0,s.length(),p,width)
            .setIncludePad(true).setLineSpacing(5,1).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
    }
    private static void put(Canvas c,StaticLayout text,int x,int y){
        c.save();c.translate(x,y);text.draw(c);c.restore();
    }
    static Bitmap draw(String shop,String name,String email,String password){
        StaticLayout business=lines(shop,922,72,54,PAPER,false);
        StaticLayout owner=lines(name,810,54,42,GREEN,false);
        StaticLayout mail=lines(email,810,49,36,GREEN,false);
        StaticLayout key=password==null?null:lines(password,810,47,35,GREEN,true);
        int top=310+business.getHeight();
        int cardHeight=234+owner.getHeight()+mail.getHeight()+(key==null?0:110+key.getHeight());
        int end=top+cardHeight;
        Bitmap image=Bitmap.createBitmap(1080,end+264,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(image);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(60,0,1080,950,0xff193e31,0xff0d231e,Shader.TileMode.CLAMP));
        c.drawPaint(p);p.setShader(null);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);
        p.setColor(0x28c3efd0);
        c.save();c.clipRect(525,0,1080,203);
        for(int i=0;i<9;i++)c.drawCircle(1072,-86,152+i*29,p);
        c.restore();
        p.setStyle(Paint.Style.FILL);p.setColor(GOLD);
        c.drawRoundRect(76,65,156,145,24,24,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(9);p.setStrokeCap(Paint.Cap.ROUND);p.setColor(GREEN);
        c.drawLine(101,84,101,126,p);c.drawLine(102,108,132,84,p);c.drawLine(113,100,132,126,p);
        TextPaint logo=type(46,PAPER,true);logo.setLetterSpacing(.16f);c.drawText("KAMAY",184,122,logo);
        TextPaint label=type(28,MINT,true);label.setLetterSpacing(.11f);
        c.drawText("TU ACCESO PERSONAL",78,230,label);
        put(c,business,76,249);
        p.setStyle(Paint.Style.FILL);p.setColor(PAPER);
        c.drawRoundRect(66,top,1014,end,46,46,p);
        label.setColor(0xff456556);label.setLetterSpacing(.085f);
        p.setColor(0xffd3dcd1);
        int base=top+73;
        c.drawText("NOMBRE",128,base,label);put(c,owner,128,base+13);
        base+=owner.getHeight()+110;
        c.drawRect(128,base-61,952,base-59,p);
        c.drawText("CORREO",128,base,label);put(c,mail,128,base+13);
        if(key!=null){
            base+=mail.getHeight()+110;
            c.drawRect(128,base-61,952,base-59,p);
            c.drawText("CONTRASEÑA",128,base,label);put(c,key,128,base+13);
        }
        c.drawText("Abre KAMAY e inicia sesión",79,end+93,type(44,GOLD,true));
        c.drawText(key==null?"Usa este correo y tu contraseña.":"Escribe el correo y la contraseña de arriba.",79,end+149,type(36,PAPER,false));
        c.drawText("Acceso privado     /     No reenvíes esta imagen",79,end+218,type(29,MINT,false));
        return image;
    }
}
