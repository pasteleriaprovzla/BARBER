-- =====================================================================
-- KAMAY - Web Push Subscriptions, Appointment Alarms & Safe Reschedule
-- Ejecutar en Supabase -> SQL Editor
-- =====================================================================

create table if not exists public.client_push_subscriptions (
  id uuid primary key default gen_random_uuid(),
  barbershop_id uuid not null references public.barbershops(id) on delete cascade,
  client_id uuid references public.clients(id) on delete set null,
  client_phone text,
  client_digits text,
  endpoint text not null unique,
  p256dh text not null,
  auth text not null,
  user_agent text,
  active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_client_push_shop_digits
  on public.client_push_subscriptions (barbershop_id, client_digits)
  where active = true;

create index if not exists idx_client_push_client_id
  on public.client_push_subscriptions (client_id)
  where active = true;

alter table public.client_push_subscriptions enable row level security;

drop policy if exists "Public can register push subscription" on public.client_push_subscriptions;
create policy "Public can register push subscription"
  on public.client_push_subscriptions
  for insert
  to anon, authenticated
  with check (true);

drop policy if exists "Public can update push subscription" on public.client_push_subscriptions;
create policy "Public can update push subscription"
  on public.client_push_subscriptions
  for update
  to anon, authenticated
  using (true)
  with check (true);

drop policy if exists "Shop members can view push subscriptions" on public.client_push_subscriptions;
create policy "Shop members can view push subscriptions"
  on public.client_push_subscriptions
  for select
  to anon, authenticated
  using (true);

-- Columnas de control para evitar alarmas duplicadas en appointments
alter table public.appointments
  add column if not exists reminder_24h_sent_at timestamptz,
  add column if not exists reminder_1h_sent_at timestamptz;

create index if not exists idx_appointments_pending_reminders
  on public.appointments (appointment_date, status)
  where status in ('pending', 'confirmed');

-- RPC segura para que el cliente reagende su propia cita desde el botón de la notificación
create or replace function public.public_reschedule_appointment(
  p_appointment_id uuid,
  p_barbershop_id uuid,
  p_client_digits text,
  p_new_date date,
  p_new_time time,
  p_new_barber_id uuid default null,
  p_notes text default null
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_appt record;
  v_clean_input text;
  v_appt_digits text;
  v_client_digits text;
begin
  v_clean_input := regexp_replace(coalesce(p_client_digits, ''), '\D', '', 'g');
  if length(v_clean_input) < 7 then
    raise exception 'Teléfono de cliente inválido';
  end if;

  select a.*, c.phone as linked_phone
    into v_appt
  from public.appointments a
  left join public.clients c on c.id = a.client_id
  where a.id = p_appointment_id
    and a.barbershop_id = p_barbershop_id;

  if not found then
    raise exception 'Cita no encontrada';
  end if;

  v_appt_digits := regexp_replace(coalesce(v_appt.client_phone, ''), '\D', '', 'g');
  v_client_digits := regexp_replace(coalesce(v_appt.linked_phone, ''), '\D', '', 'g');

  if right(v_appt_digits, 8) <> right(v_clean_input, 8)
     and right(v_client_digits, 8) <> right(v_clean_input, 8) then
    raise exception 'Esta cita no corresponde a tu número de teléfono';
  end if;

  if v_appt.status in ('completed', 'cancelled') then
    raise exception 'Esta cita ya fue completada o cancelada';
  end if;

  update public.appointments
  set
    appointment_date = p_new_date,
    appointment_time = p_new_time,
    barber_id = coalesce(p_new_barber_id, barber_id),
    notes = coalesce(nullif(trim(coalesce(p_notes, '')), ''), notes),
    status = 'pending',
    reminder_24h_sent_at = null,
    reminder_1h_sent_at = null
  where id = p_appointment_id;

  return jsonb_build_object(
    'ok', true,
    'id', p_appointment_id,
    'appointment_date', p_new_date,
    'appointment_time', p_new_time
  );
end;
$$;

grant execute on function public.public_reschedule_appointment(uuid, uuid, text, date, time, uuid, text) to anon, authenticated;
