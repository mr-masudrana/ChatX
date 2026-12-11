-- ChatX Phase 3 (edit and delete for everyone)
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0005. Safe to re-run.

-- 1. New columns
alter table public.messages add column if not exists edited_at timestamptz;
alter table public.messages add column if not exists deleted_at timestamptz;

-- 2. A deleted message keeps its row but has an empty body.
-- Replace the old check (body must be 1-4000 chars) with one that allows 0.
alter table public.messages drop constraint if exists messages_body_check;
alter table public.messages add constraint messages_body_check
  check (char_length(body) between 0 and 4000);

-- 3. Realtime needs the full old row to filter UPDATE events on conversation_id.
alter table public.messages replica identity full;

-- 4. Sender may change only body, edited_at and deleted_at, and only while not deleted.
grant update (body, edited_at, deleted_at) on public.messages to authenticated;

drop policy if exists "Senders can edit or delete their own messages" on public.messages;
create policy "Senders can edit or delete their own messages"
  on public.messages for update to authenticated
  using (sender_id = auth.uid() and deleted_at is null and public.is_member(conversation_id))
  with check (sender_id = auth.uid() and public.is_member(conversation_id));
