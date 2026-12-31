package com.kamay.admin;

import android.app.*;
import org.json.*;
import static com.kamay.admin.AdminApi.fields;
import static com.kamay.admin.AdminApi.number;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.text.method.*;
import android.util.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final int BG=0xff121713, CARD=0xff1c251f, LINE=0xff38433c,
        PAPER=0xfff8f6ed, SOFT=0xffbac6bd, GOLD=0xffedcb85, MINT=0xffafe6c3, BAD=0xffffada4;
    private static final int SAVE=71, OPEN=72;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable expire=()->lock("La sesión se cerró por seguridad.");
    private Vault vault;
    private LinearLayout content;
    private ScrollView scroll;
    private TextView feedback;
    private Button primary;
    private EditText access,email,password;
    private CheckBox remember;
    private AlertDialog confirmation;
    private String code,pending;
    private int generation;
    private boolean busy,checkingPhone;
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private LinearLayout.LayoutParams lp(int w,int h,int margin){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h); p.topMargin=dp(margin);return p;
    }
    private void add(View v,int margin){content.addView(v,lp(-1,-2,margin));}
    private GradientDrawable shape(int color,int stroke,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
        if(stroke!=0)d.setStroke(dp(1),stroke); return d;
    }
    private TextView text(String value,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(value);t.setTextColor(color);t.setTextSize(size);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setLineSpacing(dp(2),1); t.setIncludeFontPadding(true);return t;
    }
    private TextView small(String value,int color){
        TextView t=text(value,12,color,true);t.setLetterSpacing(.1f);return t;
    }
    private Button button(String label,boolean filled,View.OnClickListener action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(label);b.setTextSize(16);
        b.setTextColor(filled?BG:GOLD);b.setTypeface(Typeface.create("sans-serif-medium",0));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40499075),
            shape(filled?GOLD:CARD,filled?0:LINE,15),null));
        b.setStateListAnimator(null);b.setMinHeight(dp(54));b.setPadding(dp(14),dp(12),dp(14),dp(12));
        b.setOnClickListener(action);return b;
    }
    private void notice(String s,boolean error){
        feedback.setText(s);feedback.setTextColor(error?BAD:MINT);
        feedback.setVisibility(s.length()==0?View.GONE:View.VISIBLE);
        if(error) feedback.post(()->feedback.requestRectangleOnScreen(new Rect(0,0,feedback.getWidth(),feedback.getHeight())));
    }
    private void note(String headline,String body){
        LinearLayout pane=new LinearLayout(this);pane.setOrientation(LinearLayout.VERTICAL);
        pane.setPadding(dp(17),dp(15),dp(17),dp(16));pane.setBackground(shape(CARD,LINE,16));
        pane.addView(text(headline,15,MINT,true));pane.addView(text(body,14,SOFT,false),lp(-1,-2,5));add(pane,22);
    }
    private void action(String title,View.OnClickListener listener){
        primary=button(title,true,listener);add(primary,24);
        feedback=text("",15,BAD,false);feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.setVisibility(View.GONE);add(feedback,11);
    }
    private EditText input(String label,String hint,boolean secret,boolean key){
        TextView fieldLabel=text(label,15,PAPER,true);add(fieldLabel,22);
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(shape(CARD,LINE,15));row.setMinimumHeight(dp(58));add(row,8);
        EditText e=new EditText(this);e.setId(View.generateViewId());fieldLabel.setLabelFor(e.getId());
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS |
            (secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS));
        e.setSingleLine(true);e.setTextSize(16);e.setHintTextColor(0xffa2aea4);e.setTextColor(PAPER);
        e.setHint(hint);e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        e.setImeOptions((secret?EditorInfo.IME_ACTION_DONE:EditorInfo.IME_ACTION_NEXT)|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setPadding(dp(16),dp(14),dp(7),dp(14));e.setBackground(null);
        e.setTypeface(Typeface.DEFAULT);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(key?60:secret?100:270)});
        row.addView(e,new LinearLayout.LayoutParams(0,-2,1f));
        if(secret){
            e.setTransformationMethod(PasswordTransformationMethod.getInstance());
            TextView toggle=text("Ver",14,GOLD,true);toggle.setGravity(Gravity.CENTER);toggle.setMinWidth(dp(60));
            toggle.setPadding(dp(9),dp(15),dp(14),dp(15));toggle.setContentDescription("Mostrar u ocultar "+label);
            toggle.setOnClickListener(v->{
                boolean show=e.getTransformationMethod()!=null;
                e.setTransformationMethod(show?null:PasswordTransformationMethod.getInstance());
                e.setSelection(e.length());toggle.setText(show?"Ocultar":"Ver");
            });row.addView(toggle);
            e.setOnEditorActionListener((v,id,ev)->{if(id==EditorInfo.IME_ACTION_DONE){primary.performClick();return true;}return false;});
        }
        e.setOnFocusChangeListener((v,has)->row.setBackground(shape(CARD,has?GOLD:LINE,15)));
        return e;
    }
    private void screen(String category,String title,String description){
        stopScanner();hideKeyboard();generation++;busy=false;up=null;primary=null;email=password=access=null;remember=null;
        content.removeAllViews();scroll.scrollTo(0,0);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.admin_icon);bar.addView(icon,dp(42),dp(42));
        TextView name=text("KAMAY",19,PAPER,true);name.setLetterSpacing(.13f);
        name.setPadding(dp(11),0,0,0);bar.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(code!=null){
            TextView exit=text("Bloquear",14,GOLD,true);exit.setGravity(Gravity.CENTER);
            exit.setPadding(dp(12),dp(13),dp(3),dp(13));exit.setOnClickListener(v->lock(""));bar.addView(exit);
        }else{
            TextView badge=small("ADMIN",GOLD);badge.setBackground(shape(0xff312d21,0,10));
            badge.setPadding(dp(12),dp(6),dp(12),dp(6));bar.addView(badge);
        }
        add(bar,0); View line=new View(this);line.setBackgroundColor(LINE);content.addView(line,lp(-1,dp(1),21));
        add(small(category,MINT),30);
        TextView heading=text(title,31,PAPER,true);heading.setLetterSpacing(-.028f);add(heading,7);
        add(text(description,16,SOFT,false),8);
    }
    private void hideKeyboard(){
        View v=getCurrentFocus();
        if(v!=null) getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(),0);
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        openChannel="com.kamay.admin.CHANNEL".equals(getIntent().getAction());
        openInbox="com.kamay.admin.REQUESTS".equals(getIntent().getAction());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        vault=new Vault(this);
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        scroll.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        content.setFocusableInTouchMode(true);scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        content.setPadding(dp(23),dp(23),dp(23),dp(38));
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            int left=0,right=0,top=0,bottom=0;
            if(Build.VERSION.SDK_INT>=35){
                Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                left=i.left;right=i.right;top=i.top;bottom=i.bottom;
            }
            v.setPadding(left,top,right,bottom);return insets;
        });
        scroll.addOnLayoutChangeListener((v,l,t,r,d,pl,pt,pr,pd)->{
            int side=Math.max(dp(23),(r-l-dp(500))/2);
            if(content.getPaddingLeft()!=side)content.setPadding(side,dp(23),side,dp(38));
        });
        setContentView(scroll);lock("");
    }
    private void lock(String message){
        timer.removeCallbacks(expire);code=pending=null;pausedAt=0;query="";page=0;
        CardProvider.clear(this);
        if(confirmation!=null){confirmation.dismiss();confirmation=null;}
        if(vault.present()){
            screen("ACCESO PRIVADO","Bienvenido","Desbloquea este teléfono para crear cuentas en KAMAY.");
            action("Desbloquear",v->verifyPhone(OPEN));
            add(button("Usar QR u otra clave",false,v->login("")),12);
            note("Tu acceso está protegido","En este dispositivo se usa el bloqueo de Android para acceder al panel.");
            notice(message,false);
        } else login(message);
    }
    private static final int CAMERA_REQUEST=92;
    private QrPanel scanner;
    private boolean requestingCamera, saveForCamera;
    private void rememberOption(){
        if(getSystemService(KeyguardManager.class).isDeviceSecure()){
            remember=new CheckBox(this);remember.setText("Guardar con el bloqueo del teléfono");
            remember.setTextColor(PAPER);remember.setTextSize(14);remember.setMinHeight(dp(46));add(remember,15);
        }
    }
    private void login(String message){
        screen("ACCESO PRIVADO","KAMAY Admin","Abre «QR KAMAY Admin» en el escritorio de tu PC y escanea el código desde aquí.");
        rememberOption();
        action("Escanear QR",v->{
            if(busy||requestingCamera)return;
            saveForCamera=remember!=null&&remember.isChecked();
            if(checkSelfPermission(android.Manifest.permission.CAMERA)==android.content.pm.PackageManager.PERMISSION_GRANTED)
                scan();
            else{
                requestingCamera=true;
                requestPermissions(new String[]{android.Manifest.permission.CAMERA}, CAMERA_REQUEST);
            }
        });
        add(button("Escribir mi clave",false,v->{if(!busy)manualLogin();}),12);
        notice(message,false);
        note("Protege tu acceso","Este QR contiene tu clave privada. No lo fotografíes ni lo compartas. La cámara solo se usa para leer el código.");
        if(vault.present())add(button("Volver al desbloqueo",false,v->lock("")),15);
    }
    private void manualLogin(){
        boolean keep=remember!=null&&remember.isChecked();
        screen("ACCESO PRIVADO","Usa tu clave","Abre «Ver clave KAMAY Admin» en el escritorio de tu PC. Puedes omitir los guiones.");
        access=input("Clave de administrador","26 caracteres",true,true);
        rememberOption();
        if(remember!=null)remember.setChecked(keep);
        action("Entrar",v->{
            if(busy)return;
            String value=AccessCode.manual(access.getText().toString());
            if(value==null){notice("Revisa los 26 caracteres o vuelve al lector de QR.",true);return;}
            submit(value);
        });
        add(button("Volver al lector QR",false,v->{if(!busy)login("");}),12);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==Alerts.PERMISSION){
            if(grants.length>0&&grants[0]==0)enableAlerts(true);
            else notice("Activa los avisos desde los ajustes de Android.",true);
            return;
        }
        if(request!=CAMERA_REQUEST||!requestingCamera)return;
        requestingCamera=false;
        if(grants.length>0&&grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)scan();
        else notice("Para escanear hace falta permiso de cámara. También puedes escribir tu clave.",true);
    }
    private void scan(){
        screen("ACCESO PRIVADO","Escanea el QR","Centra el código de tu PC dentro del recuadro.");
        int attempt=generation;
        scanner=new QrPanel(this,new QrPanel.Listener(){
            @Override public void scanned(String value){
                if(attempt!=generation||isFinishing())return;
                login("");
                if(remember!=null)remember.setChecked(saveForCamera);
                submit(value);
            }
            @Override public void error(String message){
                if(attempt!=generation||isFinishing())return;
                login("");notice(message,true);
            }
        });
        add(scanner,18);
        add(button("Cancelar",false,v->login("")),15);
    }
    private void stopScanner(){
        if(scanner!=null){scanner.close();scanner=null;}
    }
    @Override protected void onPause(){
        if(scanner!=null){stopScanner();login("");}
        super.onPause();
    }
    @SuppressWarnings("deprecation")
    private void verifyPhone(int action){
        Intent intent=getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent(
            "KAMAY Admin",action==SAVE?"Proteger la clave en este teléfono":"Confirmar acceso privado");
        if(intent==null){pending=null;login("Activa un bloqueo de pantalla o usa tu clave privada.");return;}
        checkingPhone=true;
        try{startActivityForResult(intent,action);}
        catch(Exception e){checkingPhone=false;pending=null;login("Usa la clave de administrador.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(!checkingPhone || (request!=OPEN && request!=SAVE))return;
        checkingPhone=false;String hold=pending;pending=null;
        if(result!=RESULT_OK){lock("Desbloqueo cancelado.");return;}
        try {
            if(request==SAVE&&hold!=null){vault.save(hold);code=hold;home();}
            else if(request==OPEN){submit(vault.read());}
            else lock("");
        }catch(Exception ex){
            vault.clear();
            if(request==SAVE&&hold!=null){
                code=hold;home();notice("Acceso válido. El teléfono no pudo guardar la clave. Al volver, escanea el QR.",true);
            }else login("No se pudo abrir la clave guardada. Escanea el QR de nuevo.");
        }
    }
    private Runnable up;
    private long pausedAt;
    private static final long IDLE=300000L;
    private String query="";
    private int page;

    private static final java.time.ZoneId ZONE=java.time.ZoneId.of("America/La_Paz");
    private static final Locale ES=new Locale("es","BO");
    private static String val(JSONObject x,String k){
        return x==null||x.isNull(k)?"":x.optString(k,"").trim();
    }
    private static String or(String s,String fallback){return s.isEmpty()?fallback:s;}
    private static String date(String value,boolean time){
        if(value.isEmpty())return "Sin registro";
        try{
            if(value.length()==10)return java.time.LocalDate.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy",ES));
            return java.time.Instant.parse(value).atZone(ZONE).format(java.time.format.DateTimeFormatter.ofPattern(time?"dd MMM yyyy · HH:mm":"dd MMM yyyy",ES));
        }catch(Exception e){return "Sin fecha";}
    }
    private static long delta(JSONObject row,String k,String now,boolean ceil){
        try{
            double d=(java.time.Instant.parse(val(row,k)).toEpochMilli()-java.time.Instant.parse(now).toEpochMilli())/86400000.0;
            return Math.max(0L,(long)(ceil?Math.ceil(d):Math.floor(-d)));
        }catch(Exception e){return -1;}
    }
    private static String days(long n){return n==1?"1 día":n+" días";}
    private static String status(JSONObject x,String now){
        String s=val(x,"status");long n=delta(x,"ends",now,true);
        if(s.equals("expired"))return "Vencido";
        if(s.equals("canceled"))return "Cancelado";
        if(s.equals("past_due"))return "Pago pendiente";
        if(n==0)return val(x,"plan").equals("free")?"Prueba finalizada":"Vencido";
        String t=s.equals("trialing")?"En prueba":s.equals("active")?"Activo":"Sin estado";
        return n<0?t:t+" · "+days(n);
    }
    private static String plan(JSONObject x){
        switch(val(x,"plan")){case "free":return "Gratuito";case "basic":return "Básico";case "pro":return "Pro";default:return "Sin plan";}
    }
    private void show(String category,String title,String description,Runnable back){
        screen(category,title,description);up=back;
        feedback=text("",15,BAD,false);feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.setVisibility(View.GONE);add(feedback,12);
        if(back!=null){
            TextView prev=text("‹  Volver",16,GOLD,true);prev.setMinHeight(dp(44));prev.setGravity(Gravity.CENTER_VERTICAL);
            prev.setOnClickListener(v->{if(!busy)back.run();});
            content.addView(prev,2,lp(-1,-2,6));
        }
        touch();
    }
    private void command(String label,boolean solid,Runnable action){
        Button b=button(label,solid,v->{if(!busy&&code!=null)action.run();});add(b,solid?20:10);
        if(solid)primary=b;
    }
    private LinearLayout pane(int gap){
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16),dp(15),dp(16),dp(15));box.setBackground(shape(CARD,LINE,17));add(box,gap);return box;
    }
    private void copyEmailButton(LinearLayout parent,String address){
        copyButton(parent,address,"correo","Correo copiado");
    }
    private void copyButton(LinearLayout parent,String value,String label,String done){
        if(value==null||value.isEmpty())return;
        final int view=generation;
        Button copy=button("Copiar "+label,false,v->{
            if(view!=generation||code==null||busy)return;
            try{
                android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
                if(clipboard==null)throw new IllegalStateException();
                ClipData clip=ClipData.newPlainText("KAMAY",value);
                PersistableBundle mark=new PersistableBundle();
                mark.putBoolean("android.content.extra.IS_SENSITIVE",true);
                clip.getDescription().setExtras(mark);
                clipboard.setPrimaryClip(clip);
                Button source=(Button)v;
                source.setText("✓ "+done);source.setTextColor(MINT);
                source.announceForAccessibility(done);
                source.postDelayed(()->{
                    if(source.isAttachedToWindow()){source.setText("Copiar "+label);source.setTextColor(GOLD);}
                },1800);
            }catch(RuntimeException e){Toast.makeText(this,"No se pudo copiar.",Toast.LENGTH_SHORT).show();}
        });
        copy.setTextSize(14);copy.setMinHeight(dp(46));copy.setMinimumHeight(dp(46));
        copy.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30edcb85),shape(0xff302b1e,0xff5d4d2d,13),null));
        copy.setContentDescription("Copiar "+label+" de "+value);
        parent.addView(copy,lp(-1,-2,9));
    }
    private static String privateNumber(JSONObject row){
        String phone=val(row,"contact");
        return phone.matches("[+][1-9][0-9]{7,14}")?phone:"";
    }
    private static String countryName(JSONObject row,String key){
        String iso=val(row,key);
        if(!iso.matches("[A-Z]{2}")||iso.equals("XX")||iso.equals("ZZ"))return "";
        String country=new Locale("",iso).getDisplayCountry(new Locale("es"));
        return country.equals(iso)?"":country;
    }
    private void contactActions(LinearLayout box,JSONObject row,RequestPlatform origin){
        String phone=privateNumber(row),mail=val(row,"email");
        String network=countryName(row,"network_country");
        if(origin!=RequestPlatform.UNKNOWN||!network.isEmpty())
            field(box,"País de conexión al solicitar · aprox.",or(network,"Sin identificar"));
        boolean whatsapp=!phone.isEmpty();
        if(!whatsapp&&origin==RequestPlatform.DESKTOP)return;
        if(!whatsapp&&!Patterns.EMAIL_ADDRESS.matcher(mail).matches())return;
        if(whatsapp){
            String country=countryName(row,"phone_country");
            field(box,country.isEmpty()?"WhatsApp privado":"WhatsApp privado · "+country,phone);
            copyButton(box,phone,"número","Número copiado");
        }
        int view=generation;
        Button open=button(whatsapp?"Abrir WhatsApp":"Pedir WhatsApp por correo",false,v->{
            if(view!=generation||code==null||busy)return;
            Intent intent;
            if(whatsapp){
                intent=new Intent(Intent.ACTION_VIEW,Uri.parse("https://wa.me/"+phone.substring(1)));
            }else{
                String body="Hola, soy Arnel Ospino, de KAMAY. ¿Me compartes tu WhatsApp con el código de país para ayudarte con tu acceso a KAMAY? Nunca te pediré tu contraseña ni códigos de verificación. Gracias.";
                Uri draft=Uri.parse("mailto:"+Uri.encode(mail,"@")+"?subject="+Uri.encode("Tu acceso a KAMAY")+"&body="+Uri.encode(body));
                intent=new Intent(Intent.ACTION_SENDTO,draft);
            }
            try{startActivity(intent);}
            catch(ActivityNotFoundException|SecurityException e){
                Toast.makeText(this,whatsapp?"Copia el número y ábrelo en WhatsApp.":"Copia el correo y usa tu aplicación de correo.",Toast.LENGTH_LONG).show();
            }
        });
        if(whatsapp){
            open.setTextColor(MINT);
            open.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40499075),shape(0xff20392d,0xff34664f,13),null));
        }
        box.addView(open,lp(-1,-2,9));
    }
    private void field(LinearLayout box,String label,String value){
        if(value.isEmpty())return;
        box.addView(text(label,13,SOFT,false),lp(-1,-2,box.getChildCount()==0?0:12));
        box.addView(text(value,16,PAPER,true),lp(-1,-2,2));
    }
    private void metrics(String a,String x,String b,String y){
        LinearLayout row=new LinearLayout(this);row.setBaselineAligned(false);add(row,12);
        for(int i=0;i<2;i++){
            LinearLayout block=new LinearLayout(this);block.setOrientation(LinearLayout.VERTICAL);
            block.setBackground(shape(i==0?0xff20392d:0xff302c21,0,16));block.setPadding(dp(15),dp(14),dp(12),dp(14));
            block.addView(text(i==0?x:y,26,i==0?MINT:GOLD,true));
            block.addView(text(i==0?a:b,14,PAPER,false),lp(-1,-2,3));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);
            if(i==1)p.leftMargin=dp(10);row.addView(block,p);
        }
    }
    private void ask(String title,String body,String yes,Runnable positive){
        if(confirmation!=null||busy||code==null)return;
        int view=generation;
        confirmation=new AlertDialog.Builder(this).setTitle(title).setMessage(body)
            .setNegativeButton("Cancelar",null).setPositiveButton(yes,(d,w)->{
                if(code!=null&&!busy&&generation==view)positive.run();
            }).create();
        confirmation.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        confirmation.setOnDismissListener(d->{if(confirmation==d)confirmation=null;});
        confirmation.show();
    }
    private void touch(){
        timer.removeCallbacks(expire);
        if(code!=null&&pausedAt==0)timer.postDelayed(expire,IDLE);
    }
    @Override public void onUserInteraction(){super.onUserInteraction();touch();}
    @Override protected void onStop(){
        super.onStop();
        if(!checkingPhone&&!requestingCamera&&!isFinishing()&&!isChangingConfigurations()){
            if(code==null){lock("");return;}
            pausedAt=SystemClock.elapsedRealtime();
            timer.removeCallbacks(expire);timer.postDelayed(expire,IDLE);
        }
    }
    @Override protected void onResume(){
        super.onResume();
        if(pausedAt!=0&&SystemClock.elapsedRealtime()-pausedAt>=IDLE)lock("Han pasado cinco minutos. Vuelve a desbloquear.");
        pausedAt=0;touch();
    }
    @Override public void onBackPressed(){
        if(scanner!=null){login("");return;}
        if(code!=null&&up!=null){if(!busy)up.run();return;}
        if(code!=null){lock("");finishAndRemoveTask();return;}
        super.onBackPressed();
    }
    @Override protected void onDestroy(){
        stopScanner();generation++;timer.removeCallbacksAndMessages(null);worker.shutdownNow();
        if(confirmation!=null)confirmation.dismiss();
        code=pending=null;up=null;CardProvider.clear(this);super.onDestroy();
    }
    private interface Result {void accept(JSONObject item);}
    private String error(String k){
        switch(k){
            case "expired":return "Esta solicitud caducó o fue revisada. Actualiza la lista.";
            case "exists":return "Ese correo ya está registrado.";
            case "email":return "Revisa el correo electrónico.";
            case "weak":return "Usa una contraseña más segura.";
            case "limit":return "Demasiados intentos. Vuelve a intentarlo en unos minutos.";
            case "profile":return "El alta quedó incompleta. Revisa la ficha antes de repetirla.";
            case "missing":case "stale":return "La cuenta cambió. Vuelve a abrir la ficha.";
            case "provider":return "La vigencia o el plan se gestionan con un proveedor externo.";
            case "invalid":return "Revisa los datos e inténtalo de nuevo.";
            case "uncertain":return "No se pudo confirmar el cambio. Revisa la cuenta antes de repetirlo.";
            default:return "No se pudo conectar con KAMAY. Comprueba tu conexión y vuelve a intentarlo.";
        }
    }
    private void submit(String key){
        if(busy)return;
        boolean save=remember!=null&&remember.isChecked();
        int view=generation;busy=true;hideKeyboard();
        CharSequence title=primary.getText();primary.setEnabled(false);primary.setText("Comprobando acceso…");
        worker.execute(()->{
            String result=AdminApi.send(key,null,null);
            runOnUiThread(()->{
                if(view!=generation||isFinishing())return;
                busy=false;primary.setEnabled(true);primary.setText(title);
                if("ok".equals(result)){
                    if(access!=null)access.setText("");
                    if(save){pending=key;verifyPhone(SAVE);}else{code=key;home();}
                }else if("denied".equals(result)){login("");notice("La clave no coincide. Escanea el QR de tu PC.",true);}
                else notice(error(result),true);
            });
        });
    }
    private void setFields(View view,boolean enabled){
        if(view instanceof EditText)view.setEnabled(enabled);
        if(view instanceof ViewGroup){
            ViewGroup parent=(ViewGroup)view;
            for(int i=0;i<parent.getChildCount();i++)setFields(parent.getChildAt(i),enabled);
        }
    }
    private void request(JSONObject body,boolean writing,Result done){
        if(code==null||busy)return;
        int view=generation;String credential=code;busy=true;
        if(writing){hideKeyboard();setFields(content,false);}
        notice(writing?"Guardando cambios…":"Cargando…",false);
        worker.execute(()->{
            JSONObject data=AdminApi.call(credential,body);
            runOnUiThread(()->{
                if(view!=generation||isFinishing()||code==null)return;
                busy=false;if(writing)setFields(content,true);String status=val(data,"code");
                if("denied".equals(status)){lock("Vuelve a comprobar tu clave de administración.");return;}
                if(!"ok".equals(status)&&!"created".equals(status)&&!"saved".equals(status)){
                    notice(error(status),true);return;
                }
                notice("",false);done.accept(data);
            });
        });
    }
    // Los sondeos se limitan a la conversación visible. Nunca renuevan el bloqueo por inactividad.
    private boolean openChannel;
    private static String nonce(){return java.util.UUID.randomUUID().toString();}
    private EditText channelField(String label,int max,int lines){
        EditText e=new EditText(this);
        e.setHint(label);e.setContentDescription(label);e.setTextColor(PAPER);e.setHintTextColor(SOFT);
        e.setTextSize(16);e.setBackground(shape(CARD,LINE,16));e.setPadding(dp(15),dp(13),dp(15),dp(13));
        e.setMinLines(lines);e.setMaxLines(lines==1?1:6);e.setGravity(Gravity.START|Gravity.TOP);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|(lines>1?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setSaveEnabled(false);add(e,12);
        return e;
    }
    private void channels(String before){
        openChannel=false;
        show("KAMAY","Mensajes","Arnel Ospino · Propietario de KAMAY",this::home);
        command("Novedades para todos   ›",false,()->newsPage(""));
        command(before.isEmpty()?"Actualizar mensajes":"Conversaciones recientes",false,()->channels(""));
        request(fields("action","canal_inbox","before",before),false,data->{
            JSONArray rows=data.optJSONArray("rows");
            if(rows==null||rows.length()==0){note("Tu bandeja está al día","Abre la ficha de una barbería para iniciar un chat privado.");return;}
            for(int i=0;i<rows.length();i++){
                JSONObject x=rows.optJSONObject(i);if(x==null)continue;
                String id=val(x,"member"),title=or(val(x,"name"),val(x,"shop"));
                int count=x.optInt("unread");
                LinearLayout item=pane(10);
                item.addView(text(title+(count>0?"   ·   "+count+" sin leer":""),17,count>0?MINT:PAPER,true));
                item.addView(text(val(x,"shop")+"   ·   "+date(val(x,"sent"),true),12,SOFT,false));
                TextView preview=text((x.optBoolean("mine")?"Tú · ":"")+val(x,"preview"),15,SOFT,false);
                preview.setMaxLines(2);preview.setEllipsize(TextUtils.TruncateAt.END);item.addView(preview,lp(-1,-2,6));
                item.addView(text("Abrir conversación   ›",14,GOLD,true),lp(-1,-2,9));
                item.setOnClickListener(v->{if(!busy)new Conversation(id,title,()->channels(before)).open();});
            }
            if(data.optBoolean("more"))command("Ver conversaciones anteriores",false,()->channels(val(rows.optJSONObject(rows.length()-1),"cursor")));
        });
    }
    private final class Conversation {
        final String id,title; final Runnable back;
        String cursor="",oldest="",draft="",key=nonce(),receipt="";
        int pageId; boolean waiting,history;
        LinearLayout messages;ScrollView inner;EditText entry;Button previous;
        TextView hint;
        Conversation(String id,String title,Runnable back){this.id=id;this.title=title;this.back=back;}
        boolean active(){return pageId==generation&&code!=null&&!isFinishing()&&!isDestroyed();}
        JSONObject op(String name){return fields("action","canal_"+name,"member",id);}
        void open(){
            show("CHAT PRIVADO",title,"Respondes como Arnel Ospino, propietario de KAMAY.",back);
            pageId=generation;
            hint=text("Cargando conversación…",13,SOFT,false);add(hint,12);
            previous=button("Ver anteriores",false,v->{if(!busy&&!waiting)pull(true);});
            previous.setVisibility(View.GONE);add(previous,6);
            inner=new ScrollView(MainActivity.this);inner.setFillViewport(false);
            inner.setBackground(shape(0xff151d17,LINE,18));inner.setNestedScrollingEnabled(true);
            messages=new LinearLayout(MainActivity.this);messages.setOrientation(LinearLayout.VERTICAL);
            messages.setPadding(dp(10),dp(10),dp(10),dp(10));inner.addView(messages);
            content.addView(inner,lp(-1,dp(Math.max(210,Math.min(370,getResources().getConfiguration().screenHeightDp/3))),12));
            inner.setOnTouchListener((v,e)->{if(e.getAction()==MotionEvent.ACTION_DOWN)v.getParent().requestDisallowInterceptTouchEvent(true);return false;});
            entry=channelField("Mensaje privado",1200,2);
            command("Enviar mensaje",true,this::send);
            command("Actualizar conversación",false,()->pull(false));
            pull(false);schedule();
        }
        void schedule(){
            timer.postDelayed(()->{
                if(!active())return;
                if(pausedAt==0&&hasWindowFocus()&&!busy&&!waiting&&!history)pull(false);
                schedule();
            },8000);
        }
        void send(){
            String body=entry.getText().toString().trim();
            if(body.isEmpty()){entry.setError("Escribe un mensaje");return;}
            if(!body.equals(draft)){draft=body;key=nonce();}
            request(fields("action","canal_send","member",id,"body",draft,"nonce",key),true,d->{
                entry.setText("");draft="";history=false;cursor="";
                hint.setText("Mensaje enviado");pull(false);
            });
        }
        void pull(boolean past){
            if(!active()||waiting||busy)return;
            JSONObject query=op("thread");
            if(past)try{query.put("before",oldest);}catch(JSONException ignored){return;}
            String credential=code;waiting=true;
            worker.execute(()->{
                JSONObject d=AdminApi.call(credential,query);
                runOnUiThread(()->{
                    waiting=false;if(!active()||pausedAt!=0)return;
                    if("denied".equals(val(d,"code"))){lock("Vuelve a ingresar.");return;}
                    JSONArray rows=d.optJSONArray("rows");
                    if(rows==null){hint.setText("Sin conexión. Vuelve a actualizar la conversación.");return;}
                    String top=val(rows.optJSONObject(0),"cursor");
                    if(!past&&top.equals(cursor)&&!history&&messages.getChildCount()>0){
                        hint.setText("Chat privado · "+date(val(rows.optJSONObject(0),"sent"),true));
                        if(!top.equals(receipt))mark(top);return;
                    }
                    if(!past){messages.removeAllViews();cursor=top;history=false;}
                    else history=true;
                    int height=messages.getHeight(),offset=inner.getScrollY();
                    if(rows.length()==0&&!past)hint.setText("Escribe el primer mensaje.");
                    else hint.setText(history?"Historial · Toca Actualizar para volver al último mensaje":"Chat privado · "+date(val(rows.optJSONObject(0),"sent"),true));
                    for(int i=0;i<rows.length();i++){
                        JSONObject msg=rows.optJSONObject(i);if(msg==null)continue;
                        boolean mine=msg.optBoolean("mine");
                        LinearLayout bubble=new LinearLayout(MainActivity.this);bubble.setOrientation(LinearLayout.VERTICAL);
                        bubble.setBackground(shape(mine?GOLD:CARD,0,14));bubble.setPadding(dp(12),dp(9),dp(12),dp(8));
                        bubble.addView(text(val(msg,"body"),16,mine?BG:PAPER,false));
                        bubble.addView(text((mine?"Tú":"Barbería")+" · "+date(val(msg,"sent"),true),11,mine?0xff504226:SOFT,false),lp(-1,-2,5));
                        LinearLayout.LayoutParams p=lp(-2,-2,7);p.gravity=mine?Gravity.END:Gravity.START;
                        if(mine)p.leftMargin=dp(24);else p.rightMargin=dp(24);
                        messages.addView(bubble,0,p);
                    }
                    if(rows.length()>0)oldest=val(rows.optJSONObject(rows.length()-1),"cursor");
                    previous.setVisibility(d.optBoolean("more")?View.VISIBLE:View.GONE);
                    inner.post(()->{if(active())inner.scrollTo(0,past?offset+messages.getHeight()-height:messages.getHeight());});
                    if(!past&&!top.isEmpty()&&!top.equals(receipt))mark(top);
                });
            });
        }
        void mark(String item){
            String credential=code;
            worker.execute(()->{
                JSONObject d=AdminApi.call(credential,fields("action","canal_read","member",id,"item",item));
                runOnUiThread(()->{if(active()&&"saved".equals(val(d,"code")))receipt=item;});
            });
        }
    }
    private void newsPage(String before){
        show("KAMAY","Novedades","Visibles para todas las cuentas aprobadas en el canal web.",()->channels(""));
        command("Escribir novedad",true,this::newPost);
        command("Actualizar publicaciones",false,()->newsPage(""));
        request(fields("action","canal_news","before",before),false,data->{
            JSONArray rows=data.optJSONArray("rows");
            if(rows==null||rows.length()==0){notice("No hay novedades publicadas.",false);return;}
            for(int i=0;i<rows.length();i++){
                JSONObject x=rows.optJSONObject(i);if(x==null)continue;
                String id=val(x,"cursor"),title=val(x,"title");
                LinearLayout box=pane(15);box.addView(text(date(val(x,"sent"),true),12,GOLD,false));
                box.addView(text(title,19,PAPER,true),lp(-1,-2,6));box.addView(text(val(x,"body"),15,SOFT,false),lp(-1,-2,8));
                command("Retirar novedad",false,()->ask("¿Retirar esta publicación?",title+" dejará de aparecer para todos.","Retirar",()->
                    request(fields("action","canal_withdraw","item",id),true,r->newsPage(""))));
            }
            if(data.optBoolean("more"))command("Ver anteriores",false,()->newsPage(val(rows.optJSONObject(rows.length()-1),"cursor")));
        });
    }
    private void newPost(){
        show("NOVEDAD","Nueva publicación","Arnel Ospino · Propietario de KAMAY",()->newsPage(""));
        EditText title=channelField("Título",90,1),body=channelField("¿Qué cambió para los barberos?",1200,5);
        note("Para todas las barberías","No incluyas datos de clientes ni información de una conversación privada.");
        String[] last={"",""};
        command("Revisar publicación",true,()->{
            String t=title.getText().toString().trim(),s=body.getText().toString().trim().replace("\r\n","\n");
            if(t.isEmpty()||s.isEmpty()){notice("Escribe un título y el contenido.",true);return;}
            if(!last[0].equals(t+"\n"+s)){last[0]=t+"\n"+s;last[1]=nonce();}
            ask("¿Publicar para todos?",t+"\n\n"+s+"\n\nArnel Ospino · Propietario de KAMAY","Publicar",()->
              request(fields("action","canal_publish","title",t,"body",s,"nonce",last[1]),true,r->newsPage("")));
        });
    }
    private boolean pushChecked,openInbox;
    private SharedPreferences alerts(){return getSharedPreferences("alerts",MODE_PRIVATE);}
    private void enableAlerts(boolean manual) {
        if(code==null)return;
        int view=generation;
        Alerts.enable(this,token->{
            if(view!=generation||code==null||isFinishing())return;
            if(token==null){if(manual)notice("Permite los avisos en Ajustes de Android y comprueba tu conexión.",true);return;}
            String key=code;
            worker.execute(()->{
                boolean ok="saved".equals(AdminApi.call(key,fields("action","enroll","token",token)).optString("code"));
                if(ok)alerts().edit().putBoolean("enabled",true).putBoolean("renew",false).apply();
                runOnUiThread(()->{
                    if(view!=generation||code==null||isFinishing())return;
                    if(manual&&ok&&!busy&&up==null){home();return;}
                    if(!ok)notice("No se activaron los avisos. Pulsa el botón para reintentar.",true);
                    else if(manual)notice("Avisos activados.",false);
                });
            });
        });
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);setIntent(i);
        if("com.kamay.admin.CHANNEL".equals(i.getAction())){
            openChannel=true;
            if(code!=null&&!busy&&up==null&&(pausedAt==0||SystemClock.elapsedRealtime()-pausedAt<IDLE))channels("");
        }else if("com.kamay.admin.REQUESTS".equals(i.getAction())){
            openInbox=true;
            if(code!=null&&!busy&&up==null&&(pausedAt==0||SystemClock.elapsedRealtime()-pausedAt<IDLE)){openInbox=false;inbox();}
        }
    }
    private void platformBadge(LinearLayout box,RequestPlatform origin){
        int ink=origin==RequestPlatform.ANDROID?MINT:origin.web()?GOLD:SOFT;
        int fill=origin==RequestPlatform.ANDROID?0xff20392d:origin.web()?0xff392f20:0xff29332e;
        TextView tag=text(origin.label(),15,ink,true);
        tag.setBackground(shape(fill,0,12));
        tag.setPadding(dp(12),dp(9),dp(12),dp(9));
        tag.setContentDescription("Solicitud desde "+origin.title+". "+origin.contact);
        box.addView(tag,lp(-1,-2,box.getChildCount()==0?0:9));
    }
    private void inbox(){
        show("ACCESOS","Solicitudes","Confirma con el barbero que controla el correo y que él eligió la contraseña. No se la pidas.",this::home);
        command("Actualizar",false,this::inbox);
        request(fields("action","inbox"),false,data->{
            JSONArray rows=data.optJSONArray("rows");
            if(rows==null||rows.length()==0){notice("No hay solicitudes pendientes.",false);return;}
            for(int i=0;i<rows.length();i++){
                JSONObject x=rows.optJSONObject(i);if(x==null)continue;
                String id=val(x,"id"),email=val(x,"email");
                RequestPlatform origin=RequestPlatform.from(val(x,"platform"));
                LinearLayout box=pane(15);
                platformBadge(box,origin);
                field(box,"Solicitante",val(x,"name"));field(box,"Correo",email);
                copyEmailButton(box,email);
                contactActions(box,x,origin);
                field(box,"Recibida",date(val(x,"created_at"),true));
                field(box,"Aviso de aprobación",x.optBoolean("linked")?"Activado":"Sin activar");
                command("Aprobar · 7 días",true,()->ask("¿Activar prueba para "+email+"?",
                    origin.label()+"\n\nAprueba solo si verificaste que hizo la solicitud. Al confirmar se crea su barbería y comienzan los 7 días.",
                    "Aprobar",()->decide(id,"approve",x)));
                command("Rechazar",false,()->ask("¿Rechazar esta solicitud?",email+" no recibirá un acceso.","Rechazar",()->decide(id,"reject",x)));
            }
        });
    }
    private void decide(String id,String op,JSONObject row){
        request(fields("action",op,"id",id),true,data->{
            String msg=op.equals("reject")?"Solicitud rechazada.":data.optBoolean("notified")?
                "Prueba activada. El proveedor aceptó el aviso.":row.optBoolean("linked")?
                "Prueba activada. No se pudo enviar el aviso. Puede consultar el estado con su código.":
                "Prueba activada. El barbero puede consultar el estado con su código.";
            show("ACCESOS","Solicitud revisada",msg,this::home);
            if(op.equals("approve")){
                RequestPlatform origin=RequestPlatform.from(or(val(data,"platform"),val(row,"platform")));
                String name=val(row,"name"),member=val(data,"member");
                LinearLayout box=pane(15);
                platformBadge(box,origin);
                field(box,"Barbero",name);
                field(box,"Correo",val(row,"email"));
                copyEmailButton(box,val(row,"email"));
                contactActions(box,row,origin);
                String hint=origin==RequestPlatform.ANDROID?
                    (privateNumber(row).isEmpty()?"Pídele su WhatsApp por correo para coordinar el acceso.":"Confirma el destinatario y envíale el enlace de Google Play por WhatsApp."):
                    origin.web()?(privateNumber(row).isEmpty()?"Puedes pedirle su WhatsApp por correo o abrir el chat privado.":"Puedes contactarlo por WhatsApp o por el chat privado de KAMAY."):
                    "Confirma qué equipo usa antes de enviarle instrucciones.";
                box.addView(text(hint,15,SOFT,false),lp(-1,-2,12));
                if(origin.web()&&!member.isEmpty())
                    command("Abrir chat privado   ›",false,()->new Conversation(member,name,this::inbox).open());
            }
            command("Ver solicitudes",true,this::inbox);command("Ir a accesos",false,this::home);
        });
    }
    private void home(){
        if(openChannel){channels("");return;}
        if(openInbox){openInbox=false;inbox();return;}
        show("ADMINISTRACIÓN","Accesos","Busca por barbería, propietario o correo.",null);
        command("Solicitudes de acceso   ›",false,this::inbox);
        command("Mensajes y novedades   ›",false,()->channels(""));
        boolean ready=alerts().getBoolean("enabled",false)&&Alerts.allowed(this);
        command(ready?"✓ Avisos activos · Volver a vincular":"Activar avisos de solicitudes y mensajes",false,()->enableAlerts(true));
        if(ready&&(!pushChecked||alerts().getBoolean("renew",false))){pushChecked=true;enableAlerts(false);}
        command("＋   Nuevo usuario",true,()->create());
        directory(null,"list",query,page);
        if(vault.present())command("Olvidar acceso guardado",false,()->ask("¿Olvidar el acceso?",
            "Necesitarás volver a escanear el QR de tu PC.","Olvidar",()->{vault.clear();lock("");}));
    }
    private EditText shortText(String label,String hint,String initial){
        EditText e=input(label,hint,false,false);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});e.setText(initial);
        return e;
    }
    private void directory(JSONObject owner,String section,String term,int offset){
        boolean main=owner==null,clients=section.equals("clients");
        if(!main)show("ACTIVIDAD",clients?"Clientes":"Reservas",val(owner,"shop"),()->detail(val(owner,"id"),""));
        EditText search=shortText("Buscar",main?"Nombre, barbería o correo":clients?"Nombre, teléfono o correo":"Cliente, servicio o fecha",term);
        search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        LinearLayout area=new LinearLayout(this);area.setOrientation(LinearLayout.VERTICAL);
        Runnable go=()->{
            if(busy||code==null)return;
            String q=search.getText().toString().trim();
            if(main){query=q;page=0;home();}else directory(owner,section,q,0);
        };
        search.setOnEditorActionListener((v,id,ev)->{if(id==EditorInfo.IME_ACTION_SEARCH){go.run();return true;}return false;});
        command("Buscar o actualizar",false,go);add(area,18);
        JSONObject body=number(fields("action",section,"q",term),"offset",offset);
        if(!main)try{body.put("id",val(owner,"id"));}catch(Exception e){return;}
        request(body,false,data->{
            JSONArray rows=data.optJSONArray("rows");int total=data.optInt("total");
            if(rows==null){notice("Respuesta incompleta. Actualiza el listado.",true);return;}
            int n=rows.length();
            String caption=main?"ACCESOS":clients?"CLIENTES":"RESERVAS";
            area.addView(small(caption+"    "+(n==0?"0":(offset+1)+" – "+(offset+n))+"  /  "+total,MINT));
            if(n==0)area.addView(text(term.isEmpty()?"Sin registros todavía.":"No se encontraron resultados.",16,SOFT,false),lp(-1,-2,16));
            for(int i=0;i<n;i++){
                JSONObject x=rows.optJSONObject(i);if(x==null)continue;
                LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);
                tile.setPadding(dp(16),dp(15),dp(16),dp(15));
                tile.setBackground(new RippleDrawable(ColorStateList.valueOf(0x336c9e7c),shape(CARD,LINE,17),null));
                area.addView(tile,lp(-1,-2,11));
                if(main){
                    String state=status(x,val(data,"now"));
                    tile.addView(text(plan(x)+"   /   "+state,state.length()>35?12:13,
                        state.contains("finalizada")||state.equals("Vencido")?BAD:MINT,true));
                    tile.addView(text(or(val(x,"shop"),"Mi barbería"),21,PAPER,true),lp(-1,-2,6));
                    tile.addView(text(val(x,"name"),15,SOFT,false),lp(-1,-2,4));
                    tile.addView(text(val(x,"email"),15,SOFT,false),lp(-1,-2,2));
                    RequestPlatform origin=RequestPlatform.from(val(x,"platform"));
                    if(origin!=RequestPlatform.UNKNOWN)platformBadge(tile,origin);
                    copyEmailButton(tile,val(x,"email"));
                    tile.addView(text("Ver ficha    ›",15,GOLD,true),lp(-1,-2,12));
                    tile.setOnClickListener(v->{if(!busy)detail(val(x,"id"),"");});
                }else if(clients){
                    tile.addView(text(or(val(x,"name"),"Sin nombre"),18,PAPER,true));
                    field(tile,"Teléfono",val(x,"phone"));field(tile,"Correo",val(x,"email"));
                    tile.addView(text("Desde "+date(val(x,"joined"),false)+"   ·   "+x.optInt("visits")+" visitas",14,MINT,false),lp(-1,-2,9));
                }else{
                    String h=val(x,"hour"),tag=val(x,"status");
                    switch(tag){case "completed":tag="Completada";break;case "cancelled":tag="Cancelada";break;
                        case "pending":tag="Pendiente";break;case "confirmed":tag="Confirmada";break;}
                    tile.addView(text(date(val(x,"day"),false)+"   "+h.substring(0,Math.min(h.length(),5)),15,GOLD,true));
                    tile.addView(text(or(val(x,"name"),"Sin nombre"),19,PAPER,true),lp(-1,-2,6));
                    field(tile,"Servicio",val(x,"service"));field(tile,"Barbero",val(x,"barber"));
                    tile.addView(text(tag+"   ·   "+val(x,"minutes")+" min   ·   "+val(owner,"currency")+" "+val(x,"price"),14,MINT,false),lp(-1,-2,10));
                }
            }
            for(int d:new int[]{-15,15}){
                int target=offset+d;if(target<0||target>=total)continue;
                area.addView(button(d<0?"‹  Anterior":"Siguiente  ›",false,v->{
                    if(main){page=target;home();}else directory(owner,section,term,target);
                }),lp(-1,-2,12));
            }
            area.setAlpha(.1f);area.animate().alpha(1f).setDuration(180).start();
        });
    }
    private void detail(String id,String message){
        show("CUENTA","Ficha del usuario","Datos de la barbería",this::home);
        command("Volver a consultar",false,()->detail(id,message));
        request(fields("action","detail","id",id),false,x->{
            show("FICHA DEL USUARIO",or(val(x,"shop"),"Mi barbería"),val(x,"name")+"\n"+val(x,"email"),this::home);
            if(!message.isEmpty())notice(message,false);
            String now=val(x,"now");
            copyEmailButton(content,val(x,"email"));
            LinearLayout requested=pane(12);
            requested.addView(small("DISPOSITIVO DE SOLICITUD",SOFT));
            RequestPlatform origin=RequestPlatform.from(val(x,"platform"));
            platformBadge(requested,origin);
            contactActions(requested,x,origin);
            LinearLayout summary=pane(16);
            summary.addView(text(plan(x)+"   /   "+status(x,now),19,MINT,true));
            field(summary,"Vigencia",val(x,"ends").isEmpty()?"Sin fecha límite registrada":date(val(x,"ends"),true));
            long age=delta(x,"joined",now,false);
            field(summary,"Alta",date(val(x,"joined"),false)+(age<0?"":"   ·   Hace "+days(age)));
            field(summary,"Último ingreso",val(x,"login").isEmpty()?"Todavía no ingresó":date(val(x,"login"),true));
            field(summary,"Teléfono del negocio",val(x,"phone"));
            if(val(x,"plan").equals("free")&&delta(x,"ends",now,true)==0&&!val(x,"status").equals("expired"))
                summary.addView(text("La prueba terminó. El plan gratuito no se bloquea automáticamente por fecha.",14,GOLD,false),lp(-1,-2,10));
            command("Crear imagen de acceso",true,()->card(x,null));
            command("Abrir chat privado   ›",false,()->new Conversation(id,or(val(x,"name"),val(x,"shop")),()->detail(id,"")).open());
            metrics("Clientes",val(x,"clients"),"Reservas",val(x,"bookings"));
            metrics("Días con atención",val(x,"days"),"Servicios activos",val(x,"services"));
            LinearLayout activity=pane(12);
            field(activity,"Reservas por estado",val(x,"completed")+" completadas   ·   "+val(x,"canceled")+" canceladas\n"+
                val(x,"confirmed")+" confirmadas   ·   "+val(x,"pending")+" pendientes");
            field(activity,"Última atención",date(val(x,"latest"),false));
            field(activity,"Reservas en la web",x.optBoolean("online")?"Habilitadas":"Desactivadas");
            command("Ver clientes   ›",false,()->directory(x,"clients","",0));
            command("Ver reservas   ›",false,()->directory(x,"bookings","",0));
            add(small("GESTIONAR ACCESO",MINT),26);
            command("Editar nombre y barbería",false,()->edit(x,"rename"));
            command("Cambiar correo",false,()->edit(x,"email"));
            command("Nueva contraseña",false,()->edit(x,"password"));
            if(!val(x,"plan").equals("pro"))command("Activar plan Pro",false,()->edit(x,"plan"));
            command("Ajustar vigencia",false,()->edit(x,"period"));
            command("Volver a accesos",false,this::home);
        });
    }
    private boolean validEmail(String s){
        if(Patterns.EMAIL_ADDRESS.matcher(s).matches()&&s.length()<=254)return true;
        email.requestFocus();email.setError("Revisa el correo.");return false;
    }
    private boolean validPass(String s,String address){
        if(s.codePointCount(0,s.length())<10||s.trim().isEmpty()||s.getBytes(StandardCharsets.UTF_8).length>72||s.equalsIgnoreCase(address)){
            password.requestFocus();password.setError("Usa 10 caracteres o más, hasta 72 bytes y una clave distinta del correo.");return false;
        }
        return true;
    }
    private void create(){
        show("ALTA","Nuevo usuario","Crea una barbería con siete días de prueba.",this::home);
        EditText who=shortText("Nombre del propietario","Nombre y apellido","");
        EditText shop=shortText("Barbería","Mi barbería","");
        email=input("Correo electrónico","nombre@correo.com",false,false);
        password=input("Contraseña","Mínimo 10 caracteres",true,false);
        command("Revisar y crear",true,()->{
            String n=who.getText().toString().trim(),s=or(shop.getText().toString().trim(),"Mi barbería");
            String mail=email.getText().toString().trim().toLowerCase(Locale.ROOT),pass=password.getText().toString();
            if(n.isEmpty()){who.setError("Escribe el nombre");who.requestFocus();return;}
            if(!validEmail(mail)||!validPass(pass,mail))return;
            hideKeyboard();
            ask("¿Crear la cuenta?",n+"\n"+s+"\n"+mail+"\n\nEl correo quedará confirmado. Comprueba que le pertenezca.","Crear",()->
                request(fields("action","register","name",n,"shop",s,"email",mail,"password",pass),true,r->{
                    password.setText("");query="";page=0;
                    card(fields("id",val(r,"id"),"shop",s,"name",n,"email",mail),pass);
                }));
        });
        note("Acceso inmediato","Al crear la cuenta podrás compartir una tarjeta personalizada con el barbero.");
    }
    private void edit(JSONObject x,String op){
        String id=val(x,"id"),mail=val(x,"email");
        String title=op.equals("rename")?"Editar perfil":op.equals("period")?"Vigencia":op.equals("plan")?"Plan Pro":op.equals("email")?"Cambiar correo":"Nueva contraseña";
        show("EDITAR ACCESO",title,val(x,"shop")+"\n"+mail,()->detail(id,""));
        JSONObject base=fields("action",op,"id",id,"shop_id",val(x,"shop_id"));
        if(op.equals("rename")){
            EditText name=shortText("Nombre del propietario","Nombre",val(x,"name")),shop=shortText("Nombre de la barbería","Barbería",val(x,"shop"));
            command("Guardar datos",true,()->{
                String n=name.getText().toString().trim(),s=shop.getText().toString().trim();
                if(n.isEmpty()||s.isEmpty()){notice("Completa los dos nombres.",true);return;}
                ask("¿Actualizar los nombres?",n+"\n"+s+"\n\nEl nombre del negocio también cambia en reservas.","Guardar",()->
                    request(fields("action",op,"id",id,"shop_id",val(x,"shop_id"),"name",n,"shop",s),true,r->detail(id,"Perfil actualizado.")));
            });
        }else if(op.equals("period")){
            note("Vigencia actual",status(x,val(x,"now"))+"\n"+date(val(x,"ends"),true));
            EditText limit=shortText("Días a partir de hoy","Por ejemplo, 30","");
            limit.setInputType(InputType.TYPE_CLASS_NUMBER);
            limit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
            command("Revisar vigencia",true,()->{
                int n;try{n=Integer.parseInt(limit.getText().toString());}catch(Exception e){n=0;}
                if(n<1||n>3650){limit.setError("Usa entre 1 y 3650 días.");return;}
                final int count=n;
                String until=date(java.time.Instant.now().plusSeconds(count*86400L).toString(),false);
                ask("¿Reemplazar la vigencia?",val(x,"shop")+"\n"+days(count)+" desde ahora, hasta el "+until+".\n\nSe reemplaza la fecha anterior y se reactiva el plan "+plan(x)+". No se realiza ningún cobro.","Confirmar",()->
                    request(number(base,"days",count),true,r->detail(id,"Vigencia actualizada.")));
            });
            note("Plazo nuevo","Este número reemplaza los días que quedaban. En el plan gratuito, la fecha indica el fin de la prueba.");
        }else if(op.equals("plan")){
            note("Plan actual",plan(x)+"   ·   "+status(x,val(x,"now"))+"\n"+date(val(x,"ends"),true));
            EditText limit=shortText("Días de Pro a partir de hoy","Por ejemplo, 30","");
            limit.setInputType(InputType.TYPE_CLASS_NUMBER);
            limit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
            command("Revisar plan Pro",true,()->{
                int n;try{n=Integer.parseInt(limit.getText().toString());}catch(Exception e){n=0;}
                if(n<1||n>3650){limit.setError("Usa entre 1 y 3650 días.");return;}
                final int count=n;
                String until=date(java.time.Instant.now().plusSeconds(count*86400L).toString(),false);
                ask("¿Activar el plan Pro?",val(x,"shop")+"\nPlan "+plan(x)+" → Pro\n"+days(count)+" desde ahora, hasta el "+until+".\n\nSe reemplaza la fecha anterior, se activa el plan Pro y no se realiza ningún cobro.","Confirmar",()->
                    request(number(fields("action","plan","id",id,"shop_id",val(x,"shop_id"),"plan","pro"),"days",count),true,r->detail(id,"Plan Pro activado.")));
            });
            note("Plan superior","El plan Pro reemplaza la vigencia anterior desde hoy. Para renovarlo después usa Ajustar vigencia.");
        }else if(op.equals("email")){
            email=input("Nuevo correo","nombre@correo.com",false,false);
            command("Cambiar correo",true,()->{
                String address=email.getText().toString().trim().toLowerCase(Locale.ROOT);
                if(!validEmail(address))return;
                if(address.equalsIgnoreCase(mail)){notice("Es el correo actual.",true);return;}
                ask("¿Cambiar el acceso?",mail+"\n↓\n"+address+"\n\nSe sustituirá el correo de entrada sin enviar confirmación. Verifica al propietario.","Cambiar",()->
                    request(fields("action",op,"id",id,"shop_id",val(x,"shop_id"),"expected",mail,"email",address),true,r->detail(id,"Correo actualizado.")));
            });
        }else{
            password=input("Nueva contraseña","Mínimo 10 caracteres",true,false);
            command("Cambiar contraseña",true,()->{
                String p=password.getText().toString();if(!validPass(p,mail))return;
                ask("¿Reemplazar la contraseña?",mail+"\n\nLa clave anterior dejará de funcionar. Confirma que estás ayudando al propietario.","Cambiar",()->
                    request(fields("action",op,"id",id,"shop_id",val(x,"shop_id"),"expected",mail,"password",p),true,r->{
                        password.setText("");card(x,p);
                    }));
            });
            note("Clave nueva","Las contraseñas anteriores no se pueden consultar.");
        }
    }
    private void card(JSONObject x,String pass){
        String id=val(x,"id");
        show("VISTA PREVIA",pass==null?"Imagen de acceso":"Acceso listo",
            pass==null?"Verifica el correo antes de enviarla.":"El cambio se guardó. Al salir de aquí no podrás recuperar la contraseña.",
            ()->detail(id,""));
        ImageView image=new ImageView(this);
        image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("Tarjeta para "+val(x,"name")+" de "+val(x,"shop"));
        image.setClipToOutline(true);image.setBackground(shape(CARD,LINE,18));
        CheckBox secret=new CheckBox(this);secret.setText("Incluir contraseña en la imagen");
        secret.setTextColor(GOLD);secret.setTextSize(15);secret.setMinHeight(dp(48));
        if(pass!=null)add(secret,14);
        add(image,16);
        Runnable render=()->{
            Bitmap bmp=AccessCard.draw(val(x,"shop"),val(x,"name"),val(x,"email"),secret.isChecked()?pass:null);
            image.setImageBitmap(bmp);
            notice(secret.isChecked()?"La imagen muestra la contraseña. Compártela solo con el propietario.":"",secret.isChecked());
        };
        secret.setOnCheckedChangeListener((b,on)->render.run());render.run();
        command("Compartir imagen",true,()->{
            boolean sensitive=secret.isChecked();
            Runnable send=()->{
                int view=generation;
                Bitmap bitmap=((BitmapDrawable)image.getDrawable()).getBitmap();
                busy=true;primary.setEnabled(false);secret.setEnabled(false);notice("Preparando imagen…",false);
                worker.execute(()->{
                    java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
                    boolean ok=bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
                    byte[] png=ok?out.toByteArray():null;
                    runOnUiThread(()->{
                        if(view!=generation||code==null||isFinishing())return;
                        busy=false;primary.setEnabled(true);secret.setEnabled(true);
                        if(png==null){notice("No se pudo generar la imagen.",true);return;}
                        try{
                            startActivity(CardProvider.share(this,png));
                            if(sensitive)secret.setChecked(false);
                            notice("",false);
                        }catch(Exception e){CardProvider.clear(this);notice("No se pudo abrir el menú para compartir.",true);}
                    });
                });
            };
            if(sensitive)ask("La imagen incluye la contraseña","Comprueba que el destinatario sea "+val(x,"name")+" ("+val(x,"email")+"). Quien tenga la imagen podrá acceder a esa cuenta.","Continuar",send);
            else send.run();
        });
        command("Ver ficha",false,()->detail(id,""));
        command("Volver a accesos",false,this::home);
    }
}
