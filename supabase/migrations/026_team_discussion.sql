-- CodeFlash team discussion: full chat inside a team (and optionally inside
-- one team project), on top of 025_team_collaboration.sql.
--
-- NOT APPLIED LIVE by this change: this file is the migration to apply to the
-- CodeFlash Supabase project (jbfzbfwrljsmaflkelfv) when the owner says so,
-- after 025.
--
-- Same design rules as 025, enforced HERE, not in the client:
-- * Every RPC first checks the `team_collaboration` flag + the caller's live
--   role via team_require_role (42501 on failure). Flag off => the server
--   rejects and RLS hides the rows; the data is preserved untouched.
-- * Viewer+ may read, post, reply, react and type (discussion is the
--   Viewer's review surface, like line comments). Editing is author-only;
--   deleting is author or Owner/Admin; pinning and member labels are
--   Owner/Admin only. A kicked/suspended member loses access on the next
--   call because membership is read live.
-- * project_id null = the team-wide channel; a non-null project_id is that
--   project's channel. team_discussion_list filters on exactly that scope
--   (project_id IS NOT DISTINCT FROM p_project), so the two never mix.
-- * Deletes are soft: body is blanked, deleted_at set, pin cleared. The
--   body length check therefore allows '' only on a deleted row.
-- * Timestamps use clock_timestamp(), not now(): chat order, unread counts
--   and the 6-second typing window must reflect real time even inside one
--   long transaction (now() is frozen at transaction start).
-- * A message's `label` is the author's custom member title
--   (team_members.label, set by Owner/Admin). `replyAuthorLabel`,
--   `pinnedByLabel` and the typing `label` are display names instead
--   (display_name, else handle, else the member title), because those
--   surfaces show WHO, not their title.
-- * Mentions (@handle) notify active members only, never the author, and
--   mentions inside ``` code fences do not notify (pasted code is not a
--   ping). A reply notifies the replied-to author (kind 'comment') unless
--   they were already mentioned in the same message: one notification max.

begin;

-- Custom member title ("Lead Dev", "Reviewer", ...), Owner/Admin set.
alter table public.team_members
  add column if not exists label text
  check (label is null or char_length(label) <= 40);

-- team_members_list (025) renders members through team_member_json, so
-- recreating the helper with `label` is enough to surface it there.
create or replace function public.team_member_json(p_team uuid, p_user uuid)
returns jsonb language sql stable security definer set search_path = public, pg_temp
as $$
  select jsonb_build_object(
    'userId', m.user_id, 'role', m.role, 'status', m.status, 'color', m.color,
    'label', m.label,
    'handle', sp.handle, 'displayName', sp.display_name, 'avatarUrl', sp.avatar_url,
    'verified', public.store_is_verified_now(m.user_id), 'joinedAt', m.joined_at)
  from public.team_members m
  left join public.store_publishers sp on sp.id = m.user_id
  where m.team_id = p_team and m.user_id = p_user
$$;

-- -------------------------------------------------------------- tables ----
create table if not exists public.team_discussion_messages (
  id uuid primary key default gen_random_uuid(),
  team_id uuid not null references public.teams(id) on delete cascade,
  project_id uuid references public.team_projects(id) on delete cascade,
  author uuid not null references auth.users(id) on delete cascade,
  body text not null,
  reply_to uuid references public.team_discussion_messages(id) on delete set null,
  edited_at timestamptz,
  deleted_at timestamptz,
  pinned_at timestamptz,
  pinned_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default clock_timestamp(),
  check ((deleted_at is null and char_length(body) between 1 and 8000)
      or (deleted_at is not null and body = ''))
);
create index if not exists team_discussion_messages_team_created_idx
  on public.team_discussion_messages (team_id, created_at desc);
create index if not exists team_discussion_messages_scope_created_idx
  on public.team_discussion_messages (team_id, project_id, created_at desc);
create index if not exists team_discussion_messages_pinned_idx
  on public.team_discussion_messages (team_id, pinned_at desc)
  where pinned_at is not null;

create table if not exists public.team_discussion_reactions (
  message_id uuid not null
    references public.team_discussion_messages(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  emoji text not null check (emoji in ('❤️', '👍', '🎉', '👀', '🔥')),
  created_at timestamptz not null default clock_timestamp(),
  primary key (message_id, user_id, emoji)
);

create table if not exists public.team_discussion_reads (
  team_id uuid not null references public.teams(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  last_read_at timestamptz not null default clock_timestamp(),
  primary key (team_id, user_id)
);

create table if not exists public.team_discussion_typing (
  team_id uuid not null references public.teams(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  updated_at timestamptz not null default clock_timestamp(),
  primary key (team_id, user_id)
);

-- ----------------------------------------------------------------- RLS ----
alter table public.team_discussion_messages enable row level security;
alter table public.team_discussion_reactions enable row level security;
alter table public.team_discussion_reads enable row level security;
alter table public.team_discussion_typing enable row level security;

drop policy if exists team_discussion_messages_read on public.team_discussion_messages;
create policy team_discussion_messages_read on public.team_discussion_messages
  for select to authenticated using (public.team_rls_visible(team_id));
drop policy if exists team_discussion_reactions_read on public.team_discussion_reactions;
create policy team_discussion_reactions_read on public.team_discussion_reactions
  for select to authenticated using (exists (
    select 1 from public.team_discussion_messages m
    where m.id = message_id and public.team_rls_visible(m.team_id)));
drop policy if exists team_discussion_reads_read on public.team_discussion_reads;
create policy team_discussion_reads_read on public.team_discussion_reads
  for select to authenticated using (public.team_rls_visible(team_id));
drop policy if exists team_discussion_typing_read on public.team_discussion_typing;
create policy team_discussion_typing_read on public.team_discussion_typing
  for select to authenticated using (public.team_rls_visible(team_id));
-- No INSERT/UPDATE/DELETE policies: all writes go through the SECURITY
-- DEFINER RPCs below, which re-check flag + role per call (as in 025).

-- Realtime: clients subscribe to message/reaction changes on the existing
-- team:{team_id} channel. Guarded like 025, but per table so re-running the
-- migration cannot skip the second table after a duplicate_object.
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    begin
      execute 'alter publication supabase_realtime add table public.team_discussion_messages';
    exception when duplicate_object then null;
    end;
    begin
      execute 'alter publication supabase_realtime add table public.team_discussion_reactions';
    exception when duplicate_object then null;
    end;
  end if;
end $$;

-- ---------------------------------------------------------------- RPCs ----
-- Latest p_limit messages of one scope, oldest first, plus the caller's
-- read marker and unread count (others' non-deleted messages in this scope
-- newer than the marker; everything counts before the first mark-read).
-- Deleted messages keep their place with body '' so replies stay anchored.
create or replace function public.team_discussion_list(
  p_team uuid, p_project uuid default null, p_limit integer default 100,
  p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare
  lim integer := least(greatest(coalesce(p_limit, 100), 1), 500);
  last_read timestamptz;
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  if p_project is not null
     and public.team_project_team(p_project) is distinct from p_team then
    raise exception 'project_not_found' using errcode = 'P0002';
  end if;
  select last_read_at into last_read from public.team_discussion_reads
   where team_id = p_team and user_id = auth.uid();
  return jsonb_build_object(
    'messages', coalesce((
      select jsonb_agg(x order by x_created, x_id) from (
        select jsonb_build_object(
          'id', m.id, 'teamId', m.team_id, 'projectId', m.project_id,
          'author', m.author, 'handle', sp.handle,
          'displayName', sp.display_name, 'avatarUrl', sp.avatar_url,
          'verified', public.store_is_verified_now(m.author),
          'role', mem.role, 'label', mem.label, 'color', mem.color,
          'body', case when m.deleted_at is not null then '' else m.body end,
          'replyTo', m.reply_to,
          'replyAuthorLabel', case when rm.id is null then null
            else coalesce(rsp.display_name, rsp.handle, rmem.label) end,
          'replyBody', case when rm.id is null then null
            when rm.deleted_at is not null then '' else rm.body end,
          'edited', m.edited_at is not null,
          'deleted', m.deleted_at is not null,
          'pinned', m.pinned_at is not null,
          'pinnedByLabel', case when m.pinned_at is null then null
            else coalesce(psp.display_name, psp.handle, pmem.label) end,
          'createdAt', m.created_at,
          'mine', m.author = auth.uid(),
          'reactions', coalesce((
            select jsonb_agg(jsonb_build_object(
                     'emoji', r.emoji, 'count', r.cnt, 'mine', r.mine)
                     order by r.emoji)
            from (select emoji, count(*) as cnt,
                         bool_or(user_id = auth.uid()) as mine
                  from public.team_discussion_reactions
                  where message_id = m.id group by emoji) r), '[]'::jsonb)) as x,
          m.created_at as x_created, m.id as x_id
        from (select * from public.team_discussion_messages
              where team_id = p_team
                and project_id is not distinct from p_project
              order by created_at desc, id desc limit lim) m
        left join public.store_publishers sp on sp.id = m.author
        left join public.team_members mem
          on mem.team_id = m.team_id and mem.user_id = m.author
        left join public.team_discussion_messages rm on rm.id = m.reply_to
        left join public.store_publishers rsp on rsp.id = rm.author
        left join public.team_members rmem
          on rmem.team_id = rm.team_id and rmem.user_id = rm.author
        left join public.store_publishers psp on psp.id = m.pinned_by
        left join public.team_members pmem
          on pmem.team_id = m.team_id and pmem.user_id = m.pinned_by) s),
      '[]'::jsonb),
    'lastReadAt', last_read,
    'unread', (select count(*) from public.team_discussion_messages
               where team_id = p_team
                 and project_id is not distinct from p_project
                 and author <> auth.uid() and deleted_at is null
                 and (last_read is null or created_at > last_read)));
end $$;

-- p_project / p_reply_to are nullable but have no defaults: Postgres
-- requires every parameter after a defaulted one to have a default too,
-- and p_body must stay required. Callers pass null explicitly.
create or replace function public.team_discussion_post(
  p_team uuid, p_project uuid, p_body text,
  p_reply_to uuid, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  msg public.team_discussion_messages%rowtype;
  reply_row public.team_discussion_messages%rowtype;
  mention text; target uuid; notified uuid[] := '{}';
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  if p_body is null or btrim(p_body) = '' or char_length(p_body) > 8000 then
    raise exception 'bad_body' using errcode = '22023';
  end if;
  if p_project is not null
     and public.team_project_team(p_project) is distinct from p_team then
    raise exception 'project_not_found' using errcode = 'P0002';
  end if;
  if p_reply_to is not null then
    select * into reply_row from public.team_discussion_messages
     where id = p_reply_to;
    if not found or reply_row.team_id <> p_team then
      raise exception 'reply_not_found' using errcode = 'P0002';
    end if;
  end if;
  insert into public.team_discussion_messages
    (team_id, project_id, author, body, reply_to)
  values (p_team, p_project, auth.uid(), p_body, p_reply_to)
  returning * into msg;
  -- @handle mentions of active members (code fences stripped, see header).
  for mention in
    select distinct rtrim(lower(m[1]), '.-')
    from regexp_matches(
           regexp_replace(p_body, '```.*?```', '', 'g'),
           '@([A-Za-z0-9_.-]{2,40})', 'g') m
  loop
    if char_length(mention) < 2 then continue; end if;
    select sp.id into target from public.store_publishers sp
     where lower(sp.handle) = mention
       and exists (select 1 from public.team_members tm
                   where tm.team_id = p_team and tm.user_id = sp.id
                     and tm.status = 'active');
    if target is not null and target <> auth.uid()
       and not (target = any (notified)) then
      insert into public.team_notifications (user_id, kind, team_id, payload)
      values (target, 'mention', p_team, jsonb_build_object(
        'discussionMessageId', msg.id, 'teamId', p_team));
      notified := notified || target;
    end if;
  end loop;
  if reply_row.id is not null and reply_row.author <> auth.uid()
     and not (reply_row.author = any (notified)) then
    insert into public.team_notifications (user_id, kind, team_id, payload)
    values (reply_row.author, 'comment', p_team, jsonb_build_object(
      'discussionMessageId', msg.id, 'teamId', p_team,
      'replyTo', reply_row.id));
  end if;
  perform public.team_log(p_team, 'discussion_post',
    jsonb_build_object('messageId', msg.id, 'projectId', p_project));
  return jsonb_build_object('id', msg.id);
end $$;

create or replace function public.team_discussion_edit(
  p_message uuid, p_body text, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare msg public.team_discussion_messages%rowtype;
begin
  select * into msg from public.team_discussion_messages where id = p_message;
  if not found then raise exception 'message_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(msg.team_id, 'viewer', p_edition);
  if msg.author <> auth.uid() then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  if msg.deleted_at is not null then
    raise exception 'message_deleted' using errcode = '55000';
  end if;
  if p_body is null or btrim(p_body) = '' or char_length(p_body) > 8000 then
    raise exception 'bad_body' using errcode = '22023';
  end if;
  update public.team_discussion_messages
     set body = p_body, edited_at = clock_timestamp() where id = p_message;
  return jsonb_build_object('ok', true, 'id', p_message);
end $$;

-- Author, or Owner/Admin moderating. Idempotent on an already-deleted row.
create or replace function public.team_discussion_delete(
  p_message uuid, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare msg public.team_discussion_messages%rowtype; my text;
begin
  select * into msg from public.team_discussion_messages where id = p_message;
  if not found then raise exception 'message_not_found' using errcode = 'P0002'; end if;
  my := public.team_require_role(msg.team_id, 'viewer', p_edition);
  if msg.author <> auth.uid()
     and public.team_role_rank(my) < public.team_role_rank('admin') then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  if msg.deleted_at is null then
    update public.team_discussion_messages
       set body = '', deleted_at = clock_timestamp(),
           pinned_at = null, pinned_by = null
     where id = p_message;
    perform public.team_log(msg.team_id, 'discussion_delete',
      jsonb_build_object('messageId', p_message));
  end if;
  return jsonb_build_object('ok', true, 'id', p_message);
end $$;

create or replace function public.team_discussion_pin(
  p_message uuid, p_pinned boolean, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare msg public.team_discussion_messages%rowtype;
begin
  select * into msg from public.team_discussion_messages where id = p_message;
  if not found then raise exception 'message_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(msg.team_id, 'admin', p_edition);
  if coalesce(p_pinned, false) and msg.deleted_at is not null then
    raise exception 'message_deleted' using errcode = '55000';
  end if;
  update public.team_discussion_messages
     set pinned_at = case when coalesce(p_pinned, false)
                          then clock_timestamp() else null end,
         pinned_by = case when coalesce(p_pinned, false)
                          then auth.uid() else null end
   where id = p_message;
  perform public.team_log(msg.team_id,
    case when coalesce(p_pinned, false)
         then 'discussion_pin' else 'discussion_unpin' end,
    jsonb_build_object('messageId', p_message));
  return jsonb_build_object('ok', true, 'id', p_message,
                            'pinned', coalesce(p_pinned, false));
end $$;

-- Toggle: reacting again with the same emoji removes the reaction.
create or replace function public.team_discussion_react(
  p_message uuid, p_emoji text, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare msg public.team_discussion_messages%rowtype;
        removed integer; active boolean; cnt bigint;
begin
  select * into msg from public.team_discussion_messages where id = p_message;
  if not found then raise exception 'message_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(msg.team_id, 'viewer', p_edition);
  if p_emoji is null or p_emoji not in ('❤️', '👍', '🎉', '👀', '🔥') then
    raise exception 'bad_emoji' using errcode = '22023';
  end if;
  if msg.deleted_at is not null then
    raise exception 'message_deleted' using errcode = '55000';
  end if;
  delete from public.team_discussion_reactions
   where message_id = p_message and user_id = auth.uid() and emoji = p_emoji;
  get diagnostics removed = row_count;
  active := removed = 0;
  if active then
    insert into public.team_discussion_reactions (message_id, user_id, emoji)
    values (p_message, auth.uid(), p_emoji);
  end if;
  select count(*) into cnt from public.team_discussion_reactions
   where message_id = p_message and emoji = p_emoji;
  return jsonb_build_object('ok', true, 'emoji', p_emoji,
                            'active', active, 'count', cnt);
end $$;

create or replace function public.team_discussion_mark_read(
  p_team uuid, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare ts timestamptz := clock_timestamp();
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  insert into public.team_discussion_reads (team_id, user_id, last_read_at)
  values (p_team, auth.uid(), ts)
  on conflict (team_id, user_id)
  do update set last_read_at = excluded.last_read_at;
  return jsonb_build_object('ok', true, 'lastReadAt', ts);
end $$;

-- Heartbeat + read in one call: upserts the caller's typing row and returns
-- the OTHER active members who typed within the last 6 seconds.
create or replace function public.team_discussion_typing(
  p_team uuid, p_typing boolean default false, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  if coalesce(p_typing, false) then
    insert into public.team_discussion_typing (team_id, user_id, updated_at)
    values (p_team, auth.uid(), clock_timestamp())
    on conflict (team_id, user_id)
    do update set updated_at = excluded.updated_at;
  end if;
  return coalesce((select jsonb_agg(x order by x->>'label') from (
    select jsonb_build_object('userId', t.user_id,
      'label', coalesce(sp.display_name, sp.handle, mem.label)) x
    from public.team_discussion_typing t
    join public.team_members mem
      on mem.team_id = t.team_id and mem.user_id = t.user_id
     and mem.status = 'active'
    left join public.store_publishers sp on sp.id = t.user_id
    where t.team_id = p_team and t.user_id <> auth.uid()
      and t.updated_at > clock_timestamp() - interval '6 seconds') s),
    '[]'::jsonb);
end $$;

-- Owner/Admin set or clear (null/blank) a member's custom title. Hierarchy
-- mirrors team_set_member: a non-owner admin cannot label the owner or
-- another admin, but may label themself.
create or replace function public.team_set_member_label(
  p_team uuid, p_user uuid, p_label text, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare
  my text; target public.team_members%rowtype;
  new_label text := nullif(btrim(coalesce(p_label, '')), '');
begin
  my := public.team_require_role(p_team, 'admin', p_edition);
  select * into target from public.team_members
   where team_id = p_team and user_id = p_user for update;
  if not found then raise exception 'member_not_found' using errcode = 'P0002'; end if;
  if p_user <> auth.uid() and my <> 'owner'
     and public.team_role_rank(target.role) >= public.team_role_rank(my) then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  if char_length(coalesce(new_label, '')) > 40 then
    raise exception 'bad_label' using errcode = '22023';
  end if;
  update public.team_members set label = new_label
   where team_id = p_team and user_id = p_user;
  perform public.team_log(p_team, 'member_label',
    jsonb_build_object('userId', p_user, 'label', new_label));
  return jsonb_build_object('ok', true, 'userId', p_user, 'label', new_label);
end $$;

-- ------------------------------------------------------------ grants ------
revoke all on public.team_discussion_messages, public.team_discussion_reactions,
  public.team_discussion_reads, public.team_discussion_typing
  from anon, authenticated;
grant select on public.team_discussion_messages, public.team_discussion_reactions,
  public.team_discussion_reads, public.team_discussion_typing
  to authenticated;

commit;
