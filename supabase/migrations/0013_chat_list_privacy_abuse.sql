-- ChatX: richer chat list, last-seen privacy, block / report, send rate limit, upload limits
-- Run ONCE in Supabase Dashboard > SQL Editor, after 0012. Safe to re-run.

-- 1. Chat list: also say whether the last message is a photo or deleted, and count unread messages.
drop function if exists public.list_my_conversations();
create function public.list_my_conversations()
returns table (
  conversation_id uuid,
  other_user_id uuid,
  other_display_name text,
  other_username text,
  last_body text,
  last_at timestamptz,
  last_has_attachment boolean,
  last_deleted boolean,
  unread_count integer
)
language sql
security definer
stable
set search_path = public
as $$
  select
    c.id,
    p.id,
    p.display_name,
    p.username,
    lm.body,
    lm.created_at,
    coalesce(lm.attachment_path is not null and lm.deleted_at is null, false),
    coalesce(lm.deleted_at is not null, false),
    (
      select count(*)::integer
      from public.messages m
      where m.conversation_id = c.id
        and m.sender_id <> auth.uid()
        and m.deleted_at is null
        and m.created_at > coalesce(
          (select rs.read_up_to from public.conversation_read_state rs
           where rs.conversation_id = c.id and rs.user_id = auth.uid()),
          '-infinity'::timestamptz)
    )
  from public.conversations c
  join public.conversation_members me
    on me.conversation_id = c.id and me.user_id = auth.uid()
  join public.conversation_members other
    on other.conversation_id = c.id and other.user_id <> auth.uid()
  join public.profiles p
    on p.id = other.user_id
  left join lateral (
    select m.body, m.created_at, m.attachment_path, m.deleted_at
    from public.messages m
    where m.conversation_id = c.id
    order by m.created_at desc
    limit 1
  ) lm on true
  order by coalesce(lm.created_at, c.created_at) desc;
$$;

revoke all on function public.list_my_conversations() from public, anon;
grant execute on function public.list_my_conversations() to authenticated;

-- 2. Last seen can be switched off. Off means nobody sees it, and it is cleared right away.
alter table public.profiles add column if not exists show_last_seen boolean not null default true;
grant select (show_last_seen) on public.profiles to authenticated;

create or replace function public.touch_last_seen()
returns void
language sql
security definer
set search_path = public
as $$
  update public.profiles
  set last_seen_at = case when show_last_seen then now() else null end
  where id = auth.uid();
$$;

create or replace function public.set_show_last_seen(show boolean)
returns void
language sql
security definer
set search_path = public
as $$
  update public.profiles
  set show_last_seen = show,
      last_seen_at = case when show then now() else null end
  where id = auth.uid();
$$;

revoke all on function public.touch_last_seen() from public, anon;
revoke all on function public.set_show_last_seen(boolean) from public, anon;
grant execute on function public.touch_last_seen() to authenticated;
grant execute on function public.set_show_last_seen(boolean) to authenticated;

-- 3. Block and report
create table if not exists public.user_blocks (
  blocker uuid not null references auth.users (id) on delete cascade,
  blocked uuid not null references auth.users (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker, blocked),
  check (blocker <> blocked)
);

alter table public.user_blocks enable row level security;
revoke all on public.user_blocks from anon, authenticated;
grant select on public.user_blocks to authenticated;

drop policy if exists "Users can see their own blocks" on public.user_blocks;
create policy "Users can see their own blocks"
  on public.user_blocks for select to authenticated
  using (blocker = auth.uid());

create or replace function public.block_user(target uuid)
returns void
language sql
security definer
set search_path = public
as $$
  insert into public.user_blocks (blocker, blocked)
  select auth.uid(), target
  where auth.uid() is not null and target <> auth.uid()
  on conflict do nothing;
$$;

create or replace function public.unblock_user(target uuid)
returns void
language sql
security definer
set search_path = public
as $$
  delete from public.user_blocks where blocker = auth.uid() and blocked = target;
$$;

-- Reports are write-only for users. Read them in the dashboard (service role).
create table if not exists public.user_reports (
  id uuid primary key default gen_random_uuid(),
  reporter uuid not null references auth.users (id) on delete cascade,
  reported uuid not null references auth.users (id) on delete cascade,
  reason text not null default '' check (char_length(reason) <= 500),
  created_at timestamptz not null default now()
);

alter table public.user_reports enable row level security;
revoke all on public.user_reports from anon, authenticated;

create or replace function public.report_user(target uuid, reason text)
returns void
language sql
security definer
set search_path = public
as $$
  insert into public.user_reports (reporter, reported, reason)
  select auth.uid(), target, left(coalesce(reason, ''), 500)
  where auth.uid() is not null and target <> auth.uid();
$$;

revoke all on function public.block_user(uuid) from public, anon;
revoke all on function public.unblock_user(uuid) from public, anon;
revoke all on function public.report_user(uuid, text) from public, anon;
grant execute on function public.block_user(uuid) to authenticated;
grant execute on function public.unblock_user(uuid) to authenticated;
grant execute on function public.report_user(uuid, text) to authenticated;

-- 4. Every new message: refuse it if either side blocked the other, and limit sending speed
--    (at most 20 messages in 10 seconds per sender).
create index if not exists messages_sender_time_idx on public.messages (sender_id, created_at);

create or replace function public.messages_guard()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  other uuid;
  recent integer;
begin
  select count(*) into recent
  from public.messages m
  where m.sender_id = new.sender_id and m.created_at > now() - interval '10 seconds';
  if recent >= 20 then
    raise exception 'Sending too fast';
  end if;

  select cm.user_id into other
  from public.conversation_members cm
  where cm.conversation_id = new.conversation_id and cm.user_id <> new.sender_id
  limit 1;

  if other is not null and exists (
    select 1 from public.user_blocks b
    where (b.blocker = new.sender_id and b.blocked = other)
       or (b.blocker = other and b.blocked = new.sender_id)
  ) then
    raise exception 'Messaging is blocked';
  end if;

  return new;
end;
$$;

drop trigger if exists messages_guard on public.messages;
create trigger messages_guard
  before insert on public.messages
  for each row execute function public.messages_guard();

-- 5. A live message needs text or an attachment (deleted messages keep an empty body).
alter table public.messages drop constraint if exists messages_not_empty;
alter table public.messages add constraint messages_not_empty
  check (deleted_at is not null or body <> '' or attachment_path is not null) not valid;

-- 6. Attachments: JPEG images up to 10 MB for now. Loosen this when encrypted media arrives
--    (encrypted files are opaque bytes, so the allowed types must change then).
update storage.buckets
set allowed_mime_types = array['image/jpeg'],
    file_size_limit = 10485760
where id = 'attachments';
