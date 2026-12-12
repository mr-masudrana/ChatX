-- ChatX: real "delete for everyone" and idempotent sending
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0011. Safe to re-run.
--
-- 1. Clients may now choose the message id, so a retried send can never create a duplicate:
--    the second insert hits the primary key and the app fetches the stored row instead.
grant insert (id) on public.messages to authenticated;

-- 2. Delete for everyone goes through a function, so the server itself clears everything that
--    identifies the content: text, attachment reference and pin. The app then removes the
--    file from the "attachments" bucket using the storage API.
create or replace function public.delete_message(msg uuid)
returns public.messages
language plpgsql
security definer
set search_path = public
as $$
declare
  result public.messages;
begin
  update public.messages
  set body = '',
      deleted_at = now(),
      attachment_path = null,
      attachment_mime = null,
      pinned_at = null
  where id = msg
    and sender_id = auth.uid()
    and deleted_at is null
    and public.is_member(conversation_id)
  returning * into result;

  if not found then
    raise exception 'Cannot delete this message';
  end if;

  return result;
end;
$$;

revoke all on function public.delete_message(uuid) from public, anon;
grant execute on function public.delete_message(uuid) to authenticated;

-- 3. Deleting is no longer a plain column update. Editing text still is.
revoke update (deleted_at) on public.messages from authenticated;
