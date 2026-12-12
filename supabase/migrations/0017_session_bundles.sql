-- ChatX Phase 8 (step 2b-1): registration ids in key bundles
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0016. Safe to re-run.
-- A session needs the remote device's registration id, so it is published and returned here.

alter table public.user_devices add column if not exists registration_id integer;

-- Publish: accepts an optional registration id (older app versions simply omit it)
drop function if exists public.publish_device_keys(uuid, text, integer, text, text, jsonb);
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
begin
  if me is null then
    raise exception 'Not signed in';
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

-- Claim: now also returns the registration id
drop function if exists public.claim_prekey_bundles(uuid);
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

  for d in
    select ud.* from public.user_devices ud where ud.user_id = p_user_id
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

revoke all on function public.publish_device_keys(uuid, text, integer, text, text, jsonb, integer) from public, anon;
revoke all on function public.claim_prekey_bundles(uuid) from public, anon;
grant execute on function public.publish_device_keys(uuid, text, integer, text, text, jsonb, integer) to authenticated;
grant execute on function public.claim_prekey_bundles(uuid) to authenticated;
