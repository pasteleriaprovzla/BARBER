// Regenera assets/img/estado.jpg desde el estado.png de la raiz del proyecto.
// Uso: node tools/estado.mjs
import { execFileSync } from "node:child_process";
import fs from "node:fs";

const src = "estado.png";
const out = "assets/img/estado.jpg";
if (!fs.existsSync(src)) {
  console.error("No existe " + src + " en " + process.cwd());
  process.exit(1);
}
execFileSync("ffmpeg", ["-hide_banner", "-loglevel", "error", "-y", "-i", src, "-vf", "scale=760:-1", "-q:v", "3", out], {
  stdio: "inherit",
});
const kb = Math.round(fs.statSync(out).size / 1024);
console.log("listo: " + out + " (" + kb + " KB) desde " + src);
