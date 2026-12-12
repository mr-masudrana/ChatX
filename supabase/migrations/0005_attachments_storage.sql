-- ChatX: private storage bucket for attachments (images, video, audio, voice, files).
-- NOTE: files are stored as PLAIN images for now. Encryption on the device comes with the E2EE
-- phase (see the README). Until then, do not describe attachments as end-to-end encrypted.
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0004. Safe to re-run.
--
-- Object path convention:  <conversation_id>/<random-uuid>   (no extension, no original filename)
-- Only members of that conversation can upload, download or delete.
-- Retention (30 days) is NOT handled here: see the README, "Retention" section.

insert into storage.buckets (id, name, public, file_size_limit)
values ('attachments', 'attachments', false, 52428800)   -- 50 MB (Supabase free-plan per-file ceiling)
on conflict (id) do update
  set public = false,
      file_size_limit = excluded.file_size_limit;

-- Extracts the conversation id from the first path segment; NULL if it is not a UUID.
create or replace function public.attachment_conversation(object_name text)
returns uuid
language sql
stable
set search_path = public
as $$
  select case
    when (storage.foldername(object_name))[1]
         ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    then ((storage.foldername(object_name))[1])::uuid
    else null
  end;
$$;

drop policy if exists "Members can upload attachments" on storage.objects;
create policy "Members can upload attachments"
  on storage.objects for insert
  to authenticated
  with check (
    bucket_id = 'attachments'
    and public.is_member(public.attachment_conversation(name))
  );

drop policy if exists "Members can read attachments" on storage.objects;
create policy "Members can read attachments"
  on storage.objects for select
  to authenticated
  using (
    bucket_id = 'attachments'
    and public.is_member(public.attachment_conversation(name))
  );

-- Any member may delete: the recipient removes the blob after downloading it,
-- and the sender can delete an upload that was never delivered.
drop policy if exists "Members can delete attachments" on storage.objects;
create policy "Members can delete attachments"
  on storage.objects for delete
  to authenticated
  using (
    bucket_id = 'attachments'
    and public.is_member(public.attachment_conversation(name))
  );

-- No UPDATE policy on purpose: attachments are write-once.
