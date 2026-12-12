// Deterministic audio generator for the KAMAY vertical promo.
// Writes a subtle 92 BPM bed plus UI / transition sound design.
import { writeFileSync, mkdirSync } from "node:fs";
import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = dirname(fileURLToPath(import.meta.url));
const OUT = join(__dirname, "..", "assets", "audio");
mkdirSync(OUT, { recursive: true });

const SR = 44100;
const DUR = 42.2;

function mulberry32(a) {
  return function () {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const clamp = (v, a = -1, b = 1) => Math.max(a, Math.min(b, v));
const hann = (t, d) => (t < 0 || t > d ? 0 : 0.5 - 0.5 * Math.cos((2 * Math.PI * t) / d));
const env = (t, attack, decay) => (t < 0 ? 0 : Math.min(1, t / attack) * Math.exp(-t / decay));
const note = (semi) => 440 * Math.pow(2, semi / 12);

function makeBuffer(seconds, channels = 2) {
  return {
    seconds,
    channels,
    data: Array.from({ length: channels }, () => new Float64Array(Math.ceil(seconds * SR))),
  };
}

function add(buf, ch, time, sample) {
  const i = Math.round(time * SR);
  if (i < 0 || i >= buf.data[ch].length) return;
  buf.data[ch][i] += sample;
}

function lowpassNoise(seed) {
  const rnd = mulberry32(seed);
  let prev = 0;
  return (cut = 0.15) => {
    const white = rnd() * 2 - 1;
    prev += cut * (white - prev);
    return prev;
  };
}

function writeWav(path, buf) {
  const { data, channels } = buf;
  const frames = data[0].length;
  const bytesPerSample = 2;
  const blockAlign = channels * bytesPerSample;
  const buffer = Buffer.alloc(44 + frames * blockAlign);
  buffer.write("RIFF", 0);
  buffer.writeUInt32LE(36 + frames * blockAlign, 4);
  buffer.write("WAVE", 8);
  buffer.write("fmt ", 12);
  buffer.writeUInt32LE(16, 16);
  buffer.writeUInt16LE(1, 20);
  buffer.writeUInt16LE(channels, 22);
  buffer.writeUInt32LE(SR, 24);
  buffer.writeUInt32LE(SR * blockAlign, 28);
  buffer.writeUInt16LE(blockAlign, 32);
  buffer.writeUInt16LE(16, 34);
  buffer.write("data", 36);
  buffer.writeUInt32LE(frames * blockAlign, 40);
  let off = 44;
  for (let i = 0; i < frames; i++) {
    for (let c = 0; c < channels; c++) {
      let v = Math.tanh((data[c][i] || 0) * 1.1);
      v = clamp(v);
      buffer.writeInt16LE(Math.round(v * 32767), off);
      off += 2;
    }
  }
  writeFileSync(path, buffer);
}

/* ---------------- MUSIC BED ---------------- */
const bpm = 92;
const beat = 60 / bpm;
const bar = beat * 4;
const music = makeBuffer(DUR, 2);
const rnd = mulberry32(20261211);

const chords = [
  { root: 9, notes: [9, 12, 16, 19] }, // Am
  { root: 5, notes: [5, 9, 12, 16] }, // F
  { root: 0, notes: [0, 4, 7, 12] }, // C
  { root: 7, notes: [7, 11, 14, 19] }, // G
];

function addKick(t, gain = 1) {
  const d = 0.42;
  for (let i = 0; i < d * SR; i++) {
    const x = i / SR;
    const f = 128 * Math.exp(-x * 28) + 46;
    const a = Math.exp(-x * 9.5) * 0.95 + Math.exp(-x * 55) * 0.2;
    const v = Math.sin(2 * Math.PI * f * x) * a * gain;
    add(music, 0, t + x, v);
    add(music, 1, t + x, v);
  }
}

function addSnare(t, gain = 1) {
  const noise = lowpassNoise(900 + Math.floor(t * 100));
  const d = 0.24;
  for (let i = 0; i < d * SR; i++) {
    const x = i / SR;
    const n = noise(0.55) * env(x, 0.002, 0.075);
    const body = Math.sin(2 * Math.PI * 186 * x) * env(x, 0.001, 0.05) * 0.5;
    const v = (n * 0.65 + body) * gain;
    add(music, 0, t + x, v * 0.92);
    add(music, 1, t + x, v);
  }
}

function addHat(t, gain = 1, open = false) {
  const noise = lowpassNoise(1300 + Math.floor(t * 37));
  const d = open ? 0.16 : 0.055;
  for (let i = 0; i < d * SR; i++) {
    const x = i / SR;
    const n = noise(0.92);
    const v = n * env(x, 0.001, open ? 0.05 : 0.014) * 0.22 * gain;
    add(music, 0, t + x, v);
    add(music, 1, t + x, v * 0.8);
  }
}

function addBass(t, semi, d = 0.5, gain = 1) {
  const f = note(semi - 24);
  for (let i = 0; i < d * SR; i++) {
    const x = i / SR;
    const a = env(x, 0.012, d * 0.55) * Math.min(1, (d - x) / 0.04);
    const v = (Math.sin(2 * Math.PI * f * x) * 0.8 + Math.sin(2 * Math.PI * f * 2 * x) * 0.14) * a * gain;
    add(music, 0, t + x, v);
    add(music, 1, t + x, v);
  }
}

function addPad(t, notes, d, gain = 1) {
  for (let n = 0; n < notes.length; n++) {
    const f = note(notes[n]);
    for (let c = 0; c < 2; c++) {
      const detune = c === 0 ? -0.0016 : 0.0019;
      for (let i = 0; i < d * SR; i++) {
        const x = i / SR;
        const a = Math.min(1, x / 0.22) * Math.min(1, (d - x) / 0.35) * 0.032 * gain;
        const ff = f * (1 + detune);
        const v =
          (Math.sin(2 * Math.PI * ff * x) * 0.6 +
            Math.sin(2 * Math.PI * ff * 2.003 * x) * 0.16 +
            Math.sin(2 * Math.PI * ff * 0.5 * x) * 0.2) *
          a;
        add(music, c, t + x, v);
      }
    }
  }
}

// 16 bars, Am F C G x 4
for (let b = 0; b < 16; b++) {
  const t0 = b * bar;
  const ch = chords[b % 4];

  addPad(t0, ch.notes, bar + 0.25, 1);

  // drums: laid-back pocket
  addKick(t0, 1);
  addKick(t0 + beat * 2.5, 0.85);
  if (b % 4 === 3) addKick(t0 + beat * 3.25, 0.55);
  addSnare(t0 + beat, 0.75);
  addSnare(t0 + beat * 3, 0.8);
  for (let h = 0; h < 8; h++) addHat(t0 + beat * 0.5 * h, h % 2 === 0 ? 0.75 : 0.45, h === 7);

  // bass: root, fifth-ish movement
  addBass(t0, ch.root, beat * 1.2, 0.85);
  addBass(t0 + beat * 1.75, ch.root + 7, beat * 0.55, 0.55);
  addBass(t0 + beat * 2.5, ch.root, beat * 0.8, 0.75);
  if (b % 2 === 1) addBass(t0 + beat * 3.25, ch.root + 12, beat * 0.45, 0.35);

  // sparse pluck answering the groove
  if (b % 2 === 0) {
    const p = note(ch.notes[2] + 12);
    const pt = t0 + beat * 3.5;
    for (let i = 0; i < 0.4 * SR; i++) {
      const x = i / SR;
      const v = Math.sin(2 * Math.PI * p * x) * Math.exp(-x * 18) * 0.055;
      add(music, 0, pt + x, v);
      add(music, 1, pt + x, v * 0.85);
    }
  }
}

// vinyl air at the very bottom
const air = lowpassNoise(777);
for (let i = 0; i < DUR * SR; i++) {
  const x = i / SR;
  const v = air(0.04) * 0.006 * (0.8 + 0.2 * Math.sin(2 * Math.PI * 0.11 * x));
  music.data[0][i] += v;
  music.data[1][i] += v * 0.9;
}

// global fade-in/out
for (let c = 0; c < 2; c++) {
  const d = music.data[c];
  for (let i = 0; i < d.length; i++) {
    const t = i / SR;
    const f = Math.min(1, t / 0.9) * Math.min(1, Math.max(0, (DUR - t) / 1.6));
    d[i] *= f * 0.7;
  }
}

writeWav(join(OUT, "music-bed.wav"), music);

/* ---------------- SOUND EFFECTS ---------------- */
function sfx(seconds) {
  return makeBuffer(seconds, 1);
}

function saveSfx(name, buf, gain = 1) {
  for (let i = 0; i < buf.data[0].length; i++) buf.data[0][i] *= gain;
  writeWav(join(OUT, name), buf);
}

// whoosh: filtered noise sweep
{
  const b = sfx(0.62);
  const r1 = lowpassNoise(11);
  const r2 = lowpassNoise(22);
  for (let i = 0; i < b.data[0].length; i++) {
    const t = i / SR;
    const p = t / 0.62;
    const cut = 0.03 + 0.72 * Math.sin(Math.PI * Math.min(1, p * 1.1));
    const n = r1(cut) * 0.9 + r2(cut * 0.7) * 0.4;
    const a = Math.sin(Math.PI * p) ** 1.6;
    const low = Math.sin(2 * Math.PI * (90 - 45 * p) * t) * Math.exp(-t * 7) * 0.32;
    b.data[0][i] = n * a * 0.55 + low * a;
  }
  saveSfx("sfx-whoosh.wav", b, 0.85);
}

// swish: shorter, brighter
{
  const b = sfx(0.34);
  const r = lowpassNoise(33);
  for (let i = 0; i < b.data[0].length; i++) {
    const t = i / SR;
    const p = t / 0.34;
    const n = r(0.08 + 0.7 * Math.sin(Math.PI * p));
    b.data[0][i] = n * Math.sin(Math.PI * p) ** 2 * 0.5;
  }
  saveSfx("sfx-swish.wav", b, 0.7);
}

// ui click
{
  const b = sfx(0.085);
  const r = lowpassNoise(44);
  for (let i = 0; i < b.data[0].length; i++) {
    const t = i / SR;
    const tick = r(0.85) * Math.exp(-t * 260) * 0.55;
    const ping = Math.sin(2 * Math.PI * 1450 * t) * Math.exp(-t * 90) * 0.18;
    b.data[0][i] = tick + ping;
  }
  saveSfx("sfx-click.wav", b, 0.75);
}

// pop for cards
{
  const b = sfx(0.16);
  for (let i = 0; i < b.data[0].length; i++) {
    const t = i / SR;
    const f = 420 + 950 * t;
    const v = Math.sin(2 * Math.PI * f * t) * Math.exp(-t * 26) * 0.45;
    const click = Math.sin(2 * Math.PI * 2600 * t) * Math.exp(-t * 160) * 0.12;
    b.data[0][i] = v + click;
  }
  saveSfx("sfx-pop.wav", b, 0.8);
}

// riser
{
  const b = sfx(1.55);
  const r = lowpassNoise(55);
  for (let i = 0; i < b.data[0].length; i++) {
    const t = i / SR;
    const p = t / 1.55;
    const n = r(0.02 + 0.6 * p * p);
    const sine = Math.sin(2 * Math.PI * (110 * Math.pow(2, p * 2.6)) * t);
    const a = Math.pow(p, 1.8);
    b.data[0][i] = (n * 0.65 + sine * 0.16) * a * 0.65;
  }
  saveSfx("sfx-riser.wav", b, 0.85);
}

// impact
{
  const b = sfx(1.35);
  const r = lowpassNoise(66);
  for (let i = 0; i < b.data[0].length; i++) {
    const t = i / SR;
    const f = 68 * Math.exp(-t * 7) + 32;
    const sub = Math.sin(2 * Math.PI * f * t) * Math.exp(-t * 3.1) * 0.8;
    const hit = r(0.22) * Math.exp(-t * 20) * 0.38;
    const tail = Math.sin(2 * Math.PI * 41 * t) * Math.exp(-t * 1.8) * 0.18;
    b.data[0][i] = sub + hit + tail;
  }
  saveSfx("sfx-impact.wav", b, 0.95);
}

// notification: two soft bell notes
{
  const b = sfx(1.15);
  const notes = [
    { t: 0.0, f: 1318.5, g: 0.34 },
    { t: 0.13, f: 1760, g: 0.28 },
  ];
  for (const n of notes) {
    for (let i = 0; i < (1.0 - n.t) * SR; i++) {
      const x = i / SR;
      const v =
        (Math.sin(2 * Math.PI * n.f * x) * 0.7 + Math.sin(2 * Math.PI * n.f * 2 * x) * 0.18) *
        Math.exp(-x * 4.2) *
        n.g;
      add(b, 0, n.t + x, v);
    }
  }
  saveSfx("sfx-notify.wav", b, 0.8);
}

// tick for chart bars
{
  const b = sfx(0.06);
  for (let i = 0; i < b.data[0].length; i++) {
    const t = i / SR;
    b.data[0][i] = Math.sin(2 * Math.PI * 1900 * t) * Math.exp(-t * 150) * 0.35;
  }
  saveSfx("sfx-tick.wav", b, 0.7);
}

console.log("audio written to", OUT);
