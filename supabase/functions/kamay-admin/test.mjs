import test from "node:test";
import assert from "node:assert/strict";
import {randomBytes,createHash} from "node:crypto";
import {handle} from "./handler.mjs";
const secret=Array.from(randomBytes(26), v=>String.fromCharCode(65+v%26)).join("");
const env={digest:createHash("sha256").update(secret).digest("hex"),serverKey:"placeholder",url:"https://example.invalid"};
const body={action:"create",email:"  NUEVO@example.invalid ",password:"Prueba_Segura!54"};
function send(input,call,key=secret,e=env){
  return handle(new Request("https://example.invalid",{method:"POST",headers:{"content-type":"application/json",Authorization:"Bearer "+key},body:JSON.stringify(input)}),e,call);
}
test("sin secreto, sesión normal o clave falsa se deniega sin tocar Auth",async()=>{
  let calls=0;
  for (const key of ["","user.jwt.example","A".repeat(26)]) assert.equal((await send(body,()=>calls++,key)).status,401);
  assert.equal((await send(body,()=>calls++,secret,{...env,digest:null})).status,401);
  assert.equal(calls,0);
});
test("verificar acceso nunca crea cuentas",async()=>{
  assert.equal((await send({action:"check"},()=>{throw Error()})).status,200);
});
test("solo admite correo y contraseña válidos, nunca roles",async()=>{
  for(const x of [{role:"admin"},{password:"1234"},{email:"incorrecto"},{password:"é".repeat(38)},{action:"delete"}]){
    assert.equal((await send({...body,...x},()=>{throw Error()})).status,400);
  }
});
test("confirma el correo, comprueba el perfil y no devuelve datos privados",async()=>{
  let calls=0;
  const r=await send(body,async(url,opts)=>{
    calls++;
    if(calls===1){
      assert.equal(opts.method,"POST");
      assert.deepEqual(JSON.parse(opts.body),{email:"nuevo@example.invalid",password:body.password,email_confirm:true,app_metadata:{kamay_source:"admin_v1"}});
      return Response.json({id:"example",email_confirmed_at:"today"});
    }
    assert.ok(url.endsWith("id=eq.example"));
    return Response.json([{barbershop_id:"test"}]);
  });
  assert.equal(calls,2);
  assert.equal(r.status,201);
  assert.deepEqual(await r.json(),{code:"created"});
});
test("cuenta duplicada, perfil ausente y fallo de red",async()=>{
  const r=await send(body,async()=>Response.json({error_code:"email_exists",msg:body.password},{status:422}));
  assert.equal(r.status,409);
  assert.deepEqual(await r.json(),{code:"exists"});
  assert.equal((await send(body,async url=>Response.json(url.includes("profiles")?[]:{id:"example",email_confirmed_at:"today"}))).status,202);
  assert.equal((await send(body,()=>{throw Error("offline")})).status,502);
});
