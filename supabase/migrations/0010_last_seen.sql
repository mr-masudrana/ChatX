-- ChatX: last seen (for the chat header)
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0009. Safe to re-run.
-- The app updates last_seen_at while a chat is open. Only chat partners can read it,
-- because profiles are already readable only by yourself and your chat partners.

alter table public.profiles add column if not exists last_seen_at timestamptz;
grant select (last_seen_at) on public.profiles to authenticated;

-- Users update only their own last_seen_at, through this function
create or replace function public.touch_last_seen()
returns void
language sql
security definer
set search_path = public
as $$
  update public.profiles set last_seen_at = now() where id = auth.uid();
$$;

revoke all on function public.touch_last_seen() from public, anon;
grant execute on function public.touch_last_seen() to authenticated;
