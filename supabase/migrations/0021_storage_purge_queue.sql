-- ChatX Phase 8 (step C-2): remove encrypted files from Storage after their messages are gone.
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0020. Safe to re-run.
-- Storage files cannot be deleted with SQL. The purge records their paths in a queue, and the
-- purge-storage Edge Function removes them through the Storage API.

create table if not exists public.storage_purge_queue (
  path text primary key,
  queued_at timestamptz not null default now()
);

-- Only the server-side function (service role) may read or change the queue
alter table public.storage_purge_queue enable row level security;
revoke all on public.storage_purge_queue from anon, authenticated;

create or replace function public.purge_delivered_messages()
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  removed integer;
begin
  -- 1. Queue the files of messages about to be removed
  insert into public.storage_purge_queue (path)
  select m.attachment_path
  from public.messages m
  where m.attachment_path is not null
    and (
          exists (
            select 1 from public.conversation_read_state crs
            where crs.conversation_id = m.conversation_id
              and crs.user_id <> m.sender_id
              and crs.delivered_up_to >= m.created_at
          )
       or m.created_at < now() - interval '30 days'
        )
  on conflict (path) do nothing;

  -- 2. Remove the message rows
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
