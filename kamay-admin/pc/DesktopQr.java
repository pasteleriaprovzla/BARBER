package com.kamay.admin;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public final class DesktopQr {
    private static final Color BACK=new Color(0x121713);
    private static final Color MINT=new Color(0xAFE6C3);
    private static final Color GOLD=new Color(0xEDCB85);
    private static final Color FG=new Color(0xF8F6ED);
    private static JLabel label(String s,Color color,int size,int weight){
        JLabel t=new JLabel(s,SwingConstants.CENTER);
        t.setAlignmentX(Component.CENTER_ALIGNMENT);
        t.setFont(new Font("Segoe UI",weight,size));t.setForeground(color);return t;
    }
    static BitMatrix matrix(String key,int side)throws Exception{
        EnumMap<EncodeHintType,Object> options=new EnumMap<>(EncodeHintType.class);
        options.put(EncodeHintType.MARGIN,4);
        options.put(EncodeHintType.ERROR_CORRECTION,ErrorCorrectionLevel.Q);
        return new QRCodeWriter().encode(AccessCode.qr(key), BarcodeFormat.QR_CODE,side,side,options);
    }
    static String roundTrip(String key,int turns,int size) throws Exception{
        BitMatrix m=matrix(key,size);
        int w=size*2,h=size+86;
        byte[] y=new byte[w*h];Arrays.fill(y,(byte)243);
        for(int j=0;j<size;j++)for(int i=0;i<size;i++){
            int x=i,z=j;
            for(int k=0;k<turns;k++){int next=size-1-z;z=x;x=next;}
            y[(z+(h-size)/2)*w+x+(w-size)/2]=(byte)(m.get(i,j)?15:243);
        }
        return AccessCode.parse(AccessCode.decode(y,w,h));
    }
    static void test(String key)throws Exception{
        for(int i=0;i<4;i++)if(!key.equals(roundTrip(key,i,186+43*i)))throw new Exception("Fallo de lectura");
        if(AccessCode.parse("https://example.com")!=null || AccessCode.parse(key)!=null ||
           AccessCode.parse(AccessCode.qr(key)+"X")!=null || AccessCode.parse("KAMAY-ADMIN:1:123")!=null ||
           !key.equals(AccessCode.manual(key.substring(0,6)+"\u2013 "+key.substring(6))) ||
           AccessCode.manual("ABC")!=null) throw new Exception("Formato inválido");
        System.out.println("QR local correcto. Cuatro giros, cuatro tamaños y entradas ajenas verificados.");
    }
    private static void show(BitMatrix bits) {
        JFrame frame=new JFrame("KAMAY Admin  /  Acceso privado");
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel p=new JPanel();p.setBorder(new EmptyBorder(20,23,18,23));
        p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));p.setBackground(BACK);
        frame.setContentPane(p);
        p.add(label("K A M A Y    /    A D M I N",GOLD,14,Font.BOLD));
        p.add(Box.createVerticalStrut(9));
        p.add(label("Escanea con tu teléfono",FG,24,Font.BOLD));
        p.add(label("En KAMAY Admin, toca «Escanear QR».",FG,15,Font.PLAIN));
        p.add(Box.createVerticalStrut(15));
        int size=bits.getWidth();
        BufferedImage image=new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB);
        for(int j=0;j<size;j++)for(int i=0;i<size;i++)image.setRGB(i,j,bits.get(i,j)?0x091610:0xFFFFFF);
        bits.clear();
        JLabel qr=new JLabel(new ImageIcon(image));qr.setAlignmentX(Component.CENTER_ALIGNMENT);p.add(qr);
        p.add(Box.createVerticalStrut(13));
        p.add(label("Este QR equivale a tu clave privada.",GOLD,15,Font.BOLD));
        p.add(label("No lo captures ni lo compartas.",FG,14,Font.PLAIN));
        p.add(Box.createVerticalStrut(11));
        JButton close=new JButton("Ocultar QR");close.setAlignmentX(Component.CENTER_ALIGNMENT);
        close.setFont(new Font("Segoe UI",Font.BOLD,15));close.setForeground(BACK);close.setBackground(MINT);
        close.setFocusPainted(false);close.setBorder(new EmptyBorder(10,36,10,36));
        close.addActionListener(e->frame.dispose());p.add(close);
        frame.getRootPane().registerKeyboardAction(e->frame.dispose(),KeyStroke.getKeyStroke("ESCAPE"),JComponent.WHEN_IN_FOCUSED_WINDOW);
        long until=System.nanoTime()+90000000000L;
        javax.swing.Timer timer=new javax.swing.Timer(500,e->{
            long remaining=(until-System.nanoTime())/1000000000L;
            if(remaining<=0)frame.dispose();else close.setText("Ocultar QR   ·   "+remaining+" s");
        });
        frame.addWindowListener(new java.awt.event.WindowAdapter(){
            @Override public void windowClosed(java.awt.event.WindowEvent e){
                timer.stop();qr.setIcon(null);
                Arrays.fill(((java.awt.image.DataBufferInt)image.getRaster().getDataBuffer()).getData(),0);
                image.flush();
            }
        });
        frame.pack();frame.setResizable(false);frame.setLocationRelativeTo(null);frame.setVisible(true);timer.start();
    }
    public static void main(String[] args)throws Exception {
        if(args.length==1 && args[0].equals("--sample")){
            test("ABCDEFGHJKLMNPQRSTUVWXYZ23");return;
        }
        String key;
        try(BufferedReader pipe=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.US_ASCII))){
            key=AccessCode.manual(pipe.readLine());
        }
        if(key==null)throw new IllegalArgumentException("No se pudo abrir el acceso privado de Windows.");
        if(args.length>0 && args[0].equals("--check")){test(key);return;}
        int h=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds().height;
        BitMatrix bits=matrix(key,Math.max(180,Math.min(356,h-338)));
        SwingUtilities.invokeLater(()->show(bits));
    }
}
