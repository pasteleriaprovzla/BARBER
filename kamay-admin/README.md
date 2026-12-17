# KAMAY Admin

Aplicación Android independiente para crear propietarios de barberías. Paquete `com.kamay.admin`, Android 8 o posterior. Usa Internet y solicita permiso de cámara solo al escanear. El usuario final sigue entrando en KAMAY con su correo y contraseña.

## Operación

- Abre «QR KAMAY Admin» en el escritorio de la PC y toca «Escanear QR» en el panel. También puedes escribir la clave de administración de 26 caracteres. Las imágenes de cámara se procesan en el teléfono. Solo la clave se envía por HTTPS al servidor para comprobar el acceso.
- Para guardar el acceso, marca «Guardar con el bloqueo del teléfono» antes de escanear. Quien pueda desbloquear ese teléfono podría abrir el panel.
- La ventana del QR se cierra a los 90 segundos. El código contiene la clave de administración y sigue siendo válido hasta su rotación. No hagas capturas ni compartas el QR.
- Verifica la dirección con el barbero. Su correo quedará confirmado administrativamente. La aplicación no comprueba que la bandeja de entrada le pertenezca.
- Crea una contraseña única, de 10 caracteres como mínimo y hasta 72 bytes. Los correos repetidos se rechazan sin modificar la cuenta anterior.
- La app se bloquea al pasar a segundo plano o tras tres minutos de inactividad. Si pierdes un dispositivo debes rotar el verificador del servidor.

## Servidor

`database/provision.sql` instala una sola vez las reglas de alta. Las activa el campo privado `app_metadata.kamay_source` con valor `admin_v1`, tanto al insertar como al recibir la marca por primera vez. Crea una barbería nueva, su propietario y una suscripción de siete días en la misma transacción de Auth. No modifica cuentas anteriores.

La función `supabase/functions/kamay-admin` valida un secreto aleatorio independiente mediante el resumen SHA-256 hexadecimal de la clave normalizada, guardado como `KAMAY_ADMIN_SHA256`. La clave original debe guardarse fuera del proyecto. Para rotarla, genera una nueva con un generador criptográfico de 26 caracteres en el alfabeto A-Z y 2-9 y sustituye únicamente el resumen del servidor. Mantén las claves de servicio de Supabase únicamente allí.

La función emplea su propia autenticación en cada solicitud. Solo esta función se despliega sin la verificación de JWT heredados del gateway. El método `check` no crea usuarios. El método `create` permite solo correo y contraseña. Ejecuta `node --test supabase/functions/kamay-admin/test.mjs` para probar las rutas sin conectarte a producción.

## Lector y generador de QR

El acceso del escritorio utiliza el archivo privado de Windows `%USERPROFILE%\.kamay\admin\acceso.dpapi` de la cuenta que lo creó y el entorno Java de Android Studio. La clave entra por la entrada estándar. Nunca se guarda una imagen del código. Para reinstalar el visor, compila `src/AccessCode.java` y `pc/DesktopQr.java` con la biblioteca ZXing Core y coloca las clases compiladas con su estructura de paquetes y `zxing.jar` en `%USERPROFILE%\.kamay\admin\qr`. El comando de `pc` se copia al escritorio. La versión de ZXing y su SHA-256 se fijan en `build.sh`. La prueba `--sample` solo utiliza datos de ejemplo.

## Compilación

El flujo de GitHub Actions de la rama `codex/kamay-admin` genera un APK sin firmar. Para distribuir, firma localmente con la clave de KAMAY Admin y comprueba el APK con `apksigner verify`. Para actualizar la instalación usa la misma firma y aumenta el código de versión. No se requiere la clave de publicación de KAMAY.
