package com.kamay.admin;
import android.app.*;
import android.content.*;
import android.os.Build;
import com.google.firebase.messaging.*;
import java.util.function.Consumer;
public final class Alerts extends FirebaseMessagingService {
    static final String CHANNEL="solicitudes";
    static final int PERMISSION=91;
    static boolean allowed(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=nm.getNotificationChannel(CHANNEL);
        return nm.areNotificationsEnabled()&&(ch==null||ch.getImportance()!=NotificationManager.IMPORTANCE_NONE);
    }
    static void channel(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel(CHANNEL,"Solicitudes y mensajes",NotificationManager.IMPORTANCE_HIGH);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        nm.createNotificationChannel(ch);
    }
    static void enable(Activity a,Consumer<String> result){
        channel(a);
        if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0){
            a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},PERMISSION);
            return;
        }
        if(!allowed(a)){result.accept(null);return;}
        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task->result.accept(task.isSuccessful()?task.getResult():null));
    }
    @Override public void onNewToken(String token){
        getSharedPreferences("alerts",MODE_PRIVATE).edit().putBoolean("renew",true).apply();
    }
    @Override public void onMessageReceived(RemoteMessage message){
        String kind=message.getData().get("kind");
        boolean chat="channel".equals(kind);
        if((!chat&&!"application".equals(kind))||!allowed(this))return;
        int id=chat?45:44;
        channel(this);
        PendingIntent launch=PendingIntent.getActivity(this,id,new Intent(this,MainActivity.class).setAction(chat?"com.kamay.admin.CHANNEL":"com.kamay.admin.REQUESTS").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        RequestPlatform origin=RequestPlatform.from(message.getData().get("platform"));
        String hint=origin==RequestPlatform.UNKNOWN?"Abre KAMAY Admin para revisarla.":origin.label();
        Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.notify_admin)
            .setContentTitle(chat?"Nuevo mensaje privado":"Nueva solicitud de acceso").setContentText(chat?"Abre KAMAY Admin para leerlo.":hint)
            .setAutoCancel(true).setContentIntent(launch).setVisibility(Notification.VISIBILITY_PRIVATE).build();
        getSystemService(NotificationManager.class).notify(id,n);
    }
}
