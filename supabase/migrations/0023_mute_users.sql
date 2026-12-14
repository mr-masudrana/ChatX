-- ChatX: mute a user (their chats stop sending you notifications).
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0022. Safe to re-run.
-- Muting is one-way: if you mute someone, you stop getting their notifications.
-- The other person is not told.
create table if not exists public.muted_users (
  user_id uuid not null references auth.users (id) on delete cascade,
  muted_user_id uuid not null references auth.users (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, muted_user_id)
);

alter table public.muted_users enable row level security;
revoke all on public.muted_users from anon, authenticated;
grant select, insert, delete on public.muted_users to authenticated;

-- Each user manages only their own mute list
drop policy if exists "Users manage their own mutes" on public.muted_users;
create policy "Users manage their own mutes"
  on public.muted_users for all to authenticated
  using (user_id = auth.uid())
  with check (user_id = auth.uid());
