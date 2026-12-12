-- ChatX Phase 8 (step 1): public key directory for end-to-end encryption
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0015. Safe to re-run.
--
-- The server stores PUBLIC keys only. Private keys never leave the device.
-- Each device publishes an identity key and a signed pre-key, plus a batch of one-time pre-keys.
-- A sender claims one one-time pre-key per session (see claim_prekey_bundle).

-- 1. Devices: one row per device of a user
create table if not exists public.user_devices (
  user_id uuid not null references auth.users (id) on delete cascade,
  device_id uuid not null,
  identity_key text not null,                 -- base64, public identity key
  signed_prekey_id integer not null,
  signed_prekey text not null,                -- base64, public
  signed_prekey_signature text not null,      -- base64, signed by identity key
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, device_id)
);

-- 2. One-time pre-keys: consumed once each
create table if not exists public.one_time_prekeys (
  user_id uuid not null,
  device_id uuid not null,
  key_id integer not null,
  public_key text not null,                   -- base64, public
  claimed_at timestamptz,
  primary key (user_id, device_id, key_id),
  foreign key (user_id, device_id) references public.user_devices (user_id, device_id) on delete cascade
);

create index if not exists one_time_prekeys_available_idx
  on public.one_time_prekeys (user_id, device_id) where claimed_at is null;

-- 3. RLS: nothing is readable or writable directly; everything goes through functions
alter table public.user_devices enable row level security;
alter table public.one_time_prekeys enable row level security;
revoke all on public.user_devices from anon, authenticated;
revoke all on public.one_time_prekeys from anon, authenticated;

-- 4. Publish or refresh this device's public keys (caller can only write their own rows)
create or replace function public.publish_device_keys(
  p_device_id uuid,
  p_identity_key text,
  p_signed_prekey_id integer,
  p_signed_prekey text,
  p_signed_prekey_signature text,
  p_one_time_prekeys jsonb
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  me uuid := auth.uid();
begin
  if me is null then
    raise exception 'Not signed in';
  end if;

  insert into public.user_devices (user_id, device_id, identity_key, signed_prekey_id,
                                   signed_prekey, signed_prekey_signature)
  values (me, p_device_id, p_identity_key, p_signed_prekey_id,
          p_signed_prekey, p_signed_prekey_signature)
  on conflict (user_id, device_id) do update
    set identity_key = excluded.identity_key,
        signed_prekey_id = excluded.signed_prekey_id,
        signed_prekey = excluded.signed_prekey,
        signed_prekey_signature = excluded.signed_prekey_signature,
        updated_at = now();

  -- Add new one-time pre-keys; existing ones keep their claimed state
  insert into public.one_time_prekeys (user_id, device_id, key_id, public_key)
  select me, p_device_id, (k->>'id')::integer, k->>'key'
  from jsonb_array_elements(p_one_time_prekeys) as k
  on conflict (user_id, device_id, key_id) do nothing;
end;
$$;

-- 5. Fetch a bundle for starting an encrypted session with another user.
-- Claims one one-time pre-key per device, atomically, so two senders never get the same key.
create or replace function public.claim_prekey_bundles(p_user_id uuid)
returns table (
  device_id uuid,
  identity_key text,
  signed_prekey_id integer,
  signed_prekey text,
  signed_prekey_signature text,
  one_time_prekey_id integer,
  one_time_prekey text
)
language plpgsql
security definer
set search_path = public
as $$
declare
  me uuid := auth.uid();
  d record;
  otk record;
begin
  if me is null then
    raise exception 'Not signed in';
  end if;
  if p_user_id = me then
    raise exception 'Use your own devices directly';
  end if;

  for d in
    select ud.* from public.user_devices ud where ud.user_id = p_user_id
  loop
    -- Pick and claim one unused pre-key (may be none left; then the bundle has no one-time key)
    select o.* into otk
    from public.one_time_prekeys o
    where o.user_id = p_user_id and o.device_id = d.device_id and o.claimed_at is null
    order by o.key_id
    limit 1
    for update skip locked;

    if found then
      update public.one_time_prekeys o
      set claimed_at = now()
      where o.user_id = p_user_id and o.device_id = d.device_id and o.key_id = otk.key_id;
    end if;

    return query select
      d.device_id,
      d.identity_key,
      d.signed_prekey_id,
      d.signed_prekey,
      d.signed_prekey_signature,
      case when otk.key_id is null then null else otk.key_id end,
      case when otk.key_id is null then null else otk.public_key end;

    otk := null;
  end loop;
end;
$$;

revoke all on function public.publish_device_keys(uuid, text, integer, text, text, jsonb) from public, anon;
revoke all on function public.claim_prekey_bundles(uuid) from public, anon;
grant execute on function public.publish_device_keys(uuid, text, integer, text, text, jsonb) to authenticated;
grant execute on function public.claim_prekey_bundles(uuid) to authenticated;
