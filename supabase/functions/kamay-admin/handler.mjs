// This endpoint uses a separate high-entropy administrator credential.
// Never trust a user profile, public key, admin flag or email from the caller.
const headers = { "Content-Type":"application/json", "Cache-Control":"no-store" };
const reply = (status, code) => new Response(JSON.stringify({code}), {status,headers});
export async function matches(value, digest) {
  if (!/^[A-Z2-9]{26}$/.test(value) || !/^[a-f0-9]{64}$/.test(digest || '')) return false;
  const bytes = new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value)));
  let diff = 0;
  for (let i=0; i<32; i++) diff |= bytes[i] ^ parseInt(digest.slice(2*i,2*i+2),16);
  return diff === 0;
}
export async function handle(req, env, call = fetch) {
  if (req.method !== "POST") return reply(405,"method");
  const bearer = /^Bearer ([A-Z2-9]{26})$/.exec(req.headers.get("authorization") || "");
  if (!bearer || !await matches(bearer[1],env.digest)) return reply(401,"denied");
  if (!env.serverKey || !env.url) return reply(503,"config");
  if (!/^application\/json(?:;|$)/i.test(req.headers.get("content-type") || "") ||
      Number(req.headers.get("content-length")) > 2048) return reply(400,"invalid");
  let data;
  try {
    const raw = await req.text();
    if (raw.length > 2048) return reply(400,"invalid");
    data=JSON.parse(raw);
  } catch { return reply(400,"invalid"); }
  if (!data || Array.isArray(data) || typeof data !== "object") return reply(400,"invalid");
  if (data.action === "check" && Object.keys(data).length === 1) return reply(200,"ok");
  if (data.action !== "create" || Object.keys(data).sort().join() !== "action,email,password") return reply(400,"invalid");
  const email = typeof data.email === "string" ? data.email.trim().toLowerCase() : "";
  const password = data.password;
  if (email.length>254 || !/^[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+$/.test(email)) return reply(400,"email");
  if (typeof password !== "string" || Array.from(password).length < 10 ||
      new TextEncoder().encode(password).length > 72 || !password.trim() || /[\x00-\x1f]/.test(password)) return reply(400,"weak");
  const admin = { apikey:env.serverKey, Authorization:"Bearer "+env.serverKey, "Content-Type":"application/json" };
  try {
    const response = await call(env.url+"/auth/v1/admin/users", {
      method:"POST", headers:admin, redirect:"error", signal:AbortSignal.timeout(12000),
      body:JSON.stringify({email,password,email_confirm:true,app_metadata:{kamay_source:"admin_v1"}})
    });
    const result = await response.json();
    if (!response.ok) {
      if (["email_exists","user_already_exists"].includes(result.code ?? result.error_code) ||
          /already.*registered|already.*exists/i.test(result.msg || "")) return reply(409,"exists");
      if ((result.code ?? result.error_code)==="weak_password") return reply(400,"weak");
      if (response.status===429) return reply(429,"limit");
      if ([400,422].includes(response.status)) return reply(400,"invalid");
      return reply(502,"unavailable");
    }
    if(!result.id || !result.email_confirmed_at) return reply(502,"uncertain");
    const profile = await call(env.url+"/rest/v1/profiles?select=barbershop_id&id=eq."+encodeURIComponent(result.id),{
      headers:admin, signal:AbortSignal.timeout(6000), redirect:"error"
    });
    if(!profile.ok || !(await profile.json())[0]?.barbershop_id) return reply(202,"profile");
    return reply(201,"created");
  } catch { return reply(502,"uncertain"); }
}
