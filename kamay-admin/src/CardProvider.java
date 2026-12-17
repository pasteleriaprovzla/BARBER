package com.kamay.admin;

import android.content.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.UUID;

/** One opaque, read-only grant for the current preview. Never a public album file. */
public final class CardProvider extends ContentProvider {
    private static final String TYPE="image/png";
    private static final String FILE="Acceso-KAMAY.png";
    private static Uri current;
    private static byte[] png;
    private static long until;
    private static final Handler timer=new Handler(Looper.getMainLooper());
    static synchronized void clear(Context context){
        timer.removeCallbacksAndMessages(null);
        if(current!=null)context.revokeUriPermission(current, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        current=null;png=null;
    }
    static synchronized Intent share(Context c,byte[] bytes){
        Context app=c.getApplicationContext();
        clear(app);
        current=new Uri.Builder().scheme("content").authority(app.getPackageName()+".card")
            .appendPath(UUID.randomUUID().toString()).appendPath(FILE).build();
        png=bytes;until=SystemClock.elapsedRealtime()+300000;
        timer.postDelayed(()->clear(app),300000);
        Intent send=new Intent(Intent.ACTION_SEND).setType(TYPE);
        send.putExtra(Intent.EXTRA_STREAM,current);
        send.setClipData(ClipData.newUri(app.getContentResolver(),FILE,current));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return Intent.createChooser(send,"Enviar acceso de KAMAY");
    }
    private static synchronized byte[] get(Uri u){
        return u.equals(current)&&SystemClock.elapsedRealtime()<until ? png:null;
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri u){return TYPE;}
    @Override public Cursor query(Uri u,String[] columns,String selection,String[] args,String order){
        byte[] bytes=get(u);
        if(bytes==null)return null;
        if(columns==null)columns=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor rows=new MatrixCursor(columns,1);
        MatrixCursor.RowBuilder row=rows.newRow();
        for(String k:columns){
            if(OpenableColumns.DISPLAY_NAME.equals(k))row.add(FILE);
            else if(OpenableColumns.SIZE.equals(k))row.add(bytes.length);
            else row.add(null);
        }
        return rows;
    }
    @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
        byte[] bytes=get(u);
        if(!"r".equals(mode)||bytes==null)throw new FileNotFoundException();
        // A seekable private file for share targets that cannot consume pipes.
        // Unlink it before any data is written, leaving only open descriptors.
        File tmp=null;
        ParcelFileDescriptor read=null;
        try{
            tmp=File.createTempFile("access-", ".tmp",getContext().getCacheDir());
            try(FileOutputStream output=new FileOutputStream(tmp)){
                read=ParcelFileDescriptor.open(tmp,ParcelFileDescriptor.MODE_READ_ONLY);
                if(!tmp.delete())throw new IOException();
                output.write(bytes);
            }
            return read;
        }catch(IOException ex){
            if(read!=null)try{read.close();}catch(IOException ignored){}
            throw new FileNotFoundException();
        }finally{if(tmp!=null&&tmp.exists())tmp.delete();}
    }
    @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
}
