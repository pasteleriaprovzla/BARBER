begin;

-- Only the existing authenticated admin function uses this RPC.
create or replace function public.kamay_directory_v1(arg jsonb)
returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
  op text := arg->>'action';
  uid uuid := (arg->>'id')::uuid;
  sid uuid;
  term text := lower(btrim(coalesce(arg->>'q','')));
  skip_n integer := coalesce((arg->>'offset')::integer,0);
  cnt integer;
  items jsonb;
  shop public.barbershops%rowtype;
  sub public.subscriptions%rowtype;
  future timestamptz;
  new_state text;
  addr text;
begin
  if skip_n < 0 or skip_n > 1000000 or length(term)>120 then return '{"code":"invalid"}'; end if;
  if op='list' then
    with members as (
      select p.id,p.full_name as name,b.name as shop,b.id as shop_id,u.email,
        b.plan,b.subscription_status as status,coalesce(b.subscription_ends_at,b.trial_ends_at) as ends,
        u.created_at as joined
      from public.profiles p join auth.users u on u.id=p.id
      join public.barbershops b on b.id=p.barbershop_id
      where p.role='owner' and u.deleted_at is null
        and (term='' or strpos(lower(concat_ws(' ',b.name,p.full_name,u.email)),term)>0)
    ), batch as (
      select * from members order by joined desc,id limit 15 offset skip_n
    )
    select jsonb_build_object('code','ok','total',(select count(*) from members),
      'rows',coalesce((select jsonb_agg(to_jsonb(m) order by joined desc,id) from batch m),'[]'::jsonb),
      'now',now()) into items;
    return items;
  end if;
  select p.barbershop_id,u.email into sid,addr from public.profiles p join auth.users u on u.id=p.id
    where p.id=uid and p.role='owner' and u.deleted_at is null;
  if sid is null then return '{"code":"missing"}';end if;
  if op='identify' then return jsonb_build_object('code','ok','email',addr,'shop_id',sid);end if;
  if op in ('rename','period','plan','setup') then
    perform 1 from public.profiles where id=uid and role='owner' and barbershop_id=sid for update;
    if not found or sid is distinct from (arg->>'shop_id')::uuid then return '{"code":"stale"}';end if;
    select * into strict shop from public.barbershops where id=sid for update;
    if op in ('rename','setup') then
      if coalesce(length(trim(arg->>'shop')),0) not between 1 and 100 or
         coalesce(length(trim(arg->>'name')),0) not between 1 and 100 then return '{"code":"invalid"}';end if;
      update public.profiles set full_name=btrim(arg->>'name') where id=uid;
      update public.barbershops set name=btrim(arg->>'shop'),updated_at=now() where id=sid;
    else
      if coalesce((arg->>'days')::integer,0) not between 1 and 3650 then return '{"code":"invalid"}';end if;
      if op='plan' and (arg->>'plan') is distinct from 'pro' then return '{"code":"invalid"}';end if;
      select * into sub from public.subscriptions where barbershop_id=sid order by created_at desc,id desc limit 1 for update;
      if sub.provider_subscription_id is not null or coalesce(sub.provider,'manual') <> 'manual' then
        return '{"code":"provider"}';
      end if;
      future := now()+make_interval(days=>(arg->>'days')::int);
      new_state := case when op='plan' or shop.plan<>'free' then 'active' else 'trialing' end;
      update public.barbershops set plan=case when op='plan' then 'pro' else plan end,subscription_status=new_state,
        subscription_ends_at=case when new_state='active' then future end,
        trial_ends_at=case when new_state='trialing' then future else trial_ends_at end,updated_at=now()
        where id=sid;
      if sub.id is null then
        insert into public.subscriptions(barbershop_id,plan,status,current_period_start,current_period_end,provider)
        values(sid,case when op='plan' then 'pro' else shop.plan end,new_state,now(),future,'manual');
      else
        update public.subscriptions set current_period_start=now(),current_period_end=future,
          plan=case when op='plan' then 'pro' else shop.plan end,status=new_state,canceled_at=null,updated_at=now() where id=sub.id;
      end if;
    end if;
    return '{"code":"saved"}';
  end if;
  if op='detail' then
    select jsonb_build_object('code','ok','id',p.id,'name',p.full_name,'shop',b.name,'shop_id',sid,
      'email',u.email,'joined',u.created_at,'login',u.last_sign_in_at,'phone',b.phone,
      'plan',b.plan,'status',b.subscription_status,'ends',coalesce(b.subscription_ends_at,b.trial_ends_at),
      'currency',b.currency,'now',now(),'link',b.public_slug,'online',b.public_booking_enabled,
      'clients',(select count(*) from public.clients where barbershop_id=sid),
      'services',(select count(*) from public.services where barbershop_id=sid and active),
      'bookings',count(a.id),'completed',count(a.id) filter(where a.status='completed'),
      'days',count(distinct a.appointment_date) filter(where a.status='completed'),
      'canceled',count(a.id) filter(where a.status='cancelled'),
      'confirmed',count(a.id) filter(where a.status='confirmed'),
      'pending',count(a.id) filter(where a.status='pending'),
      'latest',max(a.appointment_date) filter(where a.status='completed'))
    into items from public.profiles p join public.barbershops b on p.barbershop_id=b.id
    join auth.users u on u.id=p.id left join public.appointments a on a.barbershop_id=b.id
    where p.id=uid and b.id=sid and p.role='owner' group by p.id,b.id,u.id;
    return coalesce(items,'{"code":"missing"}'::jsonb);
  elsif op='clients' then
    with clients as (
      select c.id,concat_ws(' ',c.first_name,c.last_name) as name,c.phone,c.email,c.created_at as joined
      from public.clients c where c.barbershop_id=sid and
       (term='' or strpos(lower(concat_ws(' ',c.first_name,c.last_name,c.phone,c.email)),term)>0)
    ), batch as (
      select * from clients order by joined desc,id limit 15 offset skip_n
    )
    select jsonb_build_object('code','ok','total',(select count(*) from clients),
      'rows',coalesce((select jsonb_agg((to_jsonb(x)-'id')||jsonb_build_object('visits',
        (select count(*) from public.appointments a where a.client_id=x.id and a.barbershop_id=sid and a.status='completed'))
        order by joined desc,id) from batch x),'[]'::jsonb)) into items;
    return items;
  elsif op='bookings' then
    with bookings as (
      select a.id,coalesce(nullif(trim(concat_ws(' ',c.first_name,c.last_name)),''),a.client_name) as name,
        a.appointment_date as day,a.appointment_time as hour,a.status,s.name as service,t.full_name as barber,
        a.price,a.duration_minutes as minutes
      from public.appointments a
      left join public.clients c on c.id=a.client_id and c.barbershop_id=sid
      left join public.services s on s.id=a.service_id and s.barbershop_id=sid
      left join public.barbers t on t.id=a.barber_id and t.barbershop_id=sid
      where a.barbershop_id=sid and (term='' or strpos(lower(concat_ws(' ',c.first_name,c.last_name,
        a.client_name,s.name,t.full_name,a.appointment_date)),term)>0)
    ), batch as (
      select * from bookings order by day desc,hour desc,id limit 15 offset skip_n
    )
    select jsonb_build_object('code','ok','total',(select count(*) from bookings),
      'rows',coalesce((select jsonb_agg(to_jsonb(x)-'id' order by day desc,hour desc,id) from batch x),'[]'::jsonb))
      into items;
    return items;
  end if;
  return '{"code":"invalid"}';
end;
$$;
revoke all on function public.kamay_directory_v1(jsonb) from public,anon,authenticated;
grant execute on function public.kamay_directory_v1(jsonb) to service_role;
commit;
