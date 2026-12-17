package com.kamay.admin;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.Locale;
import java.util.Collections;

final class AccessCode {
    private static final String PREFIX="KAMAY-ADMIN:1:";
    static String manual(String input) {
        if(input==null || input.length()>80) return null;
        String normalized=input.toUpperCase(Locale.ROOT)
            .replaceAll("[\\s\\p{Z}\\p{Pd}\\u200B\\uFEFF]","");
        return normalized.matches("[A-Z2-9]{26}") ? normalized : null;
    }
    static String qr(String code) {
        if(code==null || !code.matches("[A-Z2-9]{26}")) throw new IllegalArgumentException("Clave inválida");
        return PREFIX + code;
    }
    static String parse(String text) {
        if(text==null || !text.startsWith(PREFIX))return null;
        String code=text.substring(PREFIX.length());
        return code.matches("[A-Z2-9]{26}") ? code : null;
    }
    // The camera provides NV21. The initial luminance plane is enough for QR.
    static String decode(byte[] pixels,int width,int height) {
        if(width<48||height<48||pixels==null||pixels.length<(long)width*height)return null;
        int size=Math.min(width,height);
        PlanarYUVLuminanceSource crop=new PlanarYUVLuminanceSource(pixels,width,height,
                (width-size)/2,(height-size)/2,size,size,false);
        try {
            BinaryBitmap image=new BinaryBitmap(new HybridBinarizer(crop));
            return new QRCodeReader().decode(image,Collections.singletonMap(DecodeHintType.TRY_HARDER,Boolean.TRUE)).getText();
        } catch(ReaderException | RuntimeException ignored) {
            return null;
        }
    }
}
