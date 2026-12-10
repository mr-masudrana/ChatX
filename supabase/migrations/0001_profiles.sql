-- ChatX Phase 2: profiles, username, trigger, and Row Level Security (RLS)
-- Run this ONCE in Supabase Dashboard > SQL Editor (Run all).
-- Safe to re-run: most statements use "if not exists" or "create or replace".

-- 1. Profiles table (one row per auth user)
create table if not exists public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  username text unique,
  display_name text not null default '' check (char_length(display_name) <= 50),
  bio text not null default '' check (char_length(bio) <= 140),
  avatar_url text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint username_format check (username is null or username ~ '^[a-z0-9_]{3,20}$')
);

-- Fast prefix search for "username starts with ..." queries
create index if not exists profiles_username_prefix_idx
  on public.profiles (username text_pattern_ops);

-- 2. Create a profile automatically when a new auth user is created.
-- The display name comes from the sign-up metadata sent by the app.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.profiles (id, display_name)
  values (new.id, left(coalesce(new.raw_user_meta_data->>'display_name', ''), 50))
  on conflict (id) do nothing;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- 3. Keep updated_at current
create or replace function public.set_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

drop trigger if exists profiles_set_updated_at on public.profiles;
create trigger profiles_set_updated_at
  before update on public.profiles
  for each row execute function public.set_updated_at();

-- 4. Backfill profiles for users who signed up before this migration
insert into public.profiles (id, display_name)
select u.id, left(coalesce(u.raw_user_meta_data->>'display_name', ''), 50)
from auth.users u
on conflict (id) do nothing;

-- 5. Row Level Security
alter table public.profiles enable row level security;

-- Remove default access, then grant only what the app needs
revoke all on public.profiles from anon;
revoke all on public.profiles from authenticated;
grant select on public.profiles to authenticated;
-- Users may change only these columns. id, created_at and updated_at stay protected.
grant update (username, display_name, bio, avatar_url) on public.profiles to authenticated;

drop policy if exists "Authenticated users can read profiles" on public.profiles;
create policy "Authenticated users can read profiles"
  on public.profiles for select
  to authenticated
  using (true);

drop policy if exists "Users can update only their own profile" on public.profiles;
create policy "Users can update only their own profile"
  on public.profiles for update
  to authenticated
  using (auth.uid() = id)
  with check (auth.uid() = id);

-- No insert or delete policy: profiles are created only by the trigger
-- and removed only when the auth user is deleted.

-- 6. Verification (optional, run separately)
-- select id, username, display_name from public.profiles limit 5;
-- select policyname, cmd from pg_policies where tablename = 'profiles';
