// Genera compositions/captions.html desde assets/audio/transcript.json
// Agrupa palabras en bloques de 2-5 palabras, cortes por pausa (>=0.28s) o fin de frase.
import fs from "node:fs";
import path from "node:path";

const project = path.resolve(process.argv[2] ?? ".");
const words = JSON.parse(fs.readFileSync(path.join(project, "assets/audio/transcript.json"), "utf8"));

const KEYWORDS = new Set([
  "whatsapp",
  "whatsapp?",
  "link",
  "enlace",
  "gratis",
  "kamai",
  "kamai,",
  "kamay",
  "kamay,",
  "kamay.",
  "reservas",
  "reservan",
  "reserva",
  "reserva.",
  "celular",
  "energía",
  "energía.",
  "tiempo",
  "tiempo.",
  "control",
  "solos",
  "cupo",
  "cupo?",
  "cupos",
  "horas",
  "solo",
  "caos.",
  "caos",
  "barberos",
  "google",
  "maps",
  "maps.",
  "reseñas",
  "reseñas,",
  "fotos",
  "agenda",
  "cita",
  "cita.",
  "horarios",
  "disponibles",
  "ocupado",
  "problema",
  "problema.",
  "minutos",
  "30",
  "barbería",
  "barbería.",
  "cliente",
  "clientes",
]);

const MAX_WORDS = 5;
const MAX_CHARS = 34;
// El cierre (scene-12) muestra el tagline final; los subtitulos terminan antes.
const CAPTION_END = 66.99;

// Correcciones sobre la transcripción automática (marca en pantalla: KAMAY).
const FIXUPS = {
  Segurambrado: "Acostumbrado",
  Kamai: "KAMAY",
  "Kamai,": "KAMAY,",
  camai: "KAMAY",
  Kamay: "KAMAY",
  "Kamay,": "KAMAY,",
  "Kamay.": "KAMAY.",
};
for (const w of words) {
  const fixed = FIXUPS[w.text];
  if (fixed) w.text = fixed;
  else if (FIXUPS[w.text.toLowerCase()]) w.text = FIXUPS[w.text.toLowerCase()];
}

const groups = [];
let cur = [];
const flush = () => {
  if (cur.length) {
    groups.push(cur);
    cur = [];
  }
};
const chars = (ws) => ws.reduce((n, w) => n + w.text.length + 1, -1);

for (let i = 0; i < words.length; i++) {
  const w = words[i];
  cur.push(w);
  const next = words[i + 1];
  const endsSentence = /[.!?]$/.test(w.text);
  const bigPause = next ? next.start - w.end >= 0.28 : true;
  if (endsSentence || bigPause || cur.length >= MAX_WORDS || chars(cur) >= MAX_CHARS) flush();
}
flush();

const esc = (s) =>
  s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

const blocks = [];
for (let i = 0; i < groups.length; i++) {
  const g = groups[i];
  const prev = groups[i - 1];
  const next = groups[i + 1];
  let start = Math.max(0.12, g[0].start - 0.08);
  if (prev) start = Math.max(start, prev[prev.length - 1].end + 0.02);
  let end = g[g.length - 1].end + 0.10;
  if (next) end = Math.min(end, next[0].start - 0.04);
  end = Math.max(end, start + 0.42);
  if (start >= CAPTION_END - 0.001) continue;

  const html = g
    .map((w) => {
      const bare = w.text.replace(/[.,;:!?¿¡]/g, "").toLowerCase();
      const inner = KEYWORDS.has(bare) || KEYWORDS.has(w.text.toLowerCase()) ? `<b>${esc(w.text)}</b>` : esc(w.text);
      return inner;
    })
    .join(" ");

  const id = `cap-${String(blocks.length + 1).padStart(2, "0")}`;
  blocks.push(
    `      <div id="${id}" class="cap clip" data-start="${start.toFixed(2)}" data-duration="${(end - start).toFixed(2)}" data-layout-allow-safe-zone>\n` +
      `        <span class="cap-txt">${html}</span>\n` +
      `      </div>`,
  );
}

const out = `<template>
  <style>
    #root {
      position: absolute;
      inset: 0;
      overflow: visible;
      font-family: "Inter", sans-serif;
      pointer-events: none;
    }
    #root .cap {
      position: absolute;
      inset: 0;
      display: flex;
      align-items: flex-end;
      justify-content: center;
      padding: 0 90px 360px 90px;
      overflow: visible;
      opacity: 0;
      z-index: 70;
    }
    #root .cap-txt {
      display: inline-block;
      max-width: 900px;
      padding: 16px 34px 20px;
      border-radius: 24px;
      background: rgba(7, 7, 10, 0.74);
      border: 1.5px solid rgba(201, 169, 97, 0.28);
      box-shadow: 0 22px 58px rgba(0, 0, 0, 0.58);
      font-size: 52px;
      line-height: 1.16;
      font-weight: 600;
      letter-spacing: -0.005em;
      text-align: center;
      color: #fbf7ef;
      text-wrap: balance;
    }
    #root .cap-txt b {
      color: #e8d49a;
      font-weight: 800;
    }
  </style>

  <div id="root" data-composition-id="captions" data-width="1080" data-height="1920">
${blocks.join("\n")}
  </div>

  <script>
    (function () {
      const tl = gsap.timeline({ paused: true });
      const caps = Array.from(document.querySelectorAll("#root .cap"));
      caps.forEach(function (cap) {
        const start = parseFloat(cap.dataset.start || "0");
        const dur = parseFloat(cap.dataset.duration || "1");
        const end = start + dur;
        const txt = cap.querySelector(".cap-txt");
        tl.fromTo(cap, { opacity: 0 }, { opacity: 1, duration: 0.13, ease: "power2.out" }, start);
        tl.fromTo(txt, { y: 16, scale: 0.985 }, { y: 0, scale: 1, duration: 0.18, ease: "power3.out" }, start);
        tl.to(cap, { opacity: 0, duration: 0.11, ease: "power2.in" }, Math.max(start + 0.13, end - 0.11));
      });
      window.__timelines = window.__timelines || {};
      window.__timelines["captions"] = tl;
    })();
  </script>
</template>
`;

const target = path.join(project, "compositions/captions.html");
fs.mkdirSync(path.dirname(target), { recursive: true });
fs.writeFileSync(target, out, "utf8");
console.log(`captions.html: ${groups.length} grupos, ${words.length} palabras`);
console.log("muestra:", groups.slice(0, 3).map((g) => g.map((w) => w.text).join(" ")).join(" | "));
console.log("ultimo:", groups.slice(-1)[0].map((w) => w.text).join(" "));
console.log("primeros tiempos:", blocks.slice(0, 3).map((b) => b.match(/data-start="([\d.]+)" data-duration="([\d.]+)"/).slice(1, 3).join("/")).join(" "));
