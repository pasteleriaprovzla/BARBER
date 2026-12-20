// Registro opcional previo a la primera sesión. No modifica el vínculo de las citas.
(()=> {
 const $=id=>document.getElementById(id);
 const box=$('pendingBox'),field=$('pendingId'),send=$('pendingBind'),check=$('pendingStatus'),result=$('pendingMsg');
 const plugin=window.Capacitor?.isNativePlatform?.()?window.Capacitor.Plugins?.PushNotifications:null;
 const iphone=/iPad|iPhone|iPod/i.test(navigator.userAgent)||(navigator.platform==='MacIntel'&&navigator.maxTouchPoints>1);
 const standalone=()=>navigator.standalone||matchMedia('(display-mode: standalone)').matches;
 const publicKey='BG6AVQtflRY3tbpdf03EkLRnKDUoVoOUD5KyYTmtXaL0mzY0y0cl4Cg6hHv_KUiZ6zAnc3PdnzHSKmesA1LkNo0';
 const key=()=>Uint8Array.from(atob(publicKey.replace(/-/g,'+').replace(/_/g,'/')+'='),s=>s.charCodeAt(0));
 const api='https://lzeulzoztkpljvqjdxak.supabase.co/functions/v1/kamay-solicitudes';
 const code=()=>field.value.trim().toLowerCase().replace(/[\s-]+/g,'');
 const msgs={bound:'Avisos activados. Te avisaremos al aprobar tu solicitud.',pending:'Tu solicitud sigue en revisión.',approved:'¡Ya puedes ingresar! Escribe tu correo y contraseña arriba.',rejected:'Solicitud rechazada. Si necesitas ayuda, contacta a KAMAY.',expired:'El código no es válido o ya venció.',linked:'Ya hay otro dispositivo vinculado a esta solicitud.'};
 async function nativeDevice(){
   let status=await plugin.checkPermissions();
   if(status.receive!=='granted')status=await plugin.requestPermissions();
   if(status.receive!=='granted')throw Error('permission');
   let ok,fail,timer;
   try{
     const promise=new Promise((resolve,reject)=>{ok=resolve;fail=reject});
     const h1=await plugin.addListener('registration',v=>ok(v.value));
     let h2;
     try{
       h2=await plugin.addListener('registrationError',()=>fail(Error('push')));
       timer=setTimeout(()=>fail(Error('timeout')),16000);
       plugin.register().catch(fail);
       return {kind:'android',token:await promise};
     }finally{clearTimeout(timer);await h1.remove();await h2?.remove()}
   }catch(e){throw e}
 }
 async function webDevice(){
   if(iphone&&!standalone())throw Error('install');
   if(!('Notification' in window)||!navigator.serviceWorker||!window.PushManager)throw Error('unsupported');
   if(await Notification.requestPermission()!=='granted')throw Error('permission');
   const reg=await navigator.serviceWorker.register('/sw.js',{scope:'/'});
   await Promise.race([navigator.serviceWorker.ready,new Promise((_,no)=>setTimeout(()=>no(Error('timeout')),15000))]);
   const sub=await reg.pushManager.getSubscription()||await reg.pushManager.subscribe({userVisibleOnly:true,applicationServerKey:key()});
   const {endpoint,keys}=sub.toJSON();return {kind:'web',endpoint,p256dh:keys.p256dh,auth:keys.auth};
 }
 async function request(action){
   const ticket=code();
   if(!/^[a-f0-9]{24}$/.test(ticket)){result.textContent='Pega el código de tu solicitud de acceso.';field.focus();return}
   send.disabled=check.disabled=true;result.textContent='Comprobando…';
   try{
     const device=action==='bind'?await (plugin?nativeDevice():webDevice()):undefined;
     const res=await fetch(api,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({action,ticket,device}),credentials:'omit',redirect:'error',signal:AbortSignal.timeout(15000)});
     const data=await res.json();
     if(!res.ok||!msgs[data.code])throw Error('network');
     result.textContent=msgs[data.code];
     if(['approved','rejected','bound'].includes(data.code))field.value='';
   }catch(err){result.textContent=({install:'En Safari, comparte esta página y toca Agregar a inicio. Abre el icono de KAMAY y pega allí el código.',permission:'Permite las notificaciones en Ajustes. También puedes consultar el estado.',unsupported:'Este dispositivo no admite avisos. Puedes consultar el estado.'})[err.message]||'No se pudo completar. Comprueba la conexión y vuelve a intentarlo.'}
   finally{send.disabled=check.disabled=false}
 }
 send.onclick=()=>request('bind');check.onclick=()=>request('status');
 if(iphone&&!standalone())result.textContent='En iPhone agrega el panel a Inicio desde Safari y abre la app desde su icono para recibir avisos.';
 box.addEventListener('toggle',()=>{if(!box.open)field.value=''});
 if(plugin)plugin.addListener('pushNotificationReceived',msg=>{
   if(msg.data?.kind==='approved'&&$('loginForm')?.offsetParent){box.open=true;result.textContent=msgs.approved}
 });
})();