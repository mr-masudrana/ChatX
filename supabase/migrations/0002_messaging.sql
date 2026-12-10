-- ChatX Phase 3 (step 1): one-to-one conversations and plaintext messages
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0001_profiles.sql.
-- NOTE: messages are stored as plaintext for now. E2EE and delivery-based
-- payload deletion are planned for Phase 8.

-- 1. Tables
create table if not exists public.conversations (
  id uuid primary key default gen_random_uuid(),
  created_by uuid not null references auth.users (id) on delete cascade,
  created_at timestamptz not null default now()
);

create table if not exists public.conversation_members (
  conversation_id uuid not null references public.conversations (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (conversation_id, user_id)
);

create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations (id) on delete cascade,
  sender_id uuid not null references auth.users (id) on delete cascade,
  body text not null check (char_length(body) between 1 and 4000),
  created_at timestamptz not null default now()
);

create index if not exists messages_conversation_time_idx
  on public.messages (conversation_id, created_at);

-- 2. Membership check. SECURITY DEFINER avoids recursive RLS between tables.
create or replace function public.is_member(conv uuid)
returns boolean
language sql
security definer
stable
set search_path = public
as $$
  select exists (
    select 1 from public.conversation_members m
    where m.conversation_id = conv and m.user_id = auth.uid()
  );
$$;

-- 3. Get or create a one-to-one conversation with another user.
-- Runs as the function owner so the client never inserts into membership tables directly.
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

  -- Reuse an existing 2-person conversation between the two users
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

-- 4. Row Level Security
alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;

revoke all on public.conversations from anon, authenticated;
revoke all on public.conversation_members from anon, authenticated;
revoke all on public.messages from anon, authenticated;

grant select on public.conversations to authenticated;
grant select on public.conversation_members to authenticated;
grant select on public.messages to authenticated;
grant insert (conversation_id, sender_id, body) on public.messages to authenticated;

drop policy if exists "Members can read their conversations" on public.conversations;
create policy "Members can read their conversations"
  on public.conversations for select to authenticated
  using (public.is_member(id));

drop policy if exists "Members can read membership of their conversations" on public.conversation_members;
create policy "Members can read membership of their conversations"
  on public.conversation_members for select to authenticated
  using (public.is_member(conversation_id));

drop policy if exists "Members can read messages" on public.messages;
create policy "Members can read messages"
  on public.messages for select to authenticated
  using (public.is_member(conversation_id));

drop policy if exists "Members can send messages as themselves" on public.messages;
create policy "Members can send messages as themselves"
  on public.messages for insert to authenticated
  with check (sender_id = auth.uid() and public.is_member(conversation_id));

-- No update or delete policies yet. Edit and delete come in a later step.

-- 5. Verification (optional)
-- select policyname, cmd, tablename from pg_policies where tablename in ('messages','conversations','conversation_members');
