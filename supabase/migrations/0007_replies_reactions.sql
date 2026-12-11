-- ChatX Phase 3 (replies and reactions)
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0006. Safe to re-run.

-- 1. Replies: a message may point to the message it answers (same conversation only)
alter table public.messages
  add column if not exists reply_to_id uuid references public.messages (id) on delete set null;

drop policy if exists "Members can send messages as themselves" on public.messages;
create policy "Members can send messages as themselves"
  on public.messages for insert to authenticated
  with check (
    sender_id = auth.uid()
    and public.is_member(conversation_id)
    and (
      reply_to_id is null
      or exists (
        select 1 from public.messages p
        where p.id = reply_to_id and p.conversation_id = conversation_id
      )
    )
  );

grant insert (conversation_id, sender_id, body, reply_to_id) on public.messages to authenticated;

-- 2. Reactions: one row per (message, user, emoji)
create table if not exists public.message_reactions (
  message_id uuid not null references public.messages (id) on delete cascade,
  conversation_id uuid not null references public.conversations (id) on delete cascade,
  user_id uuid not null references auth.users (id) on delete cascade,
  emoji text not null check (char_length(emoji) between 1 and 16),
  created_at timestamptz not null default now(),
  primary key (message_id, user_id, emoji)
);

create index if not exists message_reactions_conversation_idx
  on public.message_reactions (conversation_id);

alter table public.message_reactions enable row level security;
revoke all on public.message_reactions from anon, authenticated;
grant select, delete on public.message_reactions to authenticated;
grant insert (message_id, conversation_id, user_id, emoji) on public.message_reactions to authenticated;

drop policy if exists "Members can read reactions" on public.message_reactions;
create policy "Members can read reactions"
  on public.message_reactions for select to authenticated
  using (public.is_member(conversation_id));

drop policy if exists "Members can add their own reactions" on public.message_reactions;
create policy "Members can add their own reactions"
  on public.message_reactions for insert to authenticated
  with check (user_id = auth.uid() and public.is_member(conversation_id));

drop policy if exists "Users can remove their own reactions" on public.message_reactions;
create policy "Users can remove their own reactions"
  on public.message_reactions for delete to authenticated
  using (user_id = auth.uid());

-- 3. Realtime: full old rows so DELETE events can be filtered by conversation_id
alter table public.message_reactions replica identity full;

do $$
begin
  alter publication supabase_realtime add table public.message_reactions;
exception
  when duplicate_object then null;
end
$$;
