-- Permite activar manualmente el plan superior Pro desde KAMAY Admin.
begin;
set local lock_timeout = '5s';
do $migration$
declare
 dir text := pg_get_functiondef('public.kamay_directory_v1(jsonb)'::regprocedure);
begin
 if position($p$op='plan'$p$ in dir)=0 then
  dir := replace(dir,
   $p$if op in ('rename','period','setup') then$p$,
   $p$if op in ('rename','period','plan','setup') then$p$);
  dir := replace(dir,
   $r$      if coalesce((arg->>'days')::integer,0) not between 1 and 3650 then return '{"code":"invalid"}';end if;$r$,
   $r$      if coalesce((arg->>'days')::integer,0) not between 1 and 3650 then return '{"code":"invalid"}';end if;if op='plan' and (arg->>'plan') is distinct from 'pro' then return '{"code":"invalid"}';end if;$r$);
  dir := replace(dir,
   $p$      new_state := case when shop.plan='free' then 'trialing' else 'active' end;$p$,
   $p$      new_state := case when op='plan' or shop.plan<>'free' then 'active' else 'trialing' end;$p$);
  dir := replace(dir,
   $p$update public.barbershops set subscription_status=new_state,$p$,
   $p$update public.barbershops set plan=case when op='plan' then 'pro' else plan end,subscription_status=new_state,$p$);
  dir := replace(dir,
   $p$values(sid,shop.plan,new_state,now(),future,'manual');$p$,
   $p$values(sid,case when op='plan' then 'pro' else shop.plan end,new_state,now(),future,'manual');$p$);
  dir := replace(dir,
   $p$plan=shop.plan,status=new_state,canceled_at=null,updated_at=now() where id=sub.id;$p$,
   $p$plan=case when op='plan' then 'pro' else shop.plan end,status=new_state,canceled_at=null,updated_at=now() where id=sub.id;$p$);
  if position($p$if op in ('rename','period','plan','setup') then$p$ in dir)=0
   or position($p$if op='plan' and (arg->>'plan') is distinct from 'pro' then return '{"code":"invalid"}';end if;$p$ in dir)=0
   or position($p$new_state := case when op='plan' or shop.plan<>'free' then 'active' else 'trialing' end;$p$ in dir)=0
   or position($p$plan=case when op='plan' then 'pro' else plan end,subscription_status=new_state,$p$ in dir)=0
   or position($p$values(sid,case when op='plan' then 'pro' else shop.plan end,new_state,now(),future,'manual');$p$ in dir)=0
   or position($p$plan=case when op='plan' then 'pro' else shop.plan end,status=new_state,canceled_at=null,updated_at=now() where id=sub.id;$p$ in dir)=0
  then raise exception 'Revisar la versión del directorio'; end if;
  execute dir;
 end if;
end
$migration$;
commit;
select position($p$op='plan'$p$ in pg_get_functiondef('public.kamay_directory_v1(jsonb)'::regprocedure))>0 as plan_pro;
