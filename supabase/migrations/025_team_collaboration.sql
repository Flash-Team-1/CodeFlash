-- CodeFlash team collaboration (advanced, new system) + server feature flag.
--
-- NOT APPLIED LIVE by this change: this file is the migration to apply to the
-- CodeFlash Supabase project (jbfzbfwrljsmaflkelfv) when the owner says so.
-- It builds on the pre-existing Store schema: store_publishers(id, handle,
-- verified, verified_until), store_is_verified_now(uuid), store_is_admin().
--
-- Design rules enforced HERE, not in the client:
-- * Every team RPC and every RLS helper first checks the `team_collaboration`
--   flag (enabled + audience + rollout). Flag off => entry points hidden in
--   the app AND the server rejects; data is preserved untouched.
-- * Roles Owner > Admin > Editor > Viewer are checked in the database on
--   every write, so a Viewer with a modified client still cannot edit, and a
--   kicked/suspended member loses access on the very next call (membership
--   is read live, never cached in a token).
-- * Private team projects are invisible to non-members (RLS + RPC checks).
-- * The edition string ('beta'/'stable') is CLIENT-REPORTED: a modified
--   stable client could claim 'beta'. Audience/role enforcement is
--   server-side; the edition claim only gates the beta audience, which is a
--   rollout convenience, not a security boundary. Verified/username/rollout
--   audiences are computed from server data only.
-- * Co-editing convergence: the server is the single sequencer. A client
--   submits ops against the file version it based them on; if the file has
--   moved on, the RPC returns the intervening ops and the client transforms
--   (OT) and resubmits. Total order + OT transform = convergence.
-- * Owner stats return COUNTS ONLY. No RPC lets an admin/owner read another
--   team's code; moderation controls the flag, not the content.

begin;

create extension if not exists pgcrypto;

-- Member display names come from the publisher profile; add the column if
-- this database predates it (additive, nullable, no backfill needed).
do $$
begin
  if to_regclass('public.store_publishers') is not null then
    alter table public.store_publishers add column if not exists display_name text;
  end if;
end $$;

-- ---------------------------------------------------------------- flag ----
create table if not exists public.team_feature_flags (
  key text primary key,
  enabled boolean not null default false,
  -- beta: beta edition only | all: everyone | verified: verified publishers
  -- usernames: only the listed handles (plus rollout within that set)
  audience text not null default 'beta'
    check (audience in ('beta', 'all', 'verified', 'usernames')),
  usernames text[] not null default '{}',
  rollout_percent integer not null default 100 check (rollout_percent between 0 and 100),
  updated_by uuid references auth.users(id) on delete set null,
  updated_at timestamptz not null default now()
);

-- Default: Beta ON, Release (stable) OFF.
insert into public.team_feature_flags (key, enabled, audience, rollout_percent)
values ('team_collaboration', true, 'beta', 100)
on conflict (key) do nothing;

create table if not exists public.team_flag_audit (
  id bigint generated always as identity primary key,
  flag_key text not null,
  actor uuid references auth.users(id) on delete set null,
  old_value jsonb,
  new_value jsonb not null,
  created_at timestamptz not null default now()
);

-- --------------------------------------------------------------- teams ----
create table if not exists public.teams (
  id uuid primary key default gen_random_uuid(),
  name text not null check (char_length(name) between 1 and 80),
  photo_url text,
  owner_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now()
);

