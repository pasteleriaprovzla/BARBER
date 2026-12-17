package com.kamay.admin;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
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
        stopScanner();hideKeyboard();generation++;busy=false;email=password=access=null;remember=null;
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
        timer.removeCallbacks(expire);code=pending=null;
        if(confirmation!=null)confirmation.dismiss();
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
            submit(value,null,null);
        });
        add(button("Volver al lector QR",false,v->{if(!busy)login("");}),12);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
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
                submit(value,null,null);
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
            if(request==SAVE&&hold!=null){vault.save(hold);code=hold;form();}
            else if(request==OPEN){submit(vault.read(),null,null);}
            else lock("");
        }catch(Exception ex){
            vault.clear();
            if(request==SAVE&&hold!=null){
                code=hold;form();notice("Acceso válido. El teléfono no pudo guardar la clave. Al volver, escanea el QR.",true);
            }else login("No se pudo abrir la clave guardada. Escanea el QR de nuevo.");
        }
    }
    private void form(){
        screen("ADMINISTRACIÓN","Nuevo usuario","Crea una cuenta de barbero con acceso inmediato a KAMAY.");
        email=input("Correo electrónico","nombre@correo.com",false,false);
        password=input("Contraseña","Mínimo 10 caracteres",true,false);
        action("Crear cuenta",v->review());
        note("Sin confirmación por correo","Comprueba la dirección con el barbero antes de continuar. La contraseña no se guarda en este teléfono.");
        if(vault.present()){
            add(button("Olvidar mi clave en este teléfono",false,v->{
                if(busy)return;
                confirmation=new AlertDialog.Builder(this).setTitle("¿Olvidar la clave?")
                    .setMessage("La próxima vez necesitarás la clave privada de tu PC.")
                    .setPositiveButton("Olvidar",(d,w)->{vault.clear();lock("");})
                    .setNegativeButton("Cancelar",null).show();
            }),20);
        }
        touch();
    }
    private void review(){
        if(busy || code==null)return;
        String address=email.getText().toString().trim().toLowerCase(Locale.ROOT);
        String pass=password.getText().toString();
        if(!Patterns.EMAIL_ADDRESS.matcher(address).matches()||address.length()>254){
            email.requestFocus();email.setError("Revisa el correo electrónico.");return;
        }
        if(pass.codePointCount(0,pass.length())<10||pass.trim().isEmpty()||pass.getBytes(StandardCharsets.UTF_8).length>72){
            password.requestFocus();password.setError("Usa al menos 10 caracteres y hasta 72 bytes.");return;
        }
        if(pass.equalsIgnoreCase(address)){password.setError("Elige una contraseña distinta del correo.");return;}
        hideKeyboard();
        String credential=code;
        confirmation=new AlertDialog.Builder(this).setTitle("¿Crear esta cuenta?")
            .setMessage(address+"\n\nPodrá entrar en KAMAY sin verificar el correo. Confirma que la dirección le pertenece.")
            .setNegativeButton("Revisar",null)
            .setPositiveButton("Crear cuenta",(d,w)->{if(!busy&&credential.equals(code))submit(credential,address,pass);})
            .create();
        confirmation.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        confirmation.setOnDismissListener(d->{if(confirmation==d)confirmation=null;});
        confirmation.show();
    }
    private void touch(){
        timer.removeCallbacks(expire);if(code!=null)timer.postDelayed(expire,180000);
    }
    @Override public void onUserInteraction(){super.onUserInteraction();touch();}
    @Override protected void onStop(){
        super.onStop();
        if(!checkingPhone&&!requestingCamera&&!isFinishing()&&!isChangingConfigurations())lock("");
    }
    @Override protected void onDestroy(){
        stopScanner();generation++;timer.removeCallbacks(expire);worker.shutdownNow();
        if(confirmation!=null)confirmation.dismiss();code=pending=null;super.onDestroy();
    }
    private void submit(String value,String address,String pass){
        if(busy)return; final int run=generation;final boolean create=address!=null;
        final boolean save=!create&&remember!=null&&remember.isChecked();
        final CharSequence originalLabel=primary.getText();
        hideKeyboard();busy=true;primary.setEnabled(false);
        if(create){email.setEnabled(false);password.setEnabled(false);}
        primary.setText(create?"Creando cuenta…":"Comprobando acceso…");notice("",false);
        worker.execute(()->{
            final String result=AdminApi.send(value,address,pass);
            runOnUiThread(()->{
                if(run!=generation||isFinishing())return;
                busy=false;primary.setEnabled(true);
                primary.setText(originalLabel);
                if(create){email.setEnabled(true);password.setEnabled(true);}
                if(!create&&"ok".equals(result)){
                    if(access!=null)access.setText("");
                    if(save){pending=value;verifyPhone(SAVE);}else{code=value;form();}
                    return;
                }
                if(create&&("created".equals(result)||"profile".equals(result))){
                    password.setText("");boolean success="created".equals(result);
                    screen(success?"ALTA COMPLETADA":"REVISIÓN NECESARIA",success?"Cuenta creada":"Revisa el perfil",address);
                    note(success?"Acceso habilitado":"Cuenta registrada",success?
                        "El barbero ya puede entrar con su correo y contraseña. No necesita abrir un correo de confirmación.":
                        "Falta comprobar la barbería en Supabase. No repitas el alta.");
                    action("Crear otro usuario",v->form());touch();return;
                }
                String problem;
                switch(result){
                    case "denied":
                        code=null;pending=null;
                        login("");notice("La clave no coincide. Escanea el QR de tu PC o comprueba la clave.",true);return;
                    case "exists":problem="Ese correo ya tiene una cuenta. Su contraseña no cambió.";break;
                    case "email":problem="Revisa el correo electrónico.";break;
                    case "weak":problem="Usa una contraseña más segura con letras, números y símbolos.";break;
                    case "invalid":problem="Comprueba la dirección de correo y la contraseña.";break;
                    case "uncertain":problem="No se pudo verificar el resultado. Comprueba si existe la cuenta antes de repetir el alta.";break;
                    case "limit":problem="Hay demasiados intentos. Espera unos minutos.";break;
                    default:problem="No se pudo conectar con KAMAY. Comprueba tu conexión e inténtalo de nuevo.";
                }
                notice(problem,true);
            });
        });
    }
}
