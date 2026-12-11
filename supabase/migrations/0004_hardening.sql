-- ChatX hardening: race-free direct conversations, membership index,
-- and profile privacy (no bulk reading of all profiles).
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0003_chat_list_realtime.sql.
-- Safe to re-run.

-- 1. Index for "which conversations does this user belong to" lookups.
create index if not exists conversation_members_user_idx
  on public.conversation_members (user_id);

-- 2. get_or_create_direct_conversation without the duplicate-conversation race.
-- An advisory lock on the (sorted) user pair serializes concurrent calls for the same pair.
create or replace function public.get_or_create_direct_conversation(other_user uuid)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  me uuid := auth.uid();
  conv uuid;
begin
  if me is null then
    raise exception 'Not signed in';
  end if;
  if other_user = me then
    raise exception 'Cannot start a chat with yourself';
  end if;
  if not exists (select 1 from public.profiles p where p.id = other_user) then
    raise exception 'User not found';
  end if;

  perform pg_advisory_xact_lock(
    hashtextextended(least(me::text, other_user::text) || ':' || greatest(me::text, other_user::text), 0)
  );

  select cm1.conversation_id into conv
  from public.conversation_members cm1
  join public.conversation_members cm2
    on cm2.conversation_id = cm1.conversation_id and cm2.user_id = other_user
  where cm1.user_id = me
    and (select count(*) from public.conversation_members x
         where x.conversation_id = cm1.conversation_id) = 2
  limit 1;

  if conv is null then
    insert into public.conversations (created_by) values (me) returning id into conv;
    insert into public.conversation_members (conversation_id, user_id)
    values (conv, me), (conv, other_user);
  end if;

  return conv;
end;
$$;

revoke all on function public.get_or_create_direct_conversation(uuid) from public, anon;
grant execute on function public.get_or_create_direct_conversation(uuid) to authenticated;

-- 3. Profile privacy.
-- Before: every signed-in user could read every profile (easy to enumerate).
-- After: you can read your own profile and the profiles of people you share a
-- conversation with. Finding new people goes through search_profiles() below.
create or replace function public.shares_conversation_with(other uuid)
returns boolean
language sql
security definer
stable
set search_path = public
as $$
  select exists (
    select 1
    from public.conversation_members a
    join public.conversation_members b on b.conversation_id = a.conversation_id
    where a.user_id = auth.uid() and b.user_id = other
  );
$$;

revoke all on function public.shares_conversation_with(uuid) from public, anon;
grant execute on function public.shares_conversation_with(uuid) to authenticated;

drop policy if exists "Authenticated users can read profiles" on public.profiles;
drop policy if exists "Users can read own and chat-partner profiles" on public.profiles;
create policy "Users can read own and chat-partner profiles"
  on public.profiles for select
  to authenticated
  using (id = auth.uid() or public.shares_conversation_with(id));

-- 4. Username search: prefix only, 3-20 characters, max 20 results.
-- LIKE wildcards in the input are escaped, so "_" and "%" match literally.
create or replace function public.search_profiles(prefix text)
returns table (
  id uuid,
  username text,
  display_name text,
  bio text,
  avatar_url text
)
language sql
security definer
stable
set search_path = public
as $$
  select p.id, p.username, p.display_name, p.bio, p.avatar_url
  from public.profiles p
  where auth.uid() is not null
    and char_length(prefix) between 3 and 20
    and p.id <> auth.uid()
    and p.username is not null
    and p.username like
        replace(replace(replace(lower(prefix), '\', '\\'), '%', '\%'), '_', '\_') || '%'
  order by p.username
  limit 20;
$$;

revoke all on function public.search_profiles(text) from public, anon;
grant execute on function public.search_profiles(text) to authenticated;

-- 5. Verification (optional, run separately)
-- select policyname, cmd from pg_policies where tablename = 'profiles';
-- select * from public.search_profiles('abc');
