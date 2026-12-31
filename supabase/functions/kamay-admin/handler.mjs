// This endpoint uses a separate high-entropy administrator credential.
// Never trust a user profile, public key, admin flag or email from the caller.
const headers = { "Content-Type":"application/json", "Cache-Control":"no-store" };
const reply = (status, code, fields={}) => new Response(JSON.stringify({...fields,code}), {status,headers});
export async function matches(value, digest) {
  if (!/^[A-Z2-9]{26}$/.test(value) || !/^[a-f0-9]{64}$/.test(digest || '')) return false;
  const bytes = new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value)));
  let diff = 0;
  for (let i=0; i<32; i++) diff |= bytes[i] ^ parseInt(digest.slice(2*i,2*i+2),16);
  return diff === 0;
}

const uuid=s=>typeof s==="string"&&/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/.test(s);
const clean=s=>typeof s==="string"&&s.trim().length>0&&s.length<=100&&!/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/u.test(s);
const namesOK=d=>clean(d.name)&&clean(d.shop);
const mailOK=s=>typeof s==="string"&&s.length<=254&&/^[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+$/.test(s.trim())&&!/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/u.test(s);
const passOK=s=>typeof s==="string"&&Array.from(s).length>=10&&new TextEncoder().encode(s).length<=72&&s.trim().length>0&&!/[\x00-\x1f\u202a-\u202e\u2066-\u2069]/u.test(s);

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
  const admin = { apikey:env.serverKey, Authorization:"Bearer "+env.serverKey, "Content-Type":"application/json" };
  const request=async(path,payload,method="POST")=>call(env.url+path,{
    method,headers:admin,signal:AbortSignal.timeout(12000),redirect:"error",body:JSON.stringify(payload)
  });
  const rpc=async arg=>{
    const response=await request("/rest/v1/rpc/kamay_directory_v1",{arg});
    if(!response.ok)throw Error("rpc");
    return await response.json();
  };
  const required=names=>Object.keys(data).sort().join()===names;
  const op=data.action;
  const register=op==="register";
  if (op!=="create"&&!register) {
    const write=["period","plan","rename","password","email"].includes(op);
    try {
      if(!["list","detail","clients","bookings","rename","period","plan","password","email"].includes(op))
        return reply(400,"invalid");
      if(op!=="list"&&!uuid(data.id))return reply(400,"invalid");
      if(["list","clients","bookings"].includes(op)){
        if(!required(op==="list"?"action,offset,q":"action,id,offset,q")||
            typeof data.q!=="string"||data.q.length>120||!Number.isInteger(data.offset)||
            data.offset<0||data.offset>1000000)return reply(400,"invalid");
      }
      if(op==="detail"&&!required("action,id"))return reply(400,"invalid");
      if(write&&!uuid(data.shop_id))return reply(400,"invalid");
      if(op==="rename"&&(!required("action,id,name,shop,shop_id")||!namesOK(data)))return reply(400,"invalid");
      if(op==="period"&&(!required("action,days,id,shop_id")||!Number.isInteger(data.days)||
         data.days<1||data.days>3650))return reply(400,"invalid");
      if(op==="plan"&&(!required("action,days,id,plan,shop_id")||data.plan!=="pro"||
         !Number.isInteger(data.days)||data.days<1||data.days>3650))return reply(400,"invalid");
      if(op==="password"||op==="email"){
        if(!required(op==="email"?"action,email,expected,id,shop_id":"action,expected,id,password,shop_id"))
          return reply(400,"invalid");
        if(op==="email"&&!mailOK(data.email))return reply(400,"email");
        if(op==="password"&&!passOK(data.password))return reply(400,"weak");
        const who=await rpc({action:"identify",id:data.id});
        if(who.code!=="ok"||who.shop_id!==data.shop_id||!who.email||who.email!==data.expected)
          return reply(409,"stale");
        const patch=op==="email"?{email:data.email.trim().toLowerCase(),email_confirm:true}:{password:data.password};
        const response=await request("/auth/v1/admin/users/"+data.id,patch,"PUT");
        const account=await response.json();
        if(!response.ok){
          const kind=account.error_code||account.code;
          if(["email_exists","user_already_exists"].includes(kind)||/already.*(registered|exists)/i.test(account.msg||""))return reply(409,"exists");
          if(response.status===429)return reply(429,"limit");
          return reply(400,kind==="weak_password"?"weak":"invalid");
        }
        if(account.id!==data.id||(op==="email"&&account.email!==patch.email))return reply(502,"uncertain");
        return reply(200,"saved");
      }
      const result=await rpc(data);
      if(result?.code==="ok"||result?.code==="saved")return reply(200,result.code,result);
      return reply(409,["stale","provider","missing"].includes(result?.code)?result.code:"invalid");
    }catch{return reply(502,write?"uncertain":"unavailable");}
  }
  if(register?(!required("action,email,name,password,shop")||!namesOK(data)):!required("action,email,password"))
    return reply(400,"invalid");
  const email = typeof data.email === "string" ? data.email.trim().toLowerCase() : "";
  const password = data.password;
  if(!mailOK(email))return reply(400,"email");
  if(!passOK(password))return reply(400,"weak");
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
    const shopId=profile.ok?(await profile.json())[0]?.barbershop_id:null;
    if(!shopId)return reply(202,"profile");
    if(register){
      const saved=await rpc({action:"setup",id:result.id,shop_id:shopId,name:data.name,shop:data.shop});
      if(saved?.code!=="saved")return reply(202,"profile");
      return reply(201,"created",{id:result.id});
    }
    return reply(201,"created");
  } catch { return reply(502,"uncertain"); }
}
