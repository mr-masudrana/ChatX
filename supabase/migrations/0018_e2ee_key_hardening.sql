-- ChatX Phase 8 (step 2c): key directory hardening
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0017. Safe to re-run.
--
-- 1. Reinstall / lost keys: when a device publishes a NEW identity key, its old one-time
--    pre-keys are deleted. Before, they stayed (insert ... do nothing) and no longer matched
--    the private keys on the device, so the first message to a reinstalled user failed.
--    Other devices of the same user are removed too (the app supports one device per user for
--    now); otherwise senders could be handed a stale device's bundle.
-- 2. Pre-key bundles and identity keys are only given to users who share a chat with the owner.
-- 3. Bundle claims are rate limited (10 per hour per pair), so nobody can use up another
--    person's one-time pre-keys.
-- 4. Pre-key top-up: my_prekey_count() tells the app when to publish a new batch.

-- ---------- helpers ----------

create table if not exists public.prekey_claims (
  claimer uuid not null references auth.users (id) on delete cascade,
  target uuid not null references auth.users (id) on delete cascade,
  claimed_at timestamptz not null default now()
);
create index if not exists prekey_claims_pair_idx on public.prekey_claims (claimer, target, claimed_at);
create index if not exists prekey_claims_time_idx on public.prekey_claims (claimed_at);
alter table public.prekey_claims enable row level security;
revoke all on public.prekey_claims from anon, authenticated;

create or replace function public.shares_conversation(a uuid, b uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1
    from public.conversation_members x
    join public.conversation_members y on y.conversation_id = x.conversation_id
    where x.user_id = a and y.user_id = b
  );
$$;
revoke all on function public.shares_conversation(uuid, uuid) from public, anon, authenticated;

-- ---------- publish: wipe stale one-time keys when the identity changes ----------

create or replace function public.publish_device_keys(
  p_device_id uuid,
  p_identity_key text,
  p_signed_prekey_id integer,
  p_signed_prekey text,
  p_signed_prekey_signature text,
  p_one_time_prekeys jsonb,
  p_registration_id integer default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  me uuid := auth.uid();
  old_identity text;
begin
  if me is null then
    raise exception 'Not signed in';
  end if;
  if jsonb_typeof(p_one_time_prekeys) is distinct from 'array'
     or jsonb_array_length(p_one_time_prekeys) > 200 then
    raise exception 'Invalid pre-key batch';
  end if;

  -- One device per user for now (cascade removes that device's one-time keys).
  delete from public.user_devices where user_id = me and device_id <> p_device_id;

  select ud.identity_key into old_identity
  from public.user_devices ud
  where ud.user_id = me and ud.device_id = p_device_id;

  if old_identity is not null and old_identity <> p_identity_key then
    delete from public.one_time_prekeys where user_id = me and device_id = p_device_id;
  end if;

  insert into public.user_devices (user_id, device_id, identity_key, signed_prekey_id,
                                   signed_prekey, signed_prekey_signature, registration_id)
  values (me, p_device_id, p_identity_key, p_signed_prekey_id,
          p_signed_prekey, p_signed_prekey_signature, p_registration_id)
  on conflict (user_id, device_id) do update
    set identity_key = excluded.identity_key,
        signed_prekey_id = excluded.signed_prekey_id,
        signed_prekey = excluded.signed_prekey,
        signed_prekey_signature = excluded.signed_prekey_signature,
        registration_id = coalesce(excluded.registration_id, public.user_devices.registration_id),
        updated_at = now();

  insert into public.one_time_prekeys (user_id, device_id, key_id, public_key)
  select me, p_device_id, (k->>'id')::integer, k->>'key'
  from jsonb_array_elements(p_one_time_prekeys) as k
  on conflict (user_id, device_id, key_id) do nothing;
end;
$$;

-- ---------- claim: only for chat partners, rate limited ----------

create or replace function public.claim_prekey_bundles(p_user_id uuid)
returns table (
  device_id uuid,
  registration_id integer,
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
  if not public.shares_conversation(me, p_user_id) then
    raise exception 'No chat with this user';
  end if;

  delete from public.prekey_claims where claimed_at < now() - interval '1 day';
  if (select count(*) from public.prekey_claims c
      where c.claimer = me and c.target = p_user_id
        and c.claimed_at > now() - interval '1 hour') >= 10 then
    raise exception 'Too many requests';
  end if;
  insert into public.prekey_claims (claimer, target) values (me, p_user_id);

  for d in
    select ud.* from public.user_devices ud
    where ud.user_id = p_user_id
    order by ud.created_at, ud.device_id
    limit 1
  loop
    otk := null;
    select o.* into otk
    from public.one_time_prekeys o
    where o.user_id = p_user_id and o.device_id = d.device_id and o.claimed_at is null
    order by o.key_id
    limit 1
    for update skip locked;

    if otk.key_id is not null then
      update public.one_time_prekeys o
      set claimed_at = now()
      where o.user_id = p_user_id and o.device_id = d.device_id and o.key_id = otk.key_id;
    end if;

    return query select
      d.device_id,
      d.registration_id,
      d.identity_key,
      d.signed_prekey_id,
      d.signed_prekey,
      d.signed_prekey_signature,
      otk.key_id,
      otk.public_key;
  end loop;
end;
$$;

-- ---------- the contact's current identity key (does not use up a pre-key) ----------

create or replace function public.peer_identity_key(p_user_id uuid)
returns table (identity_key text)
language plpgsql
stable
security definer
set search_path = public
as $$
declare
  me uuid := auth.uid();
begin
  if me is null then
    raise exception 'Not signed in';
  end if;
  if not public.shares_conversation(me, p_user_id) then
    raise exception 'No chat with this user';
  end if;
  return query
    select ud.identity_key
    from public.user_devices ud
    where ud.user_id = p_user_id
    order by ud.created_at, ud.device_id
    limit 1;
end;
$$;

-- ---------- how many unused one-time keys this device still has on the server ----------

create or replace function public.my_prekey_count(p_device_id uuid)
returns table (available integer)
language sql
stable
security definer
set search_path = public
as $$
  select count(*)::integer
  from public.one_time_prekeys o
  where o.user_id = auth.uid() and o.device_id = p_device_id and o.claimed_at is null;
$$;

-- ---------- grants ----------

revoke all on function public.publish_device_keys(uuid, text, integer, text, text, jsonb, integer) from public, anon;
revoke all on function public.claim_prekey_bundles(uuid) from public, anon;
revoke all on function public.peer_identity_key(uuid) from public, anon;
revoke all on function public.my_prekey_count(uuid) from public, anon;
grant execute on function public.publish_device_keys(uuid, text, integer, text, text, jsonb, integer) to authenticated;
grant execute on function public.claim_prekey_bundles(uuid) to authenticated;
grant execute on function public.peer_identity_key(uuid) to authenticated;
grant execute on function public.my_prekey_count(uuid) to authenticated;
