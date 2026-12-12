-- ChatX: profile pictures
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0013. Safe to re-run.
--
-- Pictures live in a private bucket, one folder per user:  <user_id>/<timestamp>.jpg
-- The path is saved in profiles.avatar_url (that column already exists and is already writable
-- by its owner). Only you and people you share a chat with can open your picture.

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('avatars', 'avatars', false, 2097152, array['image/jpeg'])   -- 2 MB, JPEG only
on conflict (id) do update
  set public = false,
      file_size_limit = 2097152,
      allowed_mime_types = array['image/jpeg'];

drop policy if exists "Avatars: owner and chat partners can read" on storage.objects;
create policy "Avatars: owner and chat partners can read"
  on storage.objects for select to authenticated
  using (
    bucket_id = 'avatars'
    and (
      (storage.foldername(name))[1] = auth.uid()::text
      or public.shares_conversation_with(((storage.foldername(name))[1])::uuid)
    )
  );

drop policy if exists "Avatars: owner can upload" on storage.objects;
create policy "Avatars: owner can upload"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  );

drop policy if exists "Avatars: owner can delete" on storage.objects;
create policy "Avatars: owner can delete"
  on storage.objects for delete to authenticated
  using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  );
