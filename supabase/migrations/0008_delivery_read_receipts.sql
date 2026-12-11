-- ChatX Phase 3 (delivery and read receipts)
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0007. Safe to re-run.
--
-- Design: one row per (conversation, user) holding two cursors:
--   delivered_up_to  the newest message this user's device has SAVED locally
--   read_up_to       the newest message this user has SEEN with the chat open
-- A message is "delivered" to the other person once their delivered_up_to >= its created_at.
-- Cursors only move forward (greatest), so late or duplicate acks are harmless.

-- 1. Table
create table if not exists public.conversation_read_state (
  conversation_id uuid not null references public.conversations (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  delivered_up_to timestamptz,
  read_up_to timestamptz,
  updated_at timestamptz not null default now(),
  primary key (conversation_id, user_id)
);

alter table public.conversation_read_state enable row level security;
revoke all on public.conversation_read_state from anon, authenticated;
grant select on public.conversation_read_state to authenticated;

drop policy if exists "Members can read receipts" on public.conversation_read_state;
create policy "Members can read receipts"
  on public.conversation_read_state for select to authenticated
  using (public.is_member(conversation_id));

-- 2. Writes only through these functions, which always use the caller's own id
create or replace function public.mark_delivered(conv uuid, up_to timestamptz)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  me uuid := auth.uid();
begin
  if me is null or not public.is_member(conv) then
    raise exception 'Not a member of this conversation';
  end if;

  insert into public.conversation_read_state (conversation_id, user_id, delivered_up_to)
  values (conv, me, up_to)
  on conflict (conversation_id, user_id) do update
    set delivered_up_to = greatest(
          coalesce(public.conversation_read_state.delivered_up_to, '-infinity'::timestamptz),
          excluded.delivered_up_to),
        updated_at = now();
end;
$$;

create or replace function public.mark_read(conv uuid, up_to timestamptz)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  me uuid := auth.uid();
begin
  if me is null or not public.is_member(conv) then
    raise exception 'Not a member of this conversation';
  end if;

  -- Reading implies delivery, so both cursors move together
  insert into public.conversation_read_state (conversation_id, user_id, delivered_up_to, read_up_to)
  values (conv, me, up_to, up_to)
  on conflict (conversation_id, user_id) do update
    set read_up_to = greatest(
          coalesce(public.conversation_read_state.read_up_to, '-infinity'::timestamptz),
          excluded.read_up_to),
        delivered_up_to = greatest(
          coalesce(public.conversation_read_state.delivered_up_to, '-infinity'::timestamptz),
          excluded.delivered_up_to),
        updated_at = now();
end;
$$;

revoke all on function public.mark_delivered(uuid, timestamptz) from public, anon;
revoke all on function public.mark_read(uuid, timestamptz) from public, anon;
grant execute on function public.mark_delivered(uuid, timestamptz) to authenticated;
grant execute on function public.mark_read(uuid, timestamptz) to authenticated;

-- 3. Realtime: the sender's screen updates when the other person's cursor moves
alter table public.conversation_read_state replica identity full;

do $$
begin
  alter publication supabase_realtime add table public.conversation_read_state;
exception
  when duplicate_object then null;
end
$$;
