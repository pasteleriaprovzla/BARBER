package com.kamay.admin;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicReference;
import static com.kamay.admin.AdminApi.fields;

/** Only compiled into a disposable offline instrumentation package. */
public final class Smoke extends Instrumentation {
    static JSONObject fake(JSONObject p){
        try{
            JSONObject row=fields("id","sample","shop_id","shop","shop","Estudio Central","name","Martín Pérez",
                "email","martin@example.invalid","plan","free","status","trialing","clients","16","bookings","27",
                "now","2026-12-17T15:00:00Z","ends","2026-12-23T15:00:00Z","joined","2026-12-16T15:00:00Z",
                "services","6","days","2","code","ok","platform","ios","contact","+12025550176",
                "phone_country","US","network_country","BO");
            if("list".equals(p.optString("action")))return fields("code","ok","now",row.getString("now"))
                .put("rows",new JSONArray().put(row)).put("total",1);
            if("inbox".equals(p.optString("action")))return fields("code","ok").put("rows",new JSONArray()
                .put(new JSONObject(row.toString()).put("platform","android"))
                .put(fields("id","ios","name","Sara","email","sara@example.invalid","platform","ios",
                    "contact","+59171234567","phone_country","BO","network_country","CO"))
                .put(fields("id","older","name","Eva","email","eva@example.invalid","platform","ios"))
                .put(fields("id","desk","name","Raúl","email","raul@example.invalid","platform","desktop"))
                .put(fields("id","old","name","Carlos","email","carlos@example.invalid")));
            if("canal_inbox".equals(p.optString("action")))return fields("code","ok").put("rows",new JSONArray()
                .put(fields("member","sample","name","Martín Pérez","shop","Estudio Central","preview","Hola, Arnel","unread","1","sent",row.getString("now"))));
            if("canal_thread".equals(p.optString("action")))return fields("code","ok").put("rows",new JSONArray()
                .put(fields("body","Hola, Arnel","cursor","1","sent",row.getString("now"))));
            if("canal_news".equals(p.optString("action")))return fields("code","ok").put("rows",new JSONArray()
                .put(fields("title","Agenda de pruebas","body","Una novedad para la barbería","cursor","2","sent",row.getString("now"))));
            if("canal_send".equals(p.optString("action"))||"canal_read".equals(p.optString("action")))return fields("code","saved");
            if("register".equals(p.optString("action")))return fields("code","created","id","sample");
            if("plan".equals(p.optString("action")))return fields("code","saved");
            return row;
        }catch(Exception e){throw new AssertionError(e);}
    }
    MainActivity a;
    public void onCreate(Bundle b){super.onCreate(b);start();}
    View find(View v,String label){
        if(v instanceof TextView){
            TextView t=(TextView)v;
            if(label.equals(t.getText().toString())||label.equals(String.valueOf(t.getHint())))return v;
        }
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View child=find(g.getChildAt(i),label);if(child!=null)return child;
            }
        }
        return null;
    }
    interface Step {void run(View v)throws Exception;}
    void visit(String label,Step step)throws Exception{
        for(int i=0;i<80;i++){
            AtomicReference<Throwable> failure=new AtomicReference<>();
            boolean[] found={false};
            runOnMainSync(()->{
                View v=find(a.getWindow().getDecorView(),label);
                if(v!=null)try{found[0]=true;step.run(v);}catch(Throwable e){failure.set(e);}
            });
            if(failure.get()!=null)throw new Exception(label,failure.get());
            if(found[0])return;
            SystemClock.sleep(100);
        }
        throw new Exception("No view: "+label);
    }
    void snapshot(String file)throws Exception{
        waitForIdleSync();
        runOnMainSync(()->{
            View v=a.getWindow().getDecorView();
            Bitmap b=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            save(file,b);
        });
    }
    void save(String file,Bitmap b){
        try(FileOutputStream out=a.openFileOutput(file,Context.MODE_PRIVATE)){
            b.compress(Bitmap.CompressFormat.PNG,100,out);
        }catch(Exception e){throw new RuntimeException(e);}
    }
    void copyCheck()throws Exception{
        visit("Copiar correo",v->{
            v.performClick();
            ClipData clip=a.getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
            if(clip==null||clip.getItemCount()!=1||!"martin@example.invalid".contentEquals(clip.getItemAt(0).getText()))
                throw new AssertionError("El botón no copió solo el correo");
            if(!"✓ Correo copiado".contentEquals(((Button)v).getText()))throw new AssertionError("Falta la confirmación");
        });
    }
    public void onStart(){
        Bundle result=new Bundle();
        try{
            Intent launch=new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a=(MainActivity)startActivitySync(launch);
            visit("Escribir mi clave",v->v.performClick());
            visit("26 caracteres",v->((EditText)v).setText("ABCDEFGHJKLMNPQRSTUVWXYZ23"));
            visit("Entrar",v->v.performClick());
            visit("Ver ficha    ›",v->{});
            SystemClock.sleep(350);snapshot("directory.png");
            copyCheck();
            visit("Solicitudes de acceso   ›",v->v.performClick());
            visit("Aprobar · 7 días",v->{});
            visit("Android · WhatsApp",v->{});
            visit("Abrir WhatsApp",v->{});
            visit("+12025550176",v->{});
            visit("Pedir WhatsApp por correo",v->{});
            visit("iOS · WhatsApp y chat web",v->{});
            visit("WhatsApp privado · Bolivia",v->{});
            visit("Colombia",v->{});
            visit("+59171234567",v->{});
            visit("Computadora · Chat web",v->{});
            visit("Sin identificar · Consultar al barbero",v->{});
            snapshot("request.png");
            copyCheck();
            visit("Aprobar · 7 días",v->a.onBackPressed());
            visit("Ver ficha    ›",v->{});
            visit("Mensajes y novedades   ›",v->v.performClick());
            visit("Abrir conversación   ›",v->((View)v.getParent()).performClick());
            visit("Hola, Arnel",v->{});
            visit("Mensaje privado",v->((EditText)v).setText("Te ayudo con tu agenda."));
            snapshot("chat.png");
            visit("Enviar mensaje",v->v.performClick());
            SystemClock.sleep(400);
            visit("Mensaje privado",v->{if(((EditText)v).length()!=0)throw new AssertionError("Falta el envío");a.onBackPressed();});
            visit("Abrir conversación   ›",v->{});
            visit("Novedades para todos   ›",v->v.performClick());
            visit("Agenda de pruebas",v->{});
            snapshot("news.png");
            visit("Escribir novedad",v->v.performClick());
            visit("Título",v->a.onBackPressed());
            visit("Agenda de pruebas",v->a.onBackPressed());
            visit("Abrir conversación   ›",v->a.onBackPressed());
            visit("Ver ficha    ›",v->((View)v.getParent()).performClick());
            visit("Crear imagen de acceso",v->{});
            visit("iOS · WhatsApp y chat web",v->{});
            visit("Bolivia",v->{});
            visit("WhatsApp privado · Estados Unidos",v->{});
            visit("Abrir WhatsApp",v->{});
            visit("Copiar número",v->{
                v.performClick();
                ClipData clip=a.getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
                if(clip==null||!"+12025550176".contentEquals(clip.getItemAt(0).getText()))throw new AssertionError("Número incorrecto");
            });
            SystemClock.sleep(350);snapshot("detail.png");
            copyCheck();
            visit("Crear imagen de acceso",v->v.performClick());
            visit("Compartir imagen",v->{
                if(find(a.getWindow().getDecorView(),"Incluir contraseña en la imagen")!=null)throw new AssertionError();
                a.onBackPressed();
            });
            visit("Activar plan Pro",v->v.performClick());
            visit("Días de Pro a partir de hoy",v->{});
            visit("Revisar plan Pro",v->a.onBackPressed());
            visit("Crear imagen de acceso",v->a.onBackPressed());
            visit("Ver ficha    ›",v->{});
            visit("＋   Nuevo usuario",v->v.performClick());
            visit("Nombre y apellido",v->((EditText)v).setText("María"));
            visit("Nombre y apellido",v->{
                a.onStop();a.onResume();
                if(!"María".equals(((EditText)v).getText().toString()))throw new AssertionError();
                java.lang.reflect.Field paused=MainActivity.class.getDeclaredField("pausedAt");
                paused.setAccessible(true);paused.setLong(a,SystemClock.elapsedRealtime()-301000);a.onResume();
            });
            visit("Escanear QR",v->{});
            Bitmap normal=AccessCard.draw("Estudio Central","Martín Pérez","martin@example.invalid",null);
            Bitmap longOne=AccessCard.draw("Una barbería con un nombre bastante largo para una tarjeta de acceso","María Fernanda Rodríguez Flores","un.direccion.muy.larga.de.correo.para.comprobar@example.invalid","Ejemplo-no-usar-45678");
            if(longOne.getHeight()<=normal.getHeight())throw new AssertionError();
            save("access.png",normal);save("long.png",longOne);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();normal.compress(Bitmap.CompressFormat.PNG,100,bytes);
            Intent chooser=CardProvider.share(a,bytes.toByteArray());
            Intent send=chooser.getParcelableExtra(Intent.EXTRA_INTENT);
            android.net.Uri uri=send.getParcelableExtra(Intent.EXTRA_STREAM);
            try(InputStream in=a.getContentResolver().openInputStream(uri)){if(BitmapFactory.decodeStream(in)==null)throw new AssertionError();}
            CardProvider.clear(a);
            try{a.getContentResolver().openInputStream(uri);throw new AssertionError();}catch(FileNotFoundException ok){}
            result.putString("KAMAY","PASS");finish(Activity.RESULT_OK,result);
        }catch(Throwable ex){
            result.putString("KAMAY",android.util.Log.getStackTraceString(ex));finish(Activity.RESULT_CANCELED,result);
        }
    }
}
