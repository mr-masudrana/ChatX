-- ChatX Phase 8 (step C): remove message rows from the server once they are delivered.
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0019. Safe to re-run.
-- NOTE: Supabase does not allow SQL to delete from storage tables. Storage files are removed
-- through the Storage API (planned as a scheduled Edge Function), not here.

-- 1. Purge function (messages only)
-- A message is removed when the other person's device has saved it (delivered_up_to, reported by
-- the app after local storage), or when it is older than 30 days and was never delivered.
create or replace function public.purge_delivered_messages()
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  removed integer;
begin
  delete from public.messages m
  where exists (
          select 1 from public.conversation_read_state crs
          where crs.conversation_id = m.conversation_id
            and crs.user_id <> m.sender_id
            and crs.delivered_up_to >= m.created_at
        )
     or m.created_at < now() - interval '30 days';
  get diagnostics removed = row_count;
  return removed;
end;
$$;

revoke all on function public.purge_delivered_messages() from public, anon, authenticated;

-- 2. Schedule it every 10 minutes (needs the pg_cron extension)
create extension if not exists pg_cron;
select cron.schedule('chatx-purge-delivered', '*/10 * * * *', $$select public.purge_delivered_messages();$$);

-- 3. ONE-TIME CLEANUP OF OLD PLAINTEXT MESSAGES (run only after the new app is verified on both phones)
-- Keeps encrypted text and sealed files. Old plaintext FILES must be deleted from the Storage
-- dashboard (or the Storage API), not here.
delete from public.messages
where body not like 'e2ee1:%'
  and (attachment_path is null or attachment_mime is distinct from 'application/octet-stream');
