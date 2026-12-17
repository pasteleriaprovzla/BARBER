-- Isolated PostgreSQL fixture for CI only. No production connection.
create role anon;
create role authenticated;
create role service_role;
create schema auth;
create table auth.users(id uuid primary key,email text,created_at timestamptz default now(),last_sign_in_at timestamptz,deleted_at timestamptz);
create table public.barbershops(id uuid primary key,name text,plan text,subscription_status text,trial_ends_at timestamptz,subscription_ends_at timestamptz,phone text,currency text,public_slug text,public_booking_enabled bool,updated_at timestamptz);
create table public.profiles(id uuid primary key,barbershop_id uuid,role text,full_name text);
create table public.subscriptions(id uuid primary key default gen_random_uuid(),barbershop_id uuid,current_period_start timestamptz,current_period_end timestamptz,plan text,status text,provider text,provider_subscription_id text,canceled_at timestamptz,created_at timestamptz default now(),updated_at timestamptz);
create table public.clients(id uuid primary key,barbershop_id uuid,first_name text,last_name text,phone text,email text,created_at timestamptz default now(),last_conversation_topic text);
create table public.appointments(id uuid primary key,barbershop_id uuid,client_id uuid,barber_id uuid,service_id uuid,appointment_date date,appointment_time time,status text,price numeric,duration_minutes int,client_name text);
create table public.barbers(id uuid primary key,barbershop_id uuid,full_name text);
create table public.services(id uuid primary key,barbershop_id uuid,name text,active boolean);
\ir ../database/directory.sql
begin;
do $$
declare
 u uuid:=gen_random_uuid();
 s uuid:=gen_random_uuid();
 s2 uuid:=gen_random_uuid();
 c uuid:=gen_random_uuid();
 args jsonb:=jsonb_build_object('id',u,'shop_id',s);
 outp jsonb;
begin
 assert not has_function_privilege('anon','public.kamay_directory_v1(jsonb)','execute');
 assert not has_function_privilege('authenticated','public.kamay_directory_v1(jsonb)','execute');
 assert has_function_privilege('service_role','public.kamay_directory_v1(jsonb)','execute');
 insert into auth.users(id,email) values(u,'owner@example.invalid');
 insert into public.profiles values(u,s,'owner','Test');
 insert into public.barbershops(id,name,plan,subscription_status) values(s,'Salon','free','trialing'),(s2,'Other','basic','active');
 insert into public.clients(id,barbershop_id,first_name,last_conversation_topic) values(c,s,'Luz','hidden'),(gen_random_uuid(),s2,'Eli','hidden');
 insert into public.appointments(id,barbershop_id,client_id,status,appointment_date) values(gen_random_uuid(),s,c,'completed',current_date),(gen_random_uuid(),s2,c,'completed',current_date);
 assert public.kamay_directory_v1('{"action":"list"}')->>'total'='1';
 assert public.kamay_directory_v1(args||'{"action":"detail"}')->>'days'='1';
 assert public.kamay_directory_v1(args||'{"action":"bookings"}')->>'total'='1';
 outp:=public.kamay_directory_v1(args||'{"action":"clients"}');
 assert outp->>'total'='1' and outp->'rows'->0->>'visits'='1' and outp::text not like '%hidden%';
 assert public.kamay_directory_v1(args||jsonb_build_object('shop_id',s2,'action','period','days',10))->>'code'='stale';
 assert public.kamay_directory_v1(args||'{"action":"rename","shop":"Nuevo","name":"Luz"}')->>'code'='saved';
 assert (select name from public.barbershops where id=s)='Nuevo';
 assert (select full_name from public.profiles where id=u)='Luz';
 assert public.kamay_directory_v1(args||'{"action":"period","days":12}')->>'code'='saved';
 assert (select trial_ends_at from public.barbershops where id=s)=now()+interval '12 days';
 assert (select current_period_end from public.subscriptions where barbershop_id=s)=now()+interval '12 days';
 update public.barbershops set plan='pro' where id=s;
 assert public.kamay_directory_v1(args||'{"action":"period","days":31}')->>'code'='saved';
 assert (select subscription_ends_at from public.barbershops where id=s)=now()+interval '31 days';
 assert (select count(*) from public.subscriptions)=1;
 update public.subscriptions set provider='external' where barbershop_id=s;
 assert public.kamay_directory_v1(args||'{"action":"period","days":14}')->>'code'='provider';
 assert (select name from public.barbershops where id=s2)='Other';
end $$;
rollback;
