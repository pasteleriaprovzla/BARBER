// Genera el QR del video (el mismo que imprime la app para la puerta).
// Uso: node tools/qr.mjs                       -> https://kamay.app/carlos
//      node tools/qr.mjs https://midominio/slug
import fs from "node:fs";
import path from "node:path";

const url = process.argv[2] || "https://kamay.app/carlos";
const out = path.resolve("assets/img/qr-carlos.png");
const api = `https://api.qrserver.com/v1/create-qr-code/?size=700x700&margin=0&data=${encodeURIComponent(url)}`;

const res = await fetch(api);
if (!res.ok) {
  console.error("No se pudo generar el QR (HTTP " + res.status + ")");
  process.exit(1);
}
const buf = Buffer.from(await res.arrayBuffer());
fs.mkdirSync(path.dirname(out), { recursive: true });
fs.writeFileSync(out, buf);
console.log(`QR de ${url} -> ${path.relative(process.cwd(), out)} (${Math.round(buf.length / 1024)} KB)`);
