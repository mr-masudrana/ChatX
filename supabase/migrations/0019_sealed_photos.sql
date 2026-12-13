-- ChatX Phase 8 (step A): photos are encrypted on the device before upload.
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0018. Safe to re-run.
-- Sealed photos are uploaded as opaque bytes (application/octet-stream). The photo key travels
-- inside the end-to-end encrypted message text, so the server never sees it.
update storage.buckets
set allowed_mime_types = array[
      'image/jpeg',
      'application/octet-stream',
      'video/mp4',
      'audio/mp4',
      'audio/mpeg',
      'application/pdf',
      'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
      'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
      'text/plain'
    ]
where id = 'attachments';
