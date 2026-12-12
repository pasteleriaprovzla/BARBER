# Video 2 — KAMAY vertical (1080×1920)

Video de motion graphics sincronizado al audio de `video2.mpeg` (narración de 64,2 s).
Pensado para TikTok / Reels / Shorts: 9:16, subtítulos quemados, texto dentro de la zona
segura de la plataforma y ritmo de corte cada 2–4 s.

## Ver sin renderizar

```powershell
cd video2
npx hyperframes@0.10.38 preview
```

O con el servidor ya levantado: http://127.0.0.1:3002/#project/video2

## Renderizar (sin cargar tu PC)

```powershell
video2\render-video2.bat                 # sube los cambios y renderiza (looks = CRF 16, 60 fps)
video2\render-video2.bat high 30         # versión más liviana (archivo y tiempo de render menores)
video2\render-video2.bat --dry-run       # muestra qué haría, sin tocar nada
```

Hace commit de `video2/` + `.github/workflows/render-video2.yml`, lo sube a GitHub y el
workflow `Render Kamay Video 2 (vertical)` renderiza en la nube y deja el MP4 descargado en
`video2\renders\`. También se puede lanzar a mano desde la pestaña **Actions** del repo.

Detalles del `.bat`:

- Verifica antes de tocar nada: `git`, `gh` con sesión iniciada, repo, `descargar-video.ps1`,
  `video2\index.html`, la narración y el workflow.
- Calidades válidas: `looks` (defecto, **CRF 16 = la más alta**), `delivery` (= `high`, más liviana),
  `draft` (pruebas). FPS: `60` (defecto) o `30`. Cualquier valor fuera de esa lista se rechaza con
  un mensaje claro.
- El render por defecto es el de máxima calidad: **1080×1920, 60 fps, CRF 16**. Tarda alrededor del
  doble que a 30 fps (~18-20 min en GitHub Actions) y el MP4 pesa más (~27 MB a 30 fps → ~80-100 MB
  a 60 fps). El timeout del workflow está en 60 min para que entre con margen.
- Con calidad/fps personalizados el commit lleva `[skip ci]` y el render se lanza a mano, para
  que el push no dispare un segundo render duplicado.
- Si no hay cambios y nada que renderizar, avisa y sale con código 0 (no falla).
- Si el push falla porque el remoto tiene cambios, hace `pull --rebase --autostash` y reintenta.

El CLI está pineado en `hyperframes@0.10.38` (package.json y workflow) para que el render sea
reproducible.

## Estructura

| Archivo | Escena | Entra en | Duración |
| --- | --- | --- | --- |
| `compositions/scene-01-hook.html` | Gancho: «¿aún recibes reservas por WhatsApp?» | 0,00 | 3,90 |
| `compositions/scene-02-flujo.html` | El flujo de siempre vs. más rápido | 3,90 | 6,50 |
| `compositions/scene-03-agenda.html` | No es tu culpa: la agenda pegada al celular | 10,40 | 6,00 |
| `compositions/scene-04-costo.html` | El costo: horas, cupos y energía | 16,40 | 7,50 |
| `compositions/scene-05-link.html` | Un solo link → estado de WhatsApp + QR para la puerta | 23,90 | 5,40 |
| `compositions/scene-06-reservas.html` | Los clientes reservan solos | 29,30 | 7,60 |
| `compositions/scene-07-kamay.html` | Eso es KAMAY (revelado de marca) | 36,90 | 5,30 |
| `compositions/scene-08-control.html` | Compartes / eligen / recuperas el control | 42,20 | 5,70 |
| `compositions/scene-09-gratis.html` | Prueba gratis por tiempo limitado | 47,90 | 3,40 |
| `compositions/scene-10-cta.html` | Descarga, activa tu link | 51,30 | 4,60 |
| `compositions/scene-11-naciste.html` | «Naciste para hacer cortes que hablen por ti» | 55,90 | 5,20 |
| `compositions/scene-12-outro.html` | Cierre de marca + CTA «comenta acceso» | 61,10 | 3,11 |
| `compositions/transitions.html` | Barridos dorados en cada corte | — | — |
| `compositions/captions.html` | 41 subtítulos con los timings reales | — | — |

Audio: `assets/audio/narracion.mp3` (normalizada a −16 LUFS), `music-bed-64.mp3` (colchón al
13 %) y efectos puntuales en `assets/audio/sfx-*.wav`.

## CTA de interacción (comentarios)

El cierre (escena 12) termina con una tarjeta tipo caja de comentario: **"Comenta «acceso»"**
con cursor parpadeante y botón de enviar, más la línea **"Acceso gratis por privado"**. Es el
último frame del video, así que aparece en cada loop.

Los subtítulos quemados se cortan a los 61,10 s a propósito, para que ese último frame quede
limpio (la frase final ya está escrita en pantalla).

## QR para la puerta

La escena 5 muestra los dos sitios donde va el link: el **estado de WhatsApp** (dentro de la
maqueta de móvil) y el **QR impreso para la puerta** (tarjeta tipo sticker con barrido de
escaneo). El QR es real y codifica el link de reservas:

```powershell
node tools/qr.mjs                                  # https://kamay.app/carlos
node tools/qr.mjs https://tudominio.com/tu-slug    # tu link real
```

Usa la misma API que la app (`api.qrserver.com`) y escribe `assets/img/qr-carlos.png`.
Si cambias el slug, vuelve a correrlo: el QR del video queda apuntando al link correcto.

## Imagen del estado de WhatsApp

`estado.png` (en la raíz del proyecto) es la imagen vertical que va dentro del móvil de la
escena 5. Para que el render sea rápido y el repo liviano se convierte a JPEG:

```powershell
node tools/estado.mjs
```

Genera `assets/img/estado.jpg` (760 px de ancho, ~230 KB). Si cambias `estado.png`, vuelve a
correr ese comando. `estado.png` no se sube al repositorio (está en `.gitignore`); el que se
usa en el render es el `.jpg`.

## Subtítulos

Se generan desde la transcripción con timings por palabra:

```powershell
node tools/make-captions.mjs .
```

Si cambia el audio: transcribir de nuevo con
`npx hyperframes@0.10.38 transcribe assets/audio/narracion.mp3 --model small --language es`
y volver a correr el generador.

## Estado de verificación

`npx hyperframes check` → **0 errores**. Quedan tres avisos deliberados:

1. `timeline_track_too_dense` en `captions.html`: 41 grupos en una sola pista, que es el
   formato documentado para subtítulos (una pista `captions` con todos los grupos).
2. `timeline_track_too_dense` en `transitions.html`: 11 barridos en una pista.
3. `gsap_tween_tail` de 25 ms en el rebote de una celda del calendario (`#s08-c7`);
   imperceptible a 30 fps.

## Decisiones de diseño

- **Zona segura respetada**: texto por debajo de y=840 termina antes de x=780 (la barra de
  acciones de TikTok), y todo el texto legible vive entre y=296 y y=1070 para no chocar con
  los subtítulos ni con la interfaz de la app.
- **Subtítulos centrados en x=450** (no 540) para caber en la franja segura de TikTok.
- **Primer fotograma con el gancho ya en pantalla** (es la miniatura en redes).
- Paleta de marca KAMAY: negro `#07070a`, oro `#c9a961`, crema `#f7f2e7`, con verde WhatsApp
  usado solo dentro de los mensajes.