create table if not exists public.team_members (
  team_id uuid not null references public.teams(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  role text not null check (role in ('owner', 'admin', 'editor', 'viewer')),
  status text not null default 'active' check (status in ('active', 'suspended')),
  color text not null default '#7C4DFF',
  joined_at timestamptz not null default now(),
  primary key (team_id, user_id)
);
create index if not exists team_members_user_idx on public.team_members (user_id);

create table if not exists public.team_invites (
  id uuid primary key default gen_random_uuid(),
  team_id uuid not null references public.teams(id) on delete cascade,
  -- username invite: invitee set, token_hash null. Link invite: the reverse.
  invitee uuid references auth.users(id) on delete cascade,
  token_hash text unique,
  role text not null default 'editor' check (role in ('admin', 'editor', 'viewer')),
  invited_by uuid not null references auth.users(id) on delete cascade,
  max_uses integer not null default 1 check (max_uses between 1 and 100),
  uses integer not null default 0,
  status text not null default 'pending'
    check (status in ('pending', 'accepted', 'declined', 'revoked', 'expired')),
  expires_at timestamptz not null default now() + interval '7 days',
  created_at timestamptz not null default now(),
  check ((invitee is null) <> (token_hash is null))
);
create index if not exists team_invites_invitee_idx on public.team_invites (invitee, status);
create index if not exists team_invites_team_idx on public.team_invites (team_id, status);

create table if not exists public.team_projects (
  id uuid primary key default gen_random_uuid(),
  team_id uuid not null references public.teams(id) on delete cascade,
  name text not null check (char_length(name) between 1 and 120),
  -- Local project identity on the owner's device (path/name), for re-linking.
  local_ref text,
  created_by uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now()
);
create index if not exists team_projects_team_idx on public.team_projects (team_id);

create table if not exists public.team_files (
  project_id uuid not null references public.team_projects(id) on delete cascade,
  path text not null check (char_length(path) between 1 and 512),
  content text not null default '',
  version bigint not null default 0,
  updated_by uuid references auth.users(id) on delete set null,
  updated_at timestamptz not null default now(),
  primary key (project_id, path)
);

-- The op log is the convergence record: seq is the server total order.
create table if not exists public.team_ops (
  seq bigint generated always as identity primary key,
  project_id uuid not null references public.team_projects(id) on delete cascade,
  path text not null,
  author uuid not null references auth.users(id) on delete cascade,
  -- file version AFTER this op applied (for edit ops); null for file ops.
  file_version bigint,
  kind text not null check (kind in ('edit', 'create', 'delete', 'rename')),
  op jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);
create index if not exists team_ops_project_seq_idx on public.team_ops (project_id, seq);
create index if not exists team_ops_file_idx on public.team_ops (project_id, path, file_version);

create table if not exists public.team_comments (
  id uuid primary key default gen_random_uuid(),
  project_id uuid not null references public.team_projects(id) on delete cascade,
  path text not null,
  line integer not null check (line >= 1),
  author uuid not null references auth.users(id) on delete cascade,
  body text not null check (char_length(body) between 1 and 4000),
  resolved boolean not null default false,
  resolved_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now()
);
create index if not exists team_comments_project_idx on public.team_comments (project_id, path, line);

create table if not exists public.team_notifications (
  id bigint generated always as identity primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  kind text not null check (kind in ('invite', 'mention', 'comment', 'kick', 'suspend', 'role')),
  team_id uuid references public.teams(id) on delete cascade,
  payload jsonb not null default '{}'::jsonb,
  read_at timestamptz,
  created_at timestamptz not null default now()
);
create index if not exists team_notifications_user_idx
  on public.team_notifications (user_id, read_at, created_at desc);

create table if not exists public.team_activity (
  id bigint generated always as identity primary key,
  team_id uuid not null references public.teams(id) on delete cascade,
  actor uuid references auth.users(id) on delete set null,
  kind text not null,
  detail jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);
create index if not exists team_activity_team_idx on public.team_activity (team_id, created_at desc);

-- Presence heartbeat: cursor/selection for the colored remote-cursor layer.
create table if not exists public.team_presence (
  project_id uuid not null references public.team_projects(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  path text,
  cursor_offset integer,
  selection_start integer,
  selection_end integer,
  following uuid references auth.users(id) on delete set null,
  updated_at timestamptz not null default now(),
  primary key (project_id, user_id)
);

-- Local History, shared: who authored each snapshot (avatar/name in the UI).
create table if not exists public.team_history (
  id bigint generated always as identity primary key,
  project_id uuid not null references public.team_projects(id) on delete cascade,
  path text not null,
  author uuid references auth.users(id) on delete set null,
  content text not null,
  file_version bigint not null,
  created_at timestamptz not null default now()
);
create index if not exists team_history_file_idx
  on public.team_history (project_id, path, created_at desc);

-- ------------------------------------------------------------- helpers ----
-- Deterministic rollout bucket 0..99 from the user id (stable per account).
create or replace function public.team_rollout_bucket(p_user uuid)
returns integer language sql immutable as $$
  select (abs(hashtextextended(p_user::text, 42)) % 100)::integer
$$;

create or replace function public.team_flag_allows(p_edition text)
returns boolean
language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare f public.team_feature_flags%rowtype; uid uuid := auth.uid();
begin
  if uid is null then return false; end if;
  select * into f from public.team_feature_flags where key = 'team_collaboration';
  if not found or not f.enabled then return false; end if;
  if public.team_rollout_bucket(uid) >= f.rollout_percent then return false; end if;
  return case f.audience
    when 'all' then true
    -- Edition is client-reported (see header): rollout gate, not security.
    when 'beta' then coalesce(p_edition, '') = 'beta'
    when 'verified' then public.store_is_verified_now(uid)
    when 'usernames' then exists (
      select 1 from public.store_publishers sp
      where sp.id = uid and lower(sp.handle) = any (select lower(u) from unnest(f.usernames) u))
    else false end;
end $$;

create or replace function public.team_require_flag(p_edition text)
returns void language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  if auth.uid() is null then
    raise exception 'sign_in_required' using errcode = '42501';
  end if;
  if not public.team_flag_allows(p_edition) then
    raise exception 'team_collaboration_disabled' using errcode = '42501';
  end if;
end $$;

create or replace function public.team_role_rank(p_role text)
returns integer language sql immutable as $$
  select case p_role when 'owner' then 4 when 'admin' then 3
                     when 'editor' then 2 when 'viewer' then 1 else 0 end
$$;

-- Caller's ACTIVE role in a team, or null. Read live every call: kick and
-- suspend take effect on the next request, with no token to revoke.
create or replace function public.team_my_role(p_team uuid)
returns text language sql stable security definer set search_path = public, pg_temp
as $$
  select role from public.team_members
  where team_id = p_team and user_id = auth.uid() and status = 'active'
$$;

create or replace function public.team_require_role(p_team uuid, p_min text, p_edition text)
returns text language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare r text;
begin
  perform public.team_require_flag(p_edition);
  r := public.team_my_role(p_team);
  if r is null or public.team_role_rank(r) < public.team_role_rank(p_min) then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  return r;
end $$;

create or replace function public.team_project_team(p_project uuid)
returns uuid language sql stable security definer set search_path = public, pg_temp
as $$ select team_id from public.team_projects where id = p_project $$;

create or replace function public.team_log(p_team uuid, p_kind text, p_detail jsonb default '{}'::jsonb)
returns void language sql security definer set search_path = public, pg_temp
as $$
  insert into public.team_activity (team_id, actor, kind, detail)
  values (p_team, auth.uid(), p_kind, coalesce(p_detail, '{}'::jsonb))
$$;

create or replace function public.team_member_json(p_team uuid, p_user uuid)
returns jsonb language sql stable security definer set search_path = public, pg_temp
as $$
  select jsonb_build_object(
    'userId', m.user_id, 'role', m.role, 'status', m.status, 'color', m.color,
    'handle', sp.handle, 'displayName', sp.display_name, 'avatarUrl', sp.avatar_url,
    'verified', public.store_is_verified_now(m.user_id), 'joinedAt', m.joined_at)
  from public.team_members m
  left join public.store_publishers sp on sp.id = m.user_id
  where m.team_id = p_team and m.user_id = p_user
$$;

-- ----------------------------------------------------------------- RLS ----
alter table public.team_feature_flags enable row level security;
alter table public.team_flag_audit enable row level security;
alter table public.teams enable row level security;
alter table public.team_members enable row level security;
alter table public.team_invites enable row level security;
alter table public.team_projects enable row level security;
alter table public.team_files enable row level security;
alter table public.team_ops enable row level security;
alter table public.team_comments enable row level security;
alter table public.team_notifications enable row level security;
alter table public.team_activity enable row level security;
alter table public.team_presence enable row level security;
alter table public.team_history enable row level security;

-- Flag row itself is readable by signed-in users (the client checks at start
-- and polls/realtime-refreshes); writes go through the admin RPC only.
drop policy if exists team_flag_read on public.team_feature_flags;
create policy team_flag_read on public.team_feature_flags
  for select to authenticated using (true);
drop policy if exists team_flag_audit_read on public.team_flag_audit;
create policy team_flag_audit_read on public.team_flag_audit
  for select to authenticated using (public.store_is_admin());

-- Membership-gated reads. Edition cannot be known in RLS (no request header
-- contract), so direct table reads additionally require the flag to be ON
-- for SOME audience the caller satisfies with edition 'beta' or 'all' --
-- the RPC layer, which receives the edition, is the strict gate; RLS here
-- is the backstop that keeps private projects invisible to non-members and
-- everything invisible while the flag is off.
create or replace function public.team_rls_visible(p_team uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp
as $$
  select public.team_my_role(p_team) is not null
     and (public.team_flag_allows('beta') or public.team_flag_allows('stable'))
$$;

drop policy if exists teams_read on public.teams;
create policy teams_read on public.teams for select to authenticated
  using (public.team_rls_visible(id));
drop policy if exists team_members_read on public.team_members;
create policy team_members_read on public.team_members for select to authenticated
  using (public.team_rls_visible(team_id));
drop policy if exists team_invites_read on public.team_invites;
create policy team_invites_read on public.team_invites for select to authenticated
  using (invitee = auth.uid() or public.team_rls_visible(team_id));
drop policy if exists team_projects_read on public.team_projects;
create policy team_projects_read on public.team_projects for select to authenticated
  using (public.team_rls_visible(team_id));
drop policy if exists team_files_read on public.team_files;
create policy team_files_read on public.team_files for select to authenticated
  using (public.team_rls_visible(public.team_project_team(project_id)));
drop policy if exists team_ops_read on public.team_ops;
create policy team_ops_read on public.team_ops for select to authenticated
  using (public.team_rls_visible(public.team_project_team(project_id)));
drop policy if exists team_comments_read on public.team_comments;
create policy team_comments_read on public.team_comments for select to authenticated
  using (public.team_rls_visible(public.team_project_team(project_id)));
drop policy if exists team_notifications_read on public.team_notifications;
create policy team_notifications_read on public.team_notifications for select to authenticated
  using (user_id = auth.uid());
drop policy if exists team_activity_read on public.team_activity;
create policy team_activity_read on public.team_activity for select to authenticated
  using (public.team_rls_visible(team_id));
drop policy if exists team_presence_read on public.team_presence;
create policy team_presence_read on public.team_presence for select to authenticated
  using (public.team_rls_visible(public.team_project_team(project_id)));
drop policy if exists team_history_read on public.team_history;
create policy team_history_read on public.team_history for select to authenticated
  using (public.team_rls_visible(public.team_project_team(project_id)));
-- No INSERT/UPDATE/DELETE policies anywhere: all writes go through the
-- SECURITY DEFINER RPCs below, which re-check flag + role per call.

-- Realtime: publish the tables clients subscribe to, and authorize channels.
-- Channel topic convention: team:{team_id} / team-project:{project_id}.
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    execute 'alter publication supabase_realtime add table public.team_ops';
    execute 'alter publication supabase_realtime add table public.team_presence';
    execute 'alter publication supabase_realtime add table public.team_comments';
    execute 'alter publication supabase_realtime add table public.team_notifications';
    execute 'alter publication supabase_realtime add table public.team_feature_flags';
    execute 'alter publication supabase_realtime add table public.team_members';
  end if;
exception when duplicate_object then null;
end $$;

-- Broadcast/presence channel authorization (Supabase Realtime Authorization).
do $$
begin
  if to_regclass('realtime.messages') is not null then
    execute $p$
      drop policy if exists team_channel_read on realtime.messages;
      create policy team_channel_read on realtime.messages
        for select to authenticated
        using (
          (realtime.topic() like 'team:%' and public.team_rls_visible(
             nullif(split_part(realtime.topic(), ':', 2), '')::uuid))
          or (realtime.topic() like 'team-project:%' and public.team_rls_visible(
             public.team_project_team(nullif(split_part(realtime.topic(), ':', 2), '')::uuid)))
          or realtime.topic() = 'team-flag'
        );
      drop policy if exists team_channel_write on realtime.messages;
      create policy team_channel_write on realtime.messages
        for insert to authenticated
        with check (
          (realtime.topic() like 'team:%' and public.team_rls_visible(
             nullif(split_part(realtime.topic(), ':', 2), '')::uuid))
          or (realtime.topic() like 'team-project:%' and public.team_rls_visible(
             public.team_project_team(nullif(split_part(realtime.topic(), ':', 2), '')::uuid)))
        );
    $p$;
  end if;
exception when others then
  raise notice 'realtime channel policies skipped: %', sqlerrm;
end $$;

-- ------------------------------------------------------------ flag RPCs ---
-- Client start-up check. Also the poll/realtime refresh answer.
create or replace function public.team_flag_state(p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare f public.team_feature_flags%rowtype;
begin
  select * into f from public.team_feature_flags where key = 'team_collaboration';
  return jsonb_build_object(
    'enabled', coalesce(f.enabled, false),
    'allowed', public.team_flag_allows(p_edition),
    'audience', coalesce(f.audience, 'beta'),
    'edition', coalesce(p_edition, 'stable'));
end $$;

-- Moderation control. Admin/moderator only (store_is_admin), works while the
-- flag is OFF (that is how it gets turned back on), audit-logged, effective
-- immediately: the next RPC/RLS check reads the new row.
create or replace function public.team_admin_set_flag(
  p_enabled boolean, p_audience text, p_usernames text[] default '{}',
  p_rollout_percent integer default 100)
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare old jsonb; new_row public.team_feature_flags%rowtype;
begin
  if not public.store_is_admin() then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  if p_audience not in ('beta', 'all', 'verified', 'usernames') then
    raise exception 'bad_audience' using errcode = '22023';
  end if;
  select to_jsonb(f) into old from public.team_feature_flags f where key = 'team_collaboration';
  insert into public.team_feature_flags (key, enabled, audience, usernames, rollout_percent, updated_by, updated_at)
  values ('team_collaboration', p_enabled, p_audience,
          coalesce(p_usernames, '{}'), least(greatest(p_rollout_percent, 0), 100), auth.uid(), now())
  on conflict (key) do update set enabled = excluded.enabled, audience = excluded.audience,
    usernames = excluded.usernames, rollout_percent = excluded.rollout_percent,
    updated_by = excluded.updated_by, updated_at = excluded.updated_at
  returning * into new_row;
  insert into public.team_flag_audit (flag_key, actor, old_value, new_value)
  values ('team_collaboration', auth.uid(), old, to_jsonb(new_row));
  return to_jsonb(new_row);
end $$;

create or replace function public.team_admin_flag_state()
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  if not public.store_is_admin() then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  return (select to_jsonb(f) from public.team_feature_flags f where key = 'team_collaboration');
end $$;

create or replace function public.team_admin_flag_audit(p_limit integer default 50)
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  if not public.store_is_admin() then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  return coalesce((select jsonb_agg(to_jsonb(a) order by a.created_at desc)
    from (select * from public.team_flag_audit order by created_at desc
          limit least(greatest(coalesce(p_limit, 50), 1), 200)) a), '[]'::jsonb);
end $$;

-- Owner/admin stats: COUNTS ONLY, never code. Team owner or store admin.
create or replace function public.team_stats(p_team uuid default null)
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  if p_team is not null then
    if public.team_my_role(p_team) <> 'owner' and not public.store_is_admin() then
      raise exception 'team_forbidden' using errcode = '42501';
    end if;
    return jsonb_build_object(
      'members', (select count(*) from public.team_members where team_id = p_team),
      'projects', (select count(*) from public.team_projects where team_id = p_team),
      'files', (select count(*) from public.team_files tf
                join public.team_projects tp on tp.id = tf.project_id where tp.team_id = p_team),
      'ops', (select count(*) from public.team_ops o
              join public.team_projects tp on tp.id = o.project_id where tp.team_id = p_team),
      'comments', (select count(*) from public.team_comments c
                   join public.team_projects tp on tp.id = c.project_id where tp.team_id = p_team),
      'openComments', (select count(*) from public.team_comments c
                       join public.team_projects tp on tp.id = c.project_id
                       where tp.team_id = p_team and not c.resolved));
  end if;
  if not public.store_is_admin() then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  return jsonb_build_object(
    'teams', (select count(*) from public.teams),
    'members', (select count(*) from public.team_members),
    'projects', (select count(*) from public.team_projects),
    'ops', (select count(*) from public.team_ops),
    'comments', (select count(*) from public.team_comments));
end $$;

-- ------------------------------------------------------------ team RPCs ---
create or replace function public.team_create(
  p_name text, p_photo_url text default null, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare t public.teams%rowtype;
begin
  perform public.team_require_flag(p_edition);
  insert into public.teams (name, photo_url, owner_id)
  values (trim(p_name), nullif(trim(coalesce(p_photo_url, '')), ''), auth.uid())
  returning * into t;
  insert into public.team_members (team_id, user_id, role)
  values (t.id, auth.uid(), 'owner');
  perform public.team_log(t.id, 'team_created', jsonb_build_object('name', t.name));
  return jsonb_build_object('id', t.id, 'name', t.name, 'photoUrl', t.photo_url,
                            'ownerId', t.owner_id, 'myRole', 'owner');
end $$;

create or replace function public.team_update(
  p_team uuid, p_name text, p_photo_url text default null, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_role(p_team, 'admin', p_edition);
  update public.teams set name = trim(p_name),
    photo_url = nullif(trim(coalesce(p_photo_url, '')), '') where id = p_team;
  perform public.team_log(p_team, 'team_updated', jsonb_build_object('name', trim(p_name)));
  return (select jsonb_build_object('id', id, 'name', name, 'photoUrl', photo_url, 'ownerId', owner_id)
          from public.teams where id = p_team);
end $$;

create or replace function public.team_my_teams(p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_flag(p_edition);
  return coalesce((select jsonb_agg(x order by x->>'name') from (
    select jsonb_build_object(
      'id', t.id, 'name', t.name, 'photoUrl', t.photo_url, 'ownerId', t.owner_id,
      'myRole', m.role, 'myStatus', m.status,
      'memberCount', (select count(*) from public.team_members mm where mm.team_id = t.id),
      'projectCount', (select count(*) from public.team_projects tp where tp.team_id = t.id)) x
    from public.teams t join public.team_members m on m.team_id = t.id
    where m.user_id = auth.uid()) s), '[]'::jsonb);
end $$;

create or replace function public.team_members_list(p_team uuid, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  return coalesce((select jsonb_agg(public.team_member_json(p_team, user_id)
                                     order by public.team_role_rank(role) desc, joined_at)
                   from public.team_members where team_id = p_team), '[]'::jsonb);
end $$;

-- Invite by username. Admin+; the invitee accepts/declines in-app.
create or replace function public.team_invite_username(
  p_team uuid, p_username text, p_role text default 'editor', p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare invitee uuid; inv public.team_invites%rowtype;
begin
  perform public.team_require_role(p_team, 'admin', p_edition);
  if p_role not in ('admin', 'editor', 'viewer') then
    raise exception 'bad_role' using errcode = '22023';
  end if;
  select id into invitee from public.store_publishers
   where lower(handle) = lower(trim(p_username));
  if invitee is null then raise exception 'user_not_found' using errcode = 'P0002'; end if;
  if exists (select 1 from public.team_members where team_id = p_team and user_id = invitee) then
    raise exception 'already_member' using errcode = '23505';
  end if;
  insert into public.team_invites (team_id, invitee, role, invited_by)
  values (p_team, invitee, p_role, auth.uid()) returning * into inv;
  insert into public.team_notifications (user_id, kind, team_id, payload)
  values (invitee, 'invite', p_team, jsonb_build_object('inviteId', inv.id, 'role', p_role));
  perform public.team_log(p_team, 'invited', jsonb_build_object('username', p_username, 'role', p_role));
  return jsonb_build_object('inviteId', inv.id, 'expiresAt', inv.expires_at);
end $$;

-- Invite by link: expiring, limited-use. Only the token HASH is stored; the
-- raw token is returned once, to the inviter, for the share sheet.
create or replace function public.team_invite_link(
  p_team uuid, p_role text default 'editor', p_max_uses integer default 1,
  p_expires_hours integer default 168, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, extensions, pg_temp
as $$
declare raw text := encode(gen_random_bytes(24), 'hex'); inv public.team_invites%rowtype;
begin
  perform public.team_require_role(p_team, 'admin', p_edition);
  if p_role not in ('admin', 'editor', 'viewer') then
    raise exception 'bad_role' using errcode = '22023';
  end if;
  insert into public.team_invites (team_id, token_hash, role, invited_by, max_uses, expires_at)
  values (p_team, encode(digest(raw, 'sha256'), 'hex'), p_role, auth.uid(),
          least(greatest(coalesce(p_max_uses, 1), 1), 100),
          now() + make_interval(hours => least(greatest(coalesce(p_expires_hours, 168), 1), 24 * 30)))
  returning * into inv;
  perform public.team_log(p_team, 'invite_link_created',
    jsonb_build_object('role', p_role, 'maxUses', inv.max_uses));
  return jsonb_build_object('inviteId', inv.id, 'token', raw, 'expiresAt', inv.expires_at,
                            'maxUses', inv.max_uses);
end $$;

create or replace function public.team_my_invites(p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_flag(p_edition);
  return coalesce((select jsonb_agg(x order by x->>'createdAt' desc) from (
    select jsonb_build_object('inviteId', i.id, 'teamId', t.id, 'teamName', t.name,
      'teamPhotoUrl', t.photo_url, 'role', i.role, 'expiresAt', i.expires_at,
      'createdAt', i.created_at) x
    from public.team_invites i join public.teams t on t.id = i.team_id
    where i.invitee = auth.uid() and i.status = 'pending' and i.expires_at > now()) s),
    '[]'::jsonb);
end $$;

create or replace function public.team_respond_invite(
  p_invite uuid, p_accept boolean, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare inv public.team_invites%rowtype;
begin
  perform public.team_require_flag(p_edition);
  select * into inv from public.team_invites where id = p_invite for update;
  if not found or inv.invitee <> auth.uid() or inv.status <> 'pending' then
    raise exception 'invite_not_found' using errcode = 'P0002';
  end if;
  if inv.expires_at <= now() then
    update public.team_invites set status = 'expired' where id = inv.id;
    raise exception 'invite_expired' using errcode = '42501';
  end if;
  if p_accept then
    insert into public.team_members (team_id, user_id, role)
    values (inv.team_id, auth.uid(), inv.role)
    on conflict (team_id, user_id) do update set status = 'active';
    update public.team_invites set status = 'accepted', uses = uses + 1 where id = inv.id;
    perform public.team_log(inv.team_id, 'member_joined', jsonb_build_object('role', inv.role));
  else
    update public.team_invites set status = 'declined' where id = inv.id;
  end if;
  return jsonb_build_object('teamId', inv.team_id, 'accepted', p_accept);
end $$;

create or replace function public.team_accept_link(
  p_token text, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, extensions, pg_temp
as $$
declare inv public.team_invites%rowtype;
begin
  perform public.team_require_flag(p_edition);
  select * into inv from public.team_invites
   where token_hash = encode(digest(coalesce(p_token, ''), 'sha256'), 'hex') for update;
  if not found or inv.status <> 'pending' then
    raise exception 'invite_not_found' using errcode = 'P0002';
  end if;
  if inv.expires_at <= now() or inv.uses >= inv.max_uses then
    update public.team_invites set status = 'expired' where id = inv.id;
    raise exception 'invite_expired' using errcode = '42501';
  end if;
  insert into public.team_members (team_id, user_id, role)
  values (inv.team_id, auth.uid(), inv.role)
  on conflict (team_id, user_id) do update set status = 'active';
  update public.team_invites set uses = uses + 1,
    status = case when uses + 1 >= max_uses then 'accepted' else 'pending' end
   where id = inv.id;
  perform public.team_log(inv.team_id, 'member_joined', jsonb_build_object('via', 'link'));
  return jsonb_build_object('teamId', inv.team_id, 'role', inv.role);
end $$;

create or replace function public.team_revoke_invite(
  p_invite uuid, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare inv public.team_invites%rowtype;
begin
  select * into inv from public.team_invites where id = p_invite;
  if not found then raise exception 'invite_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(inv.team_id, 'admin', p_edition);
  update public.team_invites set status = 'revoked' where id = p_invite and status = 'pending';
  return jsonb_build_object('revoked', true);
end $$;

-- Role change / kick / suspend / transfer. Owner cannot be kicked or demoted
-- except by transferring ownership; admins cannot touch owner or other admins.
create or replace function public.team_set_member(
  p_team uuid, p_user uuid, p_action text, p_role text default null,
  p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare my text; target public.team_members%rowtype;
begin
  my := public.team_require_role(p_team, 'admin', p_edition);
  select * into target from public.team_members
   where team_id = p_team and user_id = p_user for update;
  if not found then raise exception 'member_not_found' using errcode = 'P0002'; end if;
  if target.role = 'owner' and p_action <> 'transfer' then
    raise exception 'owner_protected' using errcode = '42501';
  end if;
  if my <> 'owner' and public.team_role_rank(target.role) >= public.team_role_rank(my) then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  case p_action
    when 'role' then
      if p_role not in ('admin', 'editor', 'viewer') then
        raise exception 'bad_role' using errcode = '22023';
      end if;
      if my <> 'owner' and p_role = 'admin' then
        raise exception 'team_forbidden' using errcode = '42501';
      end if;
      update public.team_members set role = p_role where team_id = p_team and user_id = p_user;
      insert into public.team_notifications (user_id, kind, team_id, payload)
      values (p_user, 'role', p_team, jsonb_build_object('role', p_role));
    when 'kick' then
      delete from public.team_members where team_id = p_team and user_id = p_user;
      delete from public.team_presence pp using public.team_projects tp
       where pp.project_id = tp.id and tp.team_id = p_team and pp.user_id = p_user;
      insert into public.team_notifications (user_id, kind, team_id, payload)
      values (p_user, 'kick', p_team, '{}'::jsonb);
    when 'suspend' then
      update public.team_members set status = 'suspended'
       where team_id = p_team and user_id = p_user;
      insert into public.team_notifications (user_id, kind, team_id, payload)
      values (p_user, 'suspend', p_team, '{}'::jsonb);
    when 'unsuspend' then
      update public.team_members set status = 'active'
       where team_id = p_team and user_id = p_user;
    when 'transfer' then
      if my <> 'owner' then raise exception 'team_forbidden' using errcode = '42501'; end if;
      if target.status <> 'active' then
        raise exception 'member_suspended' using errcode = '42501';
      end if;
      update public.team_members set role = 'admin'
       where team_id = p_team and user_id = auth.uid();
      update public.team_members set role = 'owner'
       where team_id = p_team and user_id = p_user;
      update public.teams set owner_id = p_user where id = p_team;
    else
      raise exception 'bad_action' using errcode = '22023';
  end case;
  perform public.team_log(p_team, 'member_' || p_action,
    jsonb_build_object('userId', p_user, 'role', p_role));
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.team_leave(p_team uuid, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_flag(p_edition);
  if public.team_my_role(p_team) = 'owner' then
    raise exception 'owner_must_transfer' using errcode = '42501';
  end if;
  delete from public.team_members where team_id = p_team and user_id = auth.uid();
  perform public.team_log(p_team, 'member_left', '{}'::jsonb);
  return jsonb_build_object('ok', true);
end $$;

-- ---------------------------------------------------------- project RPCs --
-- Share a project into a team (Editor+). Initial files arrive as
-- [{path, content}] and become version 0 snapshots + history rows.
create or replace function public.team_share_project(
  p_team uuid, p_name text, p_local_ref text default null,
  p_files jsonb default '[]'::jsonb, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare proj public.team_projects%rowtype; f jsonb;
begin
  perform public.team_require_role(p_team, 'editor', p_edition);
  insert into public.team_projects (team_id, name, local_ref, created_by)
  values (p_team, trim(p_name), p_local_ref, auth.uid()) returning * into proj;
  for f in select * from jsonb_array_elements(coalesce(p_files, '[]'::jsonb)) loop
    insert into public.team_files (project_id, path, content, version, updated_by)
    values (proj.id, f->>'path', coalesce(f->>'content', ''), 0, auth.uid())
    on conflict (project_id, path) do nothing;
    insert into public.team_history (project_id, path, author, content, file_version)
    values (proj.id, f->>'path', auth.uid(), coalesce(f->>'content', ''), 0);
    insert into public.team_ops (project_id, path, author, file_version, kind, op)
    values (proj.id, f->>'path', auth.uid(), 0, 'create', '{}'::jsonb);
  end loop;
  perform public.team_log(p_team, 'project_shared',
    jsonb_build_object('projectId', proj.id, 'name', proj.name));
  return jsonb_build_object('projectId', proj.id, 'teamId', p_team, 'name', proj.name);
end $$;

create or replace function public.team_projects_list(p_team uuid, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  return coalesce((select jsonb_agg(x order by x->>'name') from (
    select jsonb_build_object('projectId', tp.id, 'teamId', tp.team_id, 'name', tp.name,
      'localRef', tp.local_ref, 'createdBy', tp.created_by,
      'fileCount', (select count(*) from public.team_files tf where tf.project_id = tp.id),
      'lastSeq', coalesce((select max(seq) from public.team_ops o where o.project_id = tp.id), 0)) x
    from public.team_projects tp where tp.team_id = p_team) s), '[]'::jsonb);
end $$;

create or replace function public.team_project_snapshot(
  p_project uuid, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'viewer', p_edition);
  return jsonb_build_object(
    'projectId', p_project, 'teamId', team,
    'lastSeq', coalesce((select max(seq) from public.team_ops where project_id = p_project), 0),
    'files', coalesce((select jsonb_agg(jsonb_build_object(
        'path', path, 'content', content, 'version', version) order by path)
      from public.team_files where project_id = p_project), '[]'::jsonb));
end $$;

-- Apply one component op (ot-text model: [{r:n}|{i:"text"}|{d:n}, ...]).
-- Viewer is rejected HERE even from a modified client. If the file moved on
-- since p_base_version, returns {conflict:true, ops:[...intervening...],
-- version} and applies nothing; the client OT-transforms its pending op
-- against the intervening ops and resubmits (the offline queue replays
-- through exactly this path after reconnect). The server applies the op to
-- its stored content so the snapshot is always the converged text.
create or replace function public.team_apply_ops(
  p_project uuid, p_path text, p_base_version bigint, p_op jsonb,
  p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
        file_row public.team_files%rowtype; comp jsonb; txt text := '';
        pos int := 0; n int; new_version bigint; new_seq bigint;
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'editor', p_edition);
  select * into file_row from public.team_files
   where project_id = p_project and path = p_path for update;
  if not found then raise exception 'file_not_found' using errcode = 'P0002'; end if;
  if file_row.version <> p_base_version then
    return jsonb_build_object('conflict', true, 'version', file_row.version,
      'ops', coalesce((select jsonb_agg(jsonb_build_object(
          'seq', seq, 'author', author, 'fileVersion', file_version, 'op', op)
          order by file_version)
        from public.team_ops
        where project_id = p_project and path = p_path and kind = 'edit'
          and file_version > p_base_version), '[]'::jsonb));
  end if;
  for comp in select * from jsonb_array_elements(coalesce(p_op, '[]'::jsonb)) loop
    if comp ? 'r' then
      n := greatest(0, coalesce((comp->>'r')::int, 0));
      txt := txt || substring(file_row.content from pos + 1 for n);
      pos := pos + n;
    elsif comp ? 'i' then
      txt := txt || coalesce(comp->>'i', '');
    elsif comp ? 'd' then
      pos := pos + greatest(0, coalesce((comp->>'d')::int, 0));
    else
      raise exception 'bad_op' using errcode = '22023';
    end if;
  end loop;
  -- Implicit trailing retain.
  txt := txt || substring(file_row.content from pos + 1);
  new_version := file_row.version + 1;
  update public.team_files set content = txt, version = new_version,
    updated_by = auth.uid(), updated_at = now()
   where project_id = p_project and path = p_path;
  insert into public.team_ops (project_id, path, author, file_version, kind, op)
  values (p_project, p_path, auth.uid(), new_version, 'edit', coalesce(p_op, '[]'::jsonb))
  returning seq into new_seq;
  insert into public.team_history (project_id, path, author, content, file_version)
  values (p_project, p_path, auth.uid(), txt, new_version);
  return jsonb_build_object('conflict', false, 'version', new_version, 'seq', new_seq);
end $$;

-- Ops after a seq cursor: reconnect resync + realtime-gap backfill.
create or replace function public.team_ops_since(
  p_project uuid, p_after_seq bigint default 0, p_limit integer default 500,
  p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'viewer', p_edition);
  return coalesce((select jsonb_agg(x order by (x->>'seq')::bigint) from (
    select jsonb_build_object('seq', seq, 'path', path, 'author', author,
      'fileVersion', file_version, 'kind', kind, 'op', op, 'createdAt', created_at) x
    from public.team_ops where project_id = p_project and seq > coalesce(p_after_seq, 0)
    order by seq limit least(greatest(coalesce(p_limit, 500), 1), 2000)) s), '[]'::jsonb);
end $$;

-- File create/delete/rename sync (Editor+), recorded in the op log.
create or replace function public.team_file_op(
  p_project uuid, p_kind text, p_path text, p_new_path text default null,
  p_content text default '', p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project); new_seq bigint;
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'editor', p_edition);
  if p_kind = 'create' then
    insert into public.team_files (project_id, path, content, version, updated_by)
    values (p_project, p_path, coalesce(p_content, ''), 0, auth.uid())
    on conflict (project_id, path) do nothing;
    insert into public.team_history (project_id, path, author, content, file_version)
    values (p_project, p_path, auth.uid(), coalesce(p_content, ''), 0);
  elsif p_kind = 'delete' then
    delete from public.team_files where project_id = p_project and path = p_path;
  elsif p_kind = 'rename' then
    if p_new_path is null or trim(p_new_path) = '' then
      raise exception 'bad_path' using errcode = '22023';
    end if;
    update public.team_files set path = p_new_path, updated_by = auth.uid(), updated_at = now()
     where project_id = p_project and path = p_path;
    update public.team_comments set path = p_new_path
     where project_id = p_project and path = p_path;
  else
    raise exception 'bad_kind' using errcode = '22023';
  end if;
  insert into public.team_ops (project_id, path, author, kind, op)
  values (p_project, p_path, auth.uid(), p_kind,
          jsonb_build_object('newPath', p_new_path))
  returning seq into new_seq;
  perform public.team_log(team, 'file_' || p_kind,
    jsonb_build_object('projectId', p_project, 'path', p_path, 'newPath', p_new_path));
  return jsonb_build_object('seq', new_seq);
end $$;

-- Presence heartbeat + read (colored cursors/selections, follow-teammate).
create or replace function public.team_presence_beat(
  p_project uuid, p_path text default null, p_cursor integer default null,
  p_sel_start integer default null, p_sel_end integer default null,
  p_following uuid default null, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'viewer', p_edition);
  insert into public.team_presence (project_id, user_id, path, cursor_offset,
    selection_start, selection_end, following, updated_at)
  values (p_project, auth.uid(), p_path, p_cursor, p_sel_start, p_sel_end, p_following, now())
  on conflict (project_id, user_id) do update set path = excluded.path,
    cursor_offset = excluded.cursor_offset, selection_start = excluded.selection_start,
    selection_end = excluded.selection_end, following = excluded.following, updated_at = now();
  return public.team_presence_list(p_project, p_edition);
end $$;

create or replace function public.team_presence_list(
  p_project uuid, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'viewer', p_edition);
  return coalesce((select jsonb_agg(x) from (
    select jsonb_build_object('userId', pr.user_id, 'path', pr.path,
      'cursor', pr.cursor_offset, 'selectionStart', pr.selection_start,
      'selectionEnd', pr.selection_end, 'following', pr.following,
      'color', m.color, 'handle', sp.handle, 'displayName', sp.display_name,
      'avatarUrl', sp.avatar_url, 'role', m.role) x
    from public.team_presence pr
    join public.team_members m on m.team_id = team and m.user_id = pr.user_id
      and m.status = 'active'
    left join public.store_publishers sp on sp.id = pr.user_id
    where pr.project_id = p_project and pr.updated_at > now() - interval '30 seconds') s),
    '[]'::jsonb);
end $$;

-- --------------------------------------------------------- comments -------
-- Line comments with @handle mentions -> notifications. Viewer+ may comment
-- (reviewing is the Viewer's job); resolving needs author or Editor+.
create or replace function public.team_comment_add(
  p_project uuid, p_path text, p_line integer, p_body text,
  p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
        c public.team_comments%rowtype; mention text; target uuid;
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'viewer', p_edition);
  insert into public.team_comments (project_id, path, line, author, body)
  values (p_project, p_path, greatest(p_line, 1), auth.uid(), trim(p_body))
  returning * into c;
  for mention in select distinct lower(m[1])
                 from regexp_matches(p_body, '@([A-Za-z0-9_.-]{2,40})', 'g') m loop
    select sp.id into target from public.store_publishers sp
     where lower(sp.handle) = mention
       and exists (select 1 from public.team_members tm
                   where tm.team_id = team and tm.user_id = sp.id and tm.status = 'active');
    if target is not null and target <> auth.uid() then
      insert into public.team_notifications (user_id, kind, team_id, payload)
      values (target, 'mention', team, jsonb_build_object(
        'commentId', c.id, 'projectId', p_project, 'path', p_path, 'line', c.line));
    end if;
  end loop;
  perform public.team_log(team, 'comment_added',
    jsonb_build_object('projectId', p_project, 'path', p_path, 'line', c.line));
  return jsonb_build_object('commentId', c.id);
end $$;

create or replace function public.team_comments_list(
  p_project uuid, p_path text default null, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'viewer', p_edition);
  return coalesce((select jsonb_agg(x order by x->>'createdAt') from (
    select jsonb_build_object('commentId', c.id, 'path', c.path, 'line', c.line,
      'author', c.author, 'handle', sp.handle, 'displayName', sp.display_name,
      'avatarUrl', sp.avatar_url, 'body', c.body, 'resolved', c.resolved,
      'createdAt', c.created_at) x
    from public.team_comments c
    left join public.store_publishers sp on sp.id = c.author
    where c.project_id = p_project and (p_path is null or c.path = p_path)) s), '[]'::jsonb);
end $$;

create or replace function public.team_comment_resolve(
  p_comment uuid, p_resolved boolean default true, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare c public.team_comments%rowtype; team uuid; my text;
begin
  select * into c from public.team_comments where id = p_comment;
  if not found then raise exception 'comment_not_found' using errcode = 'P0002'; end if;
  team := public.team_project_team(c.project_id);
  my := public.team_require_role(team, 'viewer', p_edition);
  if c.author <> auth.uid() and public.team_role_rank(my) < public.team_role_rank('editor') then
    raise exception 'team_forbidden' using errcode = '42501';
  end if;
  update public.team_comments set resolved = p_resolved,
    resolved_by = case when p_resolved then auth.uid() else null end where id = p_comment;
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------- history/activity/etc ---
create or replace function public.team_history_list(
  p_project uuid, p_path text, p_limit integer default 50, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare team uuid := public.team_project_team(p_project);
begin
  if team is null then raise exception 'project_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(team, 'viewer', p_edition);
  return coalesce((select jsonb_agg(x order by (x->>'id')::bigint desc) from (
    select jsonb_build_object('id', h.id, 'author', h.author, 'handle', sp.handle,
      'displayName', sp.display_name, 'avatarUrl', sp.avatar_url,
      'fileVersion', h.file_version, 'sizeChars', char_length(h.content),
      'createdAt', h.created_at) x
    from public.team_history h
    left join public.store_publishers sp on sp.id = h.author
    where h.project_id = p_project and h.path = p_path
    order by h.id desc limit least(greatest(coalesce(p_limit, 50), 1), 200)) s), '[]'::jsonb);
end $$;

create or replace function public.team_history_text(
  p_history_id bigint, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
declare h public.team_history%rowtype;
begin
  select * into h from public.team_history where id = p_history_id;
  if not found then raise exception 'history_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(public.team_project_team(h.project_id), 'viewer', p_edition);
  return jsonb_build_object('id', h.id, 'content', h.content, 'fileVersion', h.file_version);
end $$;

-- Restore = a new edit op (Editor+), never a rewrite of history.
create or replace function public.team_history_restore(
  p_history_id bigint, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare h public.team_history%rowtype; cur public.team_files%rowtype;
        new_version bigint; new_seq bigint;
begin
  select * into h from public.team_history where id = p_history_id;
  if not found then raise exception 'history_not_found' using errcode = 'P0002'; end if;
  perform public.team_require_role(public.team_project_team(h.project_id), 'editor', p_edition);
  select * into cur from public.team_files
   where project_id = h.project_id and path = h.path for update;
  if not found then raise exception 'file_not_found' using errcode = 'P0002'; end if;
  new_version := cur.version + 1;
  update public.team_files set content = h.content, version = new_version,
    updated_by = auth.uid(), updated_at = now()
   where project_id = h.project_id and path = h.path;
  insert into public.team_ops (project_id, path, author, file_version, kind, op)
  values (h.project_id, h.path, auth.uid(), new_version, 'edit',
          jsonb_build_object('restoreOf', h.id, 'content', h.content))
  returning seq into new_seq;
  insert into public.team_history (project_id, path, author, content, file_version)
  values (h.project_id, h.path, auth.uid(), h.content, new_version);
  return jsonb_build_object('version', new_version, 'seq', new_seq);
end $$;

create or replace function public.team_activity_list(
  p_team uuid, p_limit integer default 100, p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_role(p_team, 'viewer', p_edition);
  return coalesce((select jsonb_agg(x order by (x->>'id')::bigint desc) from (
    select jsonb_build_object('id', a.id, 'actor', a.actor, 'handle', sp.handle,
      'displayName', sp.display_name, 'avatarUrl', sp.avatar_url,
      'kind', a.kind, 'detail', a.detail, 'createdAt', a.created_at) x
    from public.team_activity a
    left join public.store_publishers sp on sp.id = a.actor
    where a.team_id = p_team order by a.id desc
    limit least(greatest(coalesce(p_limit, 100), 1), 500)) s), '[]'::jsonb);
end $$;

create or replace function public.team_notifications_list(
  p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_flag(p_edition);
  return coalesce((select jsonb_agg(x order by (x->>'id')::bigint desc) from (
    select jsonb_build_object('id', n.id, 'kind', n.kind, 'teamId', n.team_id,
      'teamName', t.name, 'payload', n.payload, 'read', n.read_at is not null,
      'createdAt', n.created_at) x
    from public.team_notifications n
    left join public.teams t on t.id = n.team_id
    where n.user_id = auth.uid() order by n.id desc limit 100) s), '[]'::jsonb);
end $$;

create or replace function public.team_notifications_read(p_ids bigint[])
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
begin
  if auth.uid() is null then raise exception 'sign_in_required' using errcode = '42501'; end if;
  update public.team_notifications set read_at = now()
   where user_id = auth.uid() and id = any (coalesce(p_ids, '{}'));
  return jsonb_build_object('ok', true);
end $$;

-- ------------------------------------------------------------ grants ------
revoke all on public.team_feature_flags, public.team_flag_audit, public.teams,
  public.team_members, public.team_invites, public.team_projects,
  public.team_files, public.team_ops, public.team_comments,
  public.team_notifications, public.team_activity, public.team_presence,
  public.team_history from anon, authenticated;
grant select on public.team_feature_flags, public.team_flag_audit, public.teams,
  public.team_members, public.team_invites, public.team_projects,
  public.team_files, public.team_ops, public.team_comments,
  public.team_notifications, public.team_activity, public.team_presence,
  public.team_history to authenticated;

commit;
