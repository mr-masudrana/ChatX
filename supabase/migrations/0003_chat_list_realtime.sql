-- ChatX Phase 3 (step 2): chat list and realtime message updates
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0002_messaging.sql.

-- 1. Chat list for the signed-in user: one row per conversation, with the other
-- person's profile and the latest message. Security definer, but the joins
-- only return conversations where the caller is a member.
create or replace function public.list_my_conversations()
returns table (
  conversation_id uuid,
  other_user_id uuid,
  other_display_name text,
  other_username text,
  last_body text,
  last_at timestamptz
)
language sql
security definer
stable
set search_path = public
as $$
  select
    c.id,
    p.id,
    p.display_name,
    p.username,
    lm.body,
    lm.created_at
  from public.conversations c
  join public.conversation_members me
    on me.conversation_id = c.id and me.user_id = auth.uid()
  join public.conversation_members other
    on other.conversation_id = c.id and other.user_id <> auth.uid()
  join public.profiles p
    on p.id = other.user_id
  left join lateral (
    select m.body, m.created_at
    from public.messages m
    where m.conversation_id = c.id
    order by m.created_at desc
    limit 1
  ) lm on true
  order by coalesce(lm.created_at, c.created_at) desc;
$$;

revoke all on function public.list_my_conversations() from public, anon;
grant execute on function public.list_my_conversations() to authenticated;

-- 2. Realtime: publish INSERT events for messages.
-- Realtime still respects RLS, so users only receive messages they can read.
do $$
begin
  alter publication supabase_realtime add table public.messages;
exception
  when duplicate_object then null;  -- already added
end
$$;
