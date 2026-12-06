import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';

const DEFAULT_PUBLIC_VAPID =
  'BG6AVQtflRY3tbpdf03EkLRnKDUoVoOUD5KyYTmtXaL0mzY0y0cl4Cg6hHv_KUiZ6zAnc3PdnzHSKmesA1LkNo0';
const DEFAULT_BOOKING_BASE_URL = 'https://kamay.barberz.workers.dev';

const corsHeaders = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, GET, OPTIONS',
};

function b64UrlToBytes(b64url: string): Uint8Array {
  const pad = b64url.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((b64url.length + 3) % 4);
  const bin = atob(pad);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function bytesToB64Url(bytes: Uint8Array): string {
  let bin = '';
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function concatBytes(...arrays: Uint8Array[]): Uint8Array {
  const total = arrays.reduce((s, a) => s + a.length, 0);
  const out = new Uint8Array(total);
  let offset = 0;
  for (const a of arrays) {
    out.set(a, offset);
    offset += a.length;
  }
  return out;
}

async function hmacSha256(key: Uint8Array, data: Uint8Array): Promise<Uint8Array> {
  const cryptoKey = await crypto.subtle.importKey(
    'raw',
    key,
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sig = await crypto.subtle.sign('HMAC', cryptoKey, data);
  return new Uint8Array(sig);
}

function resolveVapidKeys(): { publicKey: string; privateKey: string; subject: string } {
  const rawSecret = (Deno.env.get('VAPID-KEY-SECRETS') || Deno.env.get('VAPID_PRIVATE_KEY') || '').trim();
  let publicKey = (Deno.env.get('VAPID_PUBLIC_KEY') || DEFAULT_PUBLIC_VAPID).trim();
  let privateKey = rawSecret;
  let subject = (Deno.env.get('VAPID_SUBJECT') || 'mailto:soporte@kamay.app').trim();

  if (rawSecret.startsWith('{')) {
    try {
      const parsed = JSON.parse(rawSecret);
      privateKey = String(parsed.privateKey || parsed.private_key || '').trim();
      if (parsed.publicKey || parsed.public_key) {
        publicKey = String(parsed.publicKey || parsed.public_key).trim();
      }
      if (parsed.subject) subject = String(parsed.subject).trim();
    } catch {
      // Usar rawSecret literal
    }
  }
  return { publicKey, privateKey, subject };
}

async function createVapidJwt(
  audience: string,
  subject: string,
  publicKeyB64Url: string,
  privateKeyB64Url: string
): Promise<string> {
  const pubBytes = b64UrlToBytes(publicKeyB64Url);
  if (pubBytes.length !== 65 || pubBytes[0] !== 0x04) {
    throw new Error('VAPID public key inválida');
  }
  const x = bytesToB64Url(pubBytes.slice(1, 33));
  const y = bytesToB64Url(pubBytes.slice(33, 65));

  const jwk: JsonWebKey = {
    kty: 'EC',
    crv: 'P-256',
    d: privateKeyB64Url,
    x,
    y,
  };
  const signingKey = await crypto.subtle.importKey(
    'jwk',
    jwk,
    { name: 'ECDSA', namedCurve: 'P-256' },
    false,
    ['sign']
  );

  const te = new TextEncoder();
  const header = bytesToB64Url(te.encode(JSON.stringify({ typ: 'JWT', alg: 'ES256' })));
  const exp = Math.floor(Date.now() / 1000) + 12 * 3600;
  const payload = bytesToB64Url(te.encode(JSON.stringify({ aud: audience, exp, sub: subject })));
  const unsigned = `${header}.${payload}`;
  const sig = new Uint8Array(
    await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, signingKey, te.encode(unsigned))
  );
  return `${unsigned}.${bytesToB64Url(sig)}`;
}

async function encryptWebPushPayload(
  p256dhB64Url: string,
  authB64Url: string,
  payloadJson: string
): Promise<Uint8Array> {
  const te = new TextEncoder();
  const uaPublic = b64UrlToBytes(p256dhB64Url);
  const authSecret = b64UrlToBytes(authB64Url);

  const uaPubKey = await crypto.subtle.importKey(
    'raw',
    uaPublic,
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    []
  );
  const asKeyPair = await crypto.subtle.generateKey(
    { name: 'ECDH', namedCurve: 'P-256' },
    true,
    ['deriveBits']
  );
  const asPublic = new Uint8Array(await crypto.subtle.exportKey('raw', asKeyPair.publicKey));
  const ecdhSecret = new Uint8Array(
    await crypto.subtle.deriveBits({ name: 'ECDH', public: uaPubKey }, asKeyPair.privateKey, 256)
  );

  const prkKey = await hmacSha256(authSecret, ecdhSecret);
  const keyInfo = concatBytes(te.encode('WebPush: info\0'), uaPublic, asPublic, new Uint8Array([1]));
  const ikm = await hmacSha256(prkKey, keyInfo);

  const salt = crypto.getRandomValues(new Uint8Array(16));
  const prk = await hmacSha256(salt, ikm);

  const cekFull = await hmacSha256(prk, concatBytes(te.encode('Content-Encoding: aes128gcm\0'), new Uint8Array([1])));
  const cek = cekFull.slice(0, 16);

  const nonceFull = await hmacSha256(prk, concatBytes(te.encode('Content-Encoding: nonce\0'), new Uint8Array([1])));
  const nonce = nonceFull.slice(0, 12);

  const aesKey = await crypto.subtle.importKey('raw', cek, { name: 'AES-GCM' }, false, ['encrypt']);
  const paddedPlaintext = concatBytes(te.encode(payloadJson), new Uint8Array([2]));
  const ciphertext = new Uint8Array(
    await crypto.subtle.encrypt({ name: 'AES-GCM', iv: nonce }, aesKey, paddedPlaintext)
  );

  const header = new Uint8Array(16 + 4 + 1 + asPublic.length);
  header.set(salt, 0);
  new DataView(header.buffer).setUint32(16, 4096, false);
  header[20] = asPublic.length;
  header.set(asPublic, 21);

  return concatBytes(header, ciphertext);
}

async function sendWebPush(
  sub: { endpoint: string; p256dh: string; auth: string },
  payload: Record<string, unknown>,
  vapid: { publicKey: string; privateKey: string; subject: string }
): Promise<{ ok: boolean; status: number; expired?: boolean; error?: string }> {
  const endpointUrl = new URL(sub.endpoint);
  const jwt = await createVapidJwt(
    endpointUrl.origin,
    vapid.subject,
    vapid.publicKey,
    vapid.privateKey
  );
  const body = await encryptWebPushPayload(sub.p256dh, sub.auth, JSON.stringify(payload));

  const res = await fetch(sub.endpoint, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/octet-stream',
      'Content-Encoding': 'aes128gcm',
      TTL: '3600',
      Urgency: 'high',
      Authorization: `vapid t=${jwt}, k=${vapid.publicKey}`,
    },
    body,
  });

  if (res.status === 404 || res.status === 410) {
    return { ok: false, status: res.status, expired: true, error: 'Subscription expired' };
  }
  if (!res.ok) {
    const txt = await res.text().catch(() => '');
    return { ok: false, status: res.status, error: txt || `HTTP ${res.status}` };
  }
  return { ok: true, status: res.status };
}

