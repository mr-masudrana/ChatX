-- ChatX Phase 8 (step C): remove message payloads from the server once they are delivered.
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0019. Run section 1 first.
-- Section 3 deletes OLD plaintext messages and files. Run it only after the new app version is
-- installed on both phones and an encrypted message works in both directions.

-- 1. Purge function
-- A message is removed when the other person's device has saved it (delivered_up_to, reported by
-- the app after local storage), or when it is older than 30 days and was never delivered.
-- Storage files of removed messages are removed at the same time.
create or replace function public.purge_delivered_messages()
returns integer
language plpgsql
security definer
set search_path = public, storage
as $$
declare
  removed integer;
begin
  create temporary table if not exists purge_victims (id uuid, attachment_path text) on commit drop;
  delete from purge_victims;

  insert into purge_victims (id, attachment_path)
  select m.id, m.attachment_path
  from public.messages m
  where exists (
          select 1 from public.conversation_read_state crs
          where crs.conversation_id = m.conversation_id
            and crs.user_id <> m.sender_id
            and crs.delivered_up_to >= m.created_at
        )
     or m.created_at < now() - interval '30 days';

  delete from storage.objects o
  using purge_victims v
  where o.bucket_id = 'attachments' and o.name = v.attachment_path;

  delete from public.messages m
  using purge_victims v
  where m.id = v.id;
  get diagnostics removed = row_count;
  return removed;
end;
$$;

revoke all on function public.purge_delivered_messages() from public, anon, authenticated;

-- 2. Schedule it every 10 minutes (needs the pg_cron extension: enable it in
-- Dashboard > Database > Extensions if this line reports that the extension is missing)
create extension if not exists pg_cron;
select cron.schedule('chatx-purge-delivered', '*/10 * * * *', $$select public.purge_delivered_messages();$$);

-- 3. ONE-TIME CLEANUP OF OLD PLAINTEXT (run only after the checks above)
-- Sealed files are stored as application/octet-stream. Anything else is old plaintext.
delete from storage.objects
where bucket_id = 'attachments'
  and coalesce(metadata->>'mimetype', '') <> 'application/octet-stream';

delete from public.messages
where body not like 'e2ee1:%'
  and (attachment_path is null or attachment_mime is distinct from 'application/octet-stream');

-- Check: remaining messages should all be encrypted text or sealed files
-- select count(*) filter (where body like 'e2ee1:%') as encrypted, count(*) as total from public.messages;
