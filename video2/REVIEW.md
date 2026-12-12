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
video2\render-video2.bat                 # sube los cambios y renderiza (high, 30 fps)
video2\render-video2.bat delivery 60     # elige calidad y fps
video2\render-video2.bat --dry-run       # muestra qué haría, sin tocar nada
```

Hace commit de `video2/` + `.github/workflows/render-video2.yml`, lo sube a GitHub y el
workflow `Render Kamay Video 2 (vertical)` renderiza en la nube y deja el MP4 descargado en
`video2\renders\`. También se puede lanzar a mano desde la pestaña **Actions** del repo.

Detalles del `.bat`:

- Verifica antes de tocar nada: `git`, `gh` con sesión iniciada, repo, `descargar-video.ps1`,
  `video2\index.html`, la narración y el workflow.
- Calidades válidas: `high` (defecto), `delivery`, `looks`, `draft`. FPS: `30` (defecto) o `60`.
  Cualquier valor fuera de esa lista se rechaza con un mensaje claro.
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
| `compositions/scene-05-link.html` | Un solo link en el estado de WhatsApp | 23,90 | 5,40 |
| `compositions/scene-06-reservas.html` | Los clientes reservan solos | 29,30 | 7,60 |
| `compositions/scene-07-kamay.html` | Eso es KAMAY (revelado de marca) | 36,90 | 5,30 |
| `compositions/scene-08-control.html` | Compartes / eligen / recuperas el control | 42,20 | 5,70 |
| `compositions/scene-09-gratis.html` | Prueba gratis por tiempo limitado | 47,90 | 3,40 |
| `compositions/scene-10-cta.html` | Descarga, activa tu link | 51,30 | 4,60 |
| `compositions/scene-11-naciste.html` | «Naciste para hacer cortes que hablen por ti» | 55,90 | 5,20 |
| `compositions/scene-12-outro.html` | Cierre de marca | 61,10 | 3,11 |
| `compositions/transitions.html` | Barridos dorados en cada corte | — | — |
| `compositions/captions.html` | 41 subtítulos con los timings reales | — | — |

Audio: `assets/audio/narracion.mp3` (normalizada a −16 LUFS), `music-bed-64.mp3` (colchón al
13 %) y efectos puntuales en `assets/audio/sfx-*.wav`.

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
