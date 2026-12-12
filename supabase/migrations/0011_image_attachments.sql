-- ChatX Phase 4 (step 1): image attachments, plaintext-first
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0010. Safe to re-run.
-- Requires the "attachments" bucket from 0005.
-- NOTE: images are stored unencrypted until Phase 8 (E2EE) is added.

-- 1. Columns on messages
alter table public.messages add column if not exists attachment_path text;
alter table public.messages add column if not exists attachment_mime text;

grant insert (attachment_path, attachment_mime) on public.messages to authenticated;

-- 2. An attachment must live in the same conversation as its message:
-- the first folder of the path is the conversation id.
drop policy if exists "Members can send messages as themselves" on public.messages;
create policy "Members can send messages as themselves"
  on public.messages for insert to authenticated
  with check (
    sender_id = auth.uid()
    and public.is_member(messages.conversation_id)
    and (
      messages.reply_to_id is null
      or exists (
        select 1 from public.messages parent
        where parent.id = messages.reply_to_id
          and parent.conversation_id = messages.conversation_id
      )
    )
    and (
      messages.attachment_path is null
      or split_part(messages.attachment_path, '/', 1) = messages.conversation_id::text
    )
  );
