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
const uid="a001beee-1111-4922-bccc-001122334455",shop="ef884422-1111-4922-bccc-001122334455";
test("cada acción exige la clave y limita los campos",async()=>{
  for(const action of ["list","detail","clients","bookings","rename","email","password","period","plan","register"]){
    assert.equal((await send({action},()=>assert.fail(),"xxx")).status,401);
  }
  let calls=0;
  for(const bad of [
    {action:"clients",id:uid,q:"",offset:-1},{action:"detail",id:"/bad"},
    {action:"bookings",id:uid,q:"",offset:0,shop_id:shop},{action:"list",q:"",offset:0,role:"owner"},
    {action:"setup",id:uid,shop_id:shop,name:"a",shop:"b"},
    {action:"period",id:uid,days:0,shop_id:shop},{action:"plan",id:uid,days:0,shop_id:shop,plan:"pro"},
    {action:"plan",id:uid,days:30,shop_id:shop,plan:"free"},{action:"plan",id:uid,days:30,shop_id:shop},
    {action:"plan",id:uid,days:30,shop_id:shop,plan:"pro",role:"admin"},
    {action:"plan",id:uid,days:3651,shop_id:shop,plan:"pro"},
    {action:"rename",id:uid,shop:" ",shop_id:shop,name:"Ana"},
    {action:"email",expected:"a",id:uid,shop_id:shop,email:"bad"},
    {action:"password",expected:"a",id:uid,shop_id:shop,password:"1234"}
  ]) assert.equal((await send(bad,()=>calls++)).status,400);
  assert.equal(calls,0);
});
test("fichas y totales se consultan sin una clave de servicio en Android",async()=>{
  for(const arg of [{action:"list",q:"Luz",offset:0},{action:"clients",id:uid,q:"",offset:15},
    {action:"bookings",id:uid,q:"",offset:0},{action:"detail",id:uid},
    {action:"period",shop_id:shop,id:uid,days:7},{action:"plan",shop_id:shop,id:uid,plan:"pro",days:30},
    {action:"rename",id:uid,name:"José",shop:"Sol",shop_id:shop}]){
    let count=0;
    const r=await send(arg,(u,o)=>{
      count++;assert.ok(u.endsWith("/rpc/kamay_directory_v1"));assert.deepEqual(JSON.parse(o.body),{arg});
      return Response.json({code:"ok",total:1});
    });
    assert.equal(r.status,200);assert.equal(count,1);
    assert.equal(r.headers.get("cache-control"),"no-store");
  }
});
test("el plan superior solo se activa como Pro con días válidos",async()=>{
  let count=0;
  const arg={action:"plan",shop_id:shop,id:uid,plan:"pro",days:30};
  const r=await send(arg,(u,o)=>{
    count++;assert.ok(u.endsWith("/rpc/kamay_directory_v1"));assert.deepEqual(JSON.parse(o.body),{arg});
    return Response.json({code:"saved"});
  });
  assert.equal(r.status,200);assert.deepEqual(await r.json(),{code:"saved"});assert.equal(count,1);
  for(const bad of [{...arg,plan:"basic"},{...arg,plan:"free"},{...arg,days:3651},
    {...arg,days:"30"},{...arg,extra:true},{action:"plan",id:uid,shop_id:shop,plan:"pro"}]){
    assert.equal((await send(bad,()=>assert.fail())).status,400);
  }
});
test("la contraseña y el correo solo van a Auth tras confirmar identidad del dueño",async()=>{
  for(const field of ["password","email"]){
    let count=0;
    const arg={action:field,shop_id:shop,id:uid,expected:"old@example.com",[field]:field==="email"?"new@example.com":body.password};
    const r=await send(arg,(u,o)=>{
      if(++count===1){
        assert.deepEqual(JSON.parse(o.body),{arg:{action:"identify",id:uid}});
        return Response.json({code:"ok",email:arg.expected,shop_id:shop});
      }
      assert.equal(o.method,"PUT");
      assert.ok(u.endsWith("/admin/users/"+uid));
      assert.deepEqual(JSON.parse(o.body),field==="email"?{email:arg.email,email_confirm:true}:{password:arg.password});
      return Response.json({id:uid,email:arg.email,secret:"never"});
    });
    assert.deepEqual(await r.json(),{code:"saved"});assert.equal(count,2);
    const stale=await send(arg,()=>Response.json({code:"ok",email:"changed@example.com",shop_id:shop}));
    assert.equal(stale.status,409);
  }
});
test("el alta con nombres solo asigna la barbería nueva",async()=>{
  let n=0;
  const arg={...body,action:"register",name:"María",shop:"Estudio"};
  const r=await send(arg,(u,o)=>{
    n++;
    if(n===1)return Response.json({id:uid,email_confirmed_at:"now"});
    if(n===2)return Response.json([{barbershop_id:shop}]);
    assert.deepEqual(JSON.parse(o.body),{arg:{action:"setup",id:uid,shop_id:shop,name:arg.name,shop:arg.shop}});
    return Response.json({code:"saved"});
  });
  assert.equal(n,3);assert.deepEqual(await r.json(),{code:"created",id:uid});
});
