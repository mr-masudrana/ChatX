-- ChatX Phase 4 (video, audio, voice, documents), plaintext-first
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0014. Safe to re-run.
-- Still unencrypted until Phase 8 (E2EE).

-- 1. Original file name, shown for documents and audio
alter table public.messages add column if not exists attachment_name text;
grant insert (attachment_name) on public.messages to authenticated;

alter table public.messages drop constraint if exists messages_attachment_name_len;
alter table public.messages add constraint messages_attachment_name_len
  check (attachment_name is null or char_length(attachment_name) <= 255);

-- 2. Allowed file types and size: images stay JPEG-only (set in 0013 via the app), plus
--    video, audio (incl. voice notes), PDF, Word, Excel and plain text. Limit 50 MB.
update storage.buckets
set allowed_mime_types = array[
      'image/jpeg',
      'video/mp4',
      'audio/mp4',
      'audio/mpeg',
      'application/pdf',
      'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
      'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
      'text/plain'
    ],
    file_size_limit = 52428800
where id = 'attachments';
