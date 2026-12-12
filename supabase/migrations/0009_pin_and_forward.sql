-- ChatX Phase 3 (pin and forward)
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0008. Safe to re-run.

-- 1. Columns
alter table public.messages add column if not exists pinned_at timestamptz;
alter table public.messages add column if not exists is_forwarded boolean not null default false;

-- Clients may now mark a new message as forwarded
grant insert (conversation_id, sender_id, body, reply_to_id, is_forwarded) on public.messages to authenticated;

-- 2. Pin or unpin any message in a conversation you belong to.
-- Done through a function, so members other than the sender can pin without
-- getting general update rights on the row.
create or replace function public.set_message_pinned(msg uuid, pinned boolean)
returns public.messages
language plpgsql
security definer
set search_path = public
as $$
declare
  result public.messages;
begin
  select * into result from public.messages where id = msg;
  if not found or not public.is_member(result.conversation_id) or result.deleted_at is not null then
    raise exception 'Cannot pin this message';
  end if;

  update public.messages
  set pinned_at = case when pinned then now() else null end
  where id = msg
  returning * into result;

  return result;
end;
$$;

revoke all on function public.set_message_pinned(uuid, boolean) from public, anon;
grant execute on function public.set_message_pinned(uuid, boolean) to authenticated;
