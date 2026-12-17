begin;

-- Only server-managed Auth metadata can enable this trigger.
create function public.kamay_admin_provision_v1()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  new_shop uuid;
  trial_end timestamptz := now() + interval '7 days';
begin
  if new.raw_app_meta_data ->> 'kamay_source' is distinct from 'admin_v1' then
    return new;
  end if;
  insert into public.barbershops (name, timezone, plan, subscription_status, trial_ends_at)
  values ('Mi barbería', 'America/La_Paz', 'free', 'trialing', trial_end)
  returning id into new_shop;
  insert into public.profiles (id, barbershop_id, role, full_name)
  values (new.id, new_shop, 'owner', 'Barbero');
  insert into public.subscriptions (barbershop_id, plan, status, current_period_end, provider)
  values (new_shop, 'free', 'trialing', trial_end, 'manual');
  return new;
end;
$$;
revoke all on function public.kamay_admin_provision_v1() from public, anon, authenticated;
create trigger kamay_admin_create_shop_v1 after insert on auth.users
for each row when ((new.raw_app_meta_data ->> 'kamay_source') = 'admin_v1')
execute function public.kamay_admin_provision_v1();

-- Supabase Auth may persist server metadata after the initial insert.
create trigger kamay_admin_finish_shop_v1
after update of raw_app_meta_data on auth.users
for each row when (
  (new.raw_app_meta_data ->> 'kamay_source') = 'admin_v1'
  and (old.raw_app_meta_data ->> 'kamay_source') is distinct from 'admin_v1'
)
execute function public.kamay_admin_provision_v1();

commit;