function cleanDigits(s: string | null | undefined): string {
  return String(s || '').replace(/\D/g, '');
}

function encodeClientToken(digits: string): string {
  return btoa(digits).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function getShopLocalNow(timezone: string): { date: string; minutesNow: number; epochMs: number } {
  const tz = timezone || 'America/La_Paz';
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: tz,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date());
  const map: Record<string, string> = {};
  for (const p of parts) map[p.type] = p.value;
  const date = `${map.year}-${map.month}-${map.day}`;
  const hh = Number(map.hour || 0);
  const mm = Number(map.minute || 0);
  const epochMs = Date.UTC(Number(map.year), Number(map.month) - 1, Number(map.day), hh, mm, 0);
  return { date, minutesNow: hh * 60 + mm, epochMs };
}

function appointmentEpochMs(dateStr: string, timeStr: string): number {
  const [y, m, d] = dateStr.split('-').map(Number);
  const [hh, mm] = String(timeStr || '00:00').slice(0, 5).split(':').map(Number);
  return Date.UTC(y, m - 1, d, hh || 0, mm || 0, 0);
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') {
    return new Response('ok', { headers: corsHeaders });
  }

  try {
    const supabaseUrl = Deno.env.get('SUPABASE_URL')!;
    const serviceRoleKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
    const sb = createClient(supabaseUrl, serviceRoleKey);
    const vapid = resolveVapidKeys();

    if (!vapid.privateKey) {
      return new Response(
        JSON.stringify({ error: 'Falta el secret VAPID-KEY-SECRETS en Supabase Secrets' }),
        { status: 500, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    const baseBookingUrl = (Deno.env.get('PUBLIC_BOOKING_BASE_URL') || DEFAULT_BOOKING_BASE_URL).replace(/\/+$/, '');
    let reqBody: Record<string, unknown> = {};
    if (req.method === 'POST') {
      reqBody = await req.json().catch(() => ({}));
    }

    // Modo prueba manual opcional: { testSubscriptionEndpoint?, clientDigits?, barbershopId?, appointmentId? }
    const manualMode = String(reqBody.mode || '');
    const manualAppointmentId = reqBody.appointmentId ? String(reqBody.appointmentId) : '';

    const todayUtc = new Date();
    const minDate = new Date(todayUtc.getTime() - 24 * 3600 * 1000).toISOString().slice(0, 10);
    const maxDate = new Date(todayUtc.getTime() + 3 * 24 * 3600 * 1000).toISOString().slice(0, 10);

    let apptQuery = sb
      .from('appointments')
      .select('id, barbershop_id, client_id, client_name, client_phone, service_id, appointment_date, appointment_time, status, reminder_24h_sent_at, reminder_1h_sent_at')
      .in('status', ['pending', 'confirmed']);

    if (manualAppointmentId) {
      apptQuery = apptQuery.eq('id', manualAppointmentId);
    } else {
      apptQuery = apptQuery.gte('appointment_date', minDate).lte('appointment_date', maxDate);
    }

    const { data: appts, error: apptErr } = await apptQuery;
    if (apptErr) throw apptErr;

    if (!appts?.length) {
      return new Response(JSON.stringify({ ok: true, checked: 0, sent: 0 }), {
        headers: { ...corsHeaders, 'Content-Type': 'application/json' },
      });
    }

    const shopIds = [...new Set(appts.map((a) => a.barbershop_id).filter(Boolean))];
    const serviceIds = [...new Set(appts.map((a) => a.service_id).filter(Boolean))];

    const [{ data: shops }, { data: services }, { data: subs }] = await Promise.all([
      sb
        .from('barbershops')
        .select('id, name, logo_url, timezone, public_slug, notification_settings')
        .in('id', shopIds),
      serviceIds.length
        ? sb.from('services').select('id, name').in('id', serviceIds)
        : Promise.resolve({ data: [] }),
      sb
        .from('client_push_subscriptions')
        .select('id, barbershop_id, client_id, client_digits, endpoint, p256dh, auth')
        .eq('active', true)
        .in('barbershop_id', shopIds),
    ]);

    const shopMap = new Map((shops || []).map((s) => [s.id, s]));
    const serviceMap = new Map((services || []).map((s) => [s.id, s.name]));

    let sent = 0;
    let skipped = 0;
    const errors: string[] = [];

    for (const appt of appts) {
      const shop = shopMap.get(appt.barbershop_id);
      if (!shop) continue;

      const localNow = getShopLocalNow(shop.timezone || 'America/La_Paz');
      const apptMs = appointmentEpochMs(appt.appointment_date, appt.appointment_time);
      const diffMinutes = Math.round((apptMs - localNow.epochMs) / 60000);

      let reminderType: '1h' | '24h' | 'test' | null = null;
      if (manualMode === 'test' && manualAppointmentId === appt.id) {
        reminderType = 'test';
      } else if (diffMinutes >= 15 && diffMinutes <= 90 && !appt.reminder_1h_sent_at) {
        reminderType = '1h';
      } else if (
        diffMinutes >= 1200 &&
        diffMinutes <= 1500 &&
        !appt.reminder_24h_sent_at &&
        shop.notification_settings?.reminder_24h !== false
      ) {
        reminderType = '24h';
      }

      if (!reminderType) {
        skipped++;
        continue;
      }

      const apptDigits = cleanDigits(appt.client_phone);
      const apptTail = apptDigits.slice(-8);
      const matchingSubs = (subs || []).filter((s) => {
        if (s.barbershop_id !== appt.barbershop_id) return false;
        if (appt.client_id && s.client_id === appt.client_id) return true;
        const subTail = cleanDigits(s.client_digits).slice(-8);
        return Boolean(apptTail && subTail && apptTail === subTail);
      });

      if (!matchingSubs.length) {
        skipped++;
        continue;
      }

      const slug = shop.public_slug || shop.id;
      const token = apptDigits ? encodeClientToken(apptDigits) : '';
      const qAuth = token ? `u=${encodeURIComponent(token)}` : '';
      const viewUrl = `${baseBookingUrl}/${encodeURIComponent(slug)}${qAuth ? `?${qAuth}&tab=mine` : '?tab=mine'}`;
      const rescheduleUrl = `${baseBookingUrl}/${encodeURIComponent(slug)}?${qAuth ? `${qAuth}&` : ''}reschedule=${encodeURIComponent(appt.id)}`;

      const hhmm = String(appt.appointment_time || '').slice(0, 5);
      const svcName = serviceMap.get(appt.service_id) || 'tu servicio';
      const firstName = String(appt.client_name || 'Cliente').trim().split(/\s+/)[0];

      const title =
        reminderType === '24h'
          ? `📅 Recordatorio · ${shop.name}`
          : `⏰ Tu cita es en ${Math.max(diffMinutes, 10)} min · ${shop.name}`;
      const body =
        reminderType === '24h'
          ? `Hola ${firstName}, mañana a las ${hhmm} tienes ${svcName}. ¿Necesitas cambiar la hora?`
          : `Hola ${firstName}, te esperamos hoy a las ${hhmm} para ${svcName}. Si no llegas, toca Reagendar.`;

      const pushPayload = {
        title,
        body,
        icon: shop.logo_url || '/icons/icon-192.png',
        badge: '/icons/icon-192.png',
        tag: `kamay-alarm-${appt.id}-${reminderType}`,
        requireInteraction: true,
        vibrate: [280, 120, 280, 120, 380],
        actions: [
          { action: 'reschedule', title: '📅 Reagendar cita' },
          { action: 'confirm', title: '✓ Iré a mi cita' },
        ],
        data: {
          appointmentId: appt.id,
          barbershopId: shop.id,
          shopSlug: slug,
          url: viewUrl,
          rescheduleUrl,
          date: appt.appointment_date,
          time: hhmm,
          serviceName: svcName,
        },
      };

      let deliveredAny = false;
      for (const sub of matchingSubs) {
        const res = await sendWebPush(sub, pushPayload, vapid);
        if (res.ok) {
          deliveredAny = true;
          sent++;
        } else if (res.expired) {
          await sb.from('client_push_subscriptions').update({ active: false }).eq('id', sub.id);
        } else if (res.error) {
          errors.push(`sub:${sub.id}:${res.error}`);
        }
      }

      if (deliveredAny && reminderType !== 'test') {
        const stamp = new Date().toISOString();
        const patch =
          reminderType === '1h'
            ? { reminder_1h_sent_at: stamp }
            : { reminder_24h_sent_at: stamp };
        await sb.from('appointments').update(patch).eq('id', appt.id);
      }
    }

    return new Response(
      JSON.stringify({ ok: true, checked: appts.length, sent, skipped, errors }),
      { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
    );
  } catch (err) {
    console.error('appointment-reminders error:', err);
    return new Response(
      JSON.stringify({ error: String((err as Error)?.message || err) }),
      { status: 500, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
    );
  }
});
