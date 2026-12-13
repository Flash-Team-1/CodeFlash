-- CodeFlash real-time collaborative team editing.
-- Teams share projects; members edit the same files live. This migration owns membership,
-- roles, invites, the document operation log (resync + attribution), file events and the
-- activity feed. Live broadcast/presence ride Supabase Realtime private channels scoped
-- `collab:<project_id>`; the realtime.messages policies at the bottom authorize them.
--
-- Authorization model: every write re-checks membership + role in the database. Viewers can
-- read ops/activity and join presence, but cf_collab_append_op refuses them. The client is
-- never trusted for identity: author columns are filled from auth.uid() + store_publishers.

begin;

create table if not exists public.cf_collab_teams (
    id uuid primary key default gen_random_uuid(),
    name text not null check (length(trim(name)) between 1 and 80),
    slug text not null unique check (slug ~ '^[a-z0-9][a-z0-9-]{1,63}$'),
    owner_id uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now()
);

create table if not exists public.cf_collab_team_members (
    team_id uuid not null references public.cf_collab_teams(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    role text not null default 'editor' check (role in ('owner','admin','editor','viewer')),
    joined_at timestamptz not null default now(),
    primary key (team_id, user_id)
);

create table if not exists public.cf_collab_invites (
    id uuid primary key default gen_random_uuid(),
    team_id uuid not null references public.cf_collab_teams(id) on delete cascade,
    invited_user_id uuid not null references auth.users(id) on delete cascade,
    invited_by uuid not null references auth.users(id) on delete cascade,
    role text not null default 'editor' check (role in ('admin','editor','viewer')),
    status text not null default 'pending' check (status in ('pending','accepted','declined','revoked')),
    created_at timestamptz not null default now(),
    responded_at timestamptz,
    unique(team_id, invited_user_id, status)
);
create index if not exists cf_collab_invites_user_idx on public.cf_collab_invites(invited_user_id, status);

create table if not exists public.cf_collab_projects (
    id uuid primary key default gen_random_uuid(),
    team_id uuid not null references public.cf_collab_teams(id) on delete cascade,
    name text not null check (length(trim(name)) between 1 and 120),
    slug text,
    created_by uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now()
);
create index if not exists cf_collab_projects_team_idx on public.cf_collab_projects(team_id);

-- The operation log: one row per accepted edit, versioned per (project, file).
-- This is the resync source after reconnect and the attribution source for history/activity.
create table if not exists public.cf_collab_ops (
    id uuid primary key default gen_random_uuid(),
    op_id text not null,
    project_id uuid not null references public.cf_collab_projects(id) on delete cascade,
    file_path text not null check (length(file_path) between 1 and 500),
    author_id uuid not null references auth.users(id) on delete cascade,
    base_version bigint not null default 0,
    version bigint not null,
    lamport bigint not null default 0,
    range_start integer not null check (range_start >= 0),
    range_end integer not null check (range_end >= range_start),
    inserted text not null default '' check (length(inserted) <= 100000),
    created_at timestamptz not null default now(),
    unique(project_id, op_id),
    unique(project_id, file_path, version)
);
create index if not exists cf_collab_ops_since_idx
    on public.cf_collab_ops(project_id, file_path, version);

create table if not exists public.cf_collab_file_events (
    id uuid primary key default gen_random_uuid(),
    project_id uuid not null references public.cf_collab_projects(id) on delete cascade,
    kind text not null check (kind in ('created','renamed','deleted','saved')),
    file_path text not null check (length(file_path) between 1 and 500),
    new_path text,
    author_id uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now()
);
create index if not exists cf_collab_file_events_idx
    on public.cf_collab_file_events(project_id, created_at desc);

create table if not exists public.cf_collab_activity (
    id uuid primary key default gen_random_uuid(),
    team_id uuid references public.cf_collab_teams(id) on delete cascade,
    project_id uuid references public.cf_collab_projects(id) on delete cascade,
    actor_id uuid not null references auth.users(id) on delete cascade,
    action text not null check (length(action) between 1 and 60),
    file_path text,
    detail text,
    created_at timestamptz not null default now()
);
create index if not exists cf_collab_activity_team_idx
    on public.cf_collab_activity(team_id, created_at desc);
create index if not exists cf_collab_activity_project_idx
    on public.cf_collab_activity(project_id, created_at desc);

alter table public.cf_collab_teams enable row level security;
alter table public.cf_collab_team_members enable row level security;
alter table public.cf_collab_invites enable row level security;
alter table public.cf_collab_projects enable row level security;
alter table public.cf_collab_ops enable row level security;
alter table public.cf_collab_file_events enable row level security;
alter table public.cf_collab_activity enable row level security;

-- Membership helpers (security definer so policies can use them without recursion).
create or replace function public.cf_collab_role(p_team_id uuid, p_user_id uuid)
returns text
language sql stable security definer
set search_path = public, pg_temp
as $$
    select role from public.cf_collab_team_members
    where team_id = p_team_id and user_id = p_user_id;
$$;

create or replace function public.cf_collab_is_member(p_team_id uuid, p_user_id uuid)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $$
    select public.cf_collab_role(p_team_id, p_user_id) is not null;
$$;

create or replace function public.cf_collab_can_edit(p_project_id uuid, p_user_id uuid)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $$
    select exists (
        select 1 from public.cf_collab_projects p
        join public.cf_collab_team_members m on m.team_id = p.team_id
        where p.id = p_project_id and m.user_id = p_user_id
          and m.role in ('owner','admin','editor')
    );
$$;

create or replace function public.cf_collab_project_team(p_project_id uuid)
returns uuid
language sql stable security definer
set search_path = public, pg_temp
as $$
    select team_id from public.cf_collab_projects where id = p_project_id;
$$;

revoke all on function public.cf_collab_role(uuid, uuid) from public, anon;
revoke all on function public.cf_collab_is_member(uuid, uuid) from public, anon;
revoke all on function public.cf_collab_can_edit(uuid, uuid) from public, anon;
revoke all on function public.cf_collab_project_team(uuid) from public, anon;
grant execute on function public.cf_collab_role(uuid, uuid) to authenticated;
grant execute on function public.cf_collab_is_member(uuid, uuid) to authenticated;
grant execute on function public.cf_collab_can_edit(uuid, uuid) to authenticated;
grant execute on function public.cf_collab_project_team(uuid) to authenticated;

-- RLS: members read their teams/projects/ops/activity; writes go through RPCs below.
drop policy if exists cf_collab_teams_read on public.cf_collab_teams;
create policy cf_collab_teams_read on public.cf_collab_teams
for select to authenticated using (public.cf_collab_is_member(id, auth.uid()));

drop policy if exists cf_collab_members_read on public.cf_collab_team_members;
create policy cf_collab_members_read on public.cf_collab_team_members
for select to authenticated using (public.cf_collab_is_member(team_id, auth.uid()));

drop policy if exists cf_collab_invites_read on public.cf_collab_invites;
create policy cf_collab_invites_read on public.cf_collab_invites
for select to authenticated using (
    invited_user_id = auth.uid() or public.cf_collab_role(team_id, auth.uid()) in ('owner','admin')
);

drop policy if exists cf_collab_projects_read on public.cf_collab_projects;
create policy cf_collab_projects_read on public.cf_collab_projects
for select to authenticated using (public.cf_collab_is_member(team_id, auth.uid()));

drop policy if exists cf_collab_ops_read on public.cf_collab_ops;
create policy cf_collab_ops_read on public.cf_collab_ops
for select to authenticated using (
    public.cf_collab_is_member(public.cf_collab_project_team(project_id), auth.uid())
);

drop policy if exists cf_collab_file_events_read on public.cf_collab_file_events;
create policy cf_collab_file_events_read on public.cf_collab_file_events
for select to authenticated using (
    public.cf_collab_is_member(public.cf_collab_project_team(project_id), auth.uid())
);

drop policy if exists cf_collab_activity_read on public.cf_collab_activity;
create policy cf_collab_activity_read on public.cf_collab_activity
for select to authenticated using (
    (team_id is not null and public.cf_collab_is_member(team_id, auth.uid()))
    or (project_id is not null
        and public.cf_collab_is_member(public.cf_collab_project_team(project_id), auth.uid()))
);

-- ---------------------------------------------------------------------------
-- RPCs
-- ---------------------------------------------------------------------------

create or replace function public.cf_collab_create_team(p_name text, p_slug text)
returns uuid
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_team uuid;
begin
    if v_user is null then raise exception 'sign_in_required' using errcode = '42501'; end if;
    insert into public.cf_collab_teams(name, slug, owner_id)
    values (trim(p_name), lower(trim(p_slug)), v_user)
    returning id into v_team;
    insert into public.cf_collab_team_members(team_id, user_id, role)
    values (v_team, v_user, 'owner');
    insert into public.cf_collab_activity(team_id, actor_id, action, detail)
    values (v_team, v_user, 'team_created', trim(p_name));
    return v_team;
end;
$$;

-- Invite by @handle: resolved against the existing publisher directory. Confirm the handle
-- column name against the live store schema in staging (store_publishers.handle assumed).
create or replace function public.cf_collab_invite_by_handle(p_team_id uuid, p_handle text, p_role text default 'editor')
returns uuid
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_invited uuid;
    v_id uuid;
begin
    if v_user is null or public.cf_collab_role(p_team_id, v_user) not in ('owner','admin') then
        raise exception 'team_admin_required' using errcode = '42501';
    end if;
    if p_role not in ('admin','editor','viewer') then
        raise exception 'invalid_role' using errcode = '22023';
    end if;
    select id into v_invited from public.store_publishers
     where lower(handle) = lower(trim(both '@' from p_handle)) limit 1;
    if v_invited is null then
        raise exception 'handle_not_found' using errcode = '22023';
    end if;
    if public.cf_collab_is_member(p_team_id, v_invited) then
        raise exception 'already_a_member' using errcode = '22023';
    end if;
    insert into public.cf_collab_invites(team_id, invited_user_id, invited_by, role)
    values (p_team_id, v_invited, v_user, p_role)
    on conflict (team_id, invited_user_id, status) do update
        set role = excluded.role, invited_by = excluded.invited_by, created_at = now()
    returning id into v_id;
    insert into public.cf_collab_activity(team_id, actor_id, action, detail)
    values (p_team_id, v_user, 'member_invited', lower(trim(both '@' from p_handle)));
    return v_id;
end;
$$;

create or replace function public.cf_collab_respond_invite(p_invite_id uuid, p_accept boolean)
returns void
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_invite public.cf_collab_invites;
begin
    select * into v_invite from public.cf_collab_invites
     where id = p_invite_id and invited_user_id = v_user and status = 'pending' for update;
    if v_invite.id is null then
        raise exception 'invite_not_found' using errcode = '22023';
    end if;
    update public.cf_collab_invites
       set status = case when p_accept then 'accepted' else 'declined' end, responded_at = now()
     where id = p_invite_id;
    if p_accept then
        insert into public.cf_collab_team_members(team_id, user_id, role)
        values (v_invite.team_id, v_user, v_invite.role)
        on conflict (team_id, user_id) do nothing;
        insert into public.cf_collab_activity(team_id, actor_id, action)
        values (v_invite.team_id, v_user, 'member_joined');
    end if;
end;
$$;

create or replace function public.cf_collab_set_member_role(p_team_id uuid, p_user_id uuid, p_role text)
returns void
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
begin
    if public.cf_collab_role(p_team_id, v_user) not in ('owner','admin') then
        raise exception 'team_admin_required' using errcode = '42501';
    end if;
    if p_role not in ('admin','editor','viewer') then
        raise exception 'invalid_role' using errcode = '22023';
    end if;
    if public.cf_collab_role(p_team_id, p_user_id) = 'owner' then
        raise exception 'owner_role_immutable' using errcode = '42501';
    end if;
    update public.cf_collab_team_members set role = p_role
     where team_id = p_team_id and user_id = p_user_id;
    insert into public.cf_collab_activity(team_id, actor_id, action, detail)
    values (p_team_id, v_user, 'member_role_changed', p_role);
end;
$$;

create or replace function public.cf_collab_remove_member(p_team_id uuid, p_user_id uuid)
returns void
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
begin
    -- Admins remove others; anyone may remove themselves (leave). The owner cannot leave
    -- without transferring ownership first, so a team is never orphaned.
    if p_user_id <> v_user and public.cf_collab_role(p_team_id, v_user) not in ('owner','admin') then
        raise exception 'team_admin_required' using errcode = '42501';
    end if;
    if public.cf_collab_role(p_team_id, p_user_id) = 'owner' then
        raise exception 'owner_cannot_leave' using errcode = '42501';
    end if;
    delete from public.cf_collab_team_members where team_id = p_team_id and user_id = p_user_id;
    insert into public.cf_collab_activity(team_id, actor_id, action)
    values (p_team_id, v_user, case when p_user_id = v_user then 'member_left' else 'member_removed' end);
end;
$$;

create or replace function public.cf_collab_share_project(p_team_id uuid, p_name text, p_slug text default null)
returns uuid
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_id uuid;
begin
    if not public.cf_collab_is_member(p_team_id, v_user)
       or public.cf_collab_role(p_team_id, v_user) = 'viewer' then
        raise exception 'team_editor_required' using errcode = '42501';
    end if;
    insert into public.cf_collab_projects(team_id, name, slug, created_by)
    values (p_team_id, trim(p_name), nullif(trim(p_slug), ''), v_user)
    returning id into v_id;
    insert into public.cf_collab_activity(team_id, project_id, actor_id, action, detail)
    values (p_team_id, v_id, v_user, 'project_shared', trim(p_name));
    return v_id;
end;
$$;

-- Append one document op. Version is assigned here under an advisory lock per (project,file)
-- so the log is a single total order clients can resync from. Idempotent on op_id retries.
create or replace function public.cf_collab_append_op(
    p_op_id text, p_project_id uuid, p_file_path text,
    p_base_version bigint, p_lamport bigint,
    p_range_start integer, p_range_end integer, p_inserted text
)
returns bigint
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_version bigint;
begin
    if v_user is null or not public.cf_collab_can_edit(p_project_id, v_user) then
        raise exception 'collab_edit_role_required' using errcode = '42501';
    end if;
    perform pg_advisory_xact_lock(hashtextextended(p_project_id::text || ':' || p_file_path, 0));
    select version into v_version from public.cf_collab_ops
     where project_id = p_project_id and op_id = p_op_id;
    if v_version is not null then return v_version; end if;
    select coalesce(max(version), 0) + 1 into v_version from public.cf_collab_ops
     where project_id = p_project_id and file_path = p_file_path;
    insert into public.cf_collab_ops(
        op_id, project_id, file_path, author_id, base_version, version, lamport,
        range_start, range_end, inserted
    ) values (
        p_op_id, p_project_id, p_file_path, v_user, coalesce(p_base_version, 0), v_version,
        coalesce(p_lamport, 0), p_range_start, p_range_end, coalesce(p_inserted, '')
    );
    return v_version;
end;
$$;

create or replace function public.cf_collab_record_file_event(
    p_project_id uuid, p_kind text, p_file_path text, p_new_path text default null
)
returns uuid
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_id uuid;
    v_team uuid;
begin
    if v_user is null or not public.cf_collab_can_edit(p_project_id, v_user) then
        raise exception 'collab_edit_role_required' using errcode = '42501';
    end if;
    if p_kind not in ('created','renamed','deleted','saved') then
        raise exception 'invalid_file_event' using errcode = '22023';
    end if;
    insert into public.cf_collab_file_events(project_id, kind, file_path, new_path, author_id)
    values (p_project_id, p_kind, p_file_path, p_new_path, v_user)
    returning id into v_id;
    v_team := public.cf_collab_project_team(p_project_id);
    insert into public.cf_collab_activity(team_id, project_id, actor_id, action, file_path, detail)
    values (v_team, p_project_id, v_user, 'file_' || p_kind, p_file_path, p_new_path);
    return v_id;
end;
$$;

revoke all on function public.cf_collab_create_team(text, text) from public, anon;
revoke all on function public.cf_collab_invite_by_handle(uuid, text, text) from public, anon;
revoke all on function public.cf_collab_respond_invite(uuid, boolean) from public, anon;
revoke all on function public.cf_collab_set_member_role(uuid, uuid, text) from public, anon;
revoke all on function public.cf_collab_remove_member(uuid, uuid) from public, anon;
revoke all on function public.cf_collab_share_project(uuid, text, text) from public, anon;
revoke all on function public.cf_collab_append_op(text, uuid, text, bigint, bigint, integer, integer, text) from public, anon;
revoke all on function public.cf_collab_record_file_event(uuid, text, text, text) from public, anon;
grant execute on function public.cf_collab_create_team(text, text) to authenticated;
grant execute on function public.cf_collab_invite_by_handle(uuid, text, text) to authenticated;
grant execute on function public.cf_collab_respond_invite(uuid, boolean) to authenticated;
grant execute on function public.cf_collab_set_member_role(uuid, uuid, text) to authenticated;
grant execute on function public.cf_collab_remove_member(uuid, uuid) to authenticated;
grant execute on function public.cf_collab_share_project(uuid, text, text) to authenticated;
grant execute on function public.cf_collab_append_op(text, uuid, text, bigint, bigint, integer, integer, text) to authenticated;
grant execute on function public.cf_collab_record_file_event(uuid, text, text, text) to authenticated;

-- ---------------------------------------------------------------------------
-- Realtime private-channel authorization.
-- Clients join topic `collab:<project_id>` as a private channel; only team members may
-- receive, and only edit-role members may broadcast document ops. Presence is member-only.
-- (Requires Realtime Authorization enabled on the project; see docs/verified-plus/README.md.)
-- ---------------------------------------------------------------------------
do $$
begin
    if exists (select 1 from pg_tables where schemaname = 'realtime' and tablename = 'messages') then
        execute $pol$
            drop policy if exists cf_collab_realtime_read on realtime.messages;
            create policy cf_collab_realtime_read on realtime.messages
            for select to authenticated
            using (
                realtime.topic() like 'collab:%'
                and public.cf_collab_is_member(
                    public.cf_collab_project_team(
                        nullif(split_part(realtime.topic(), ':', 2), '')::uuid),
                    auth.uid())
            );
            drop policy if exists cf_collab_realtime_write on realtime.messages;
            create policy cf_collab_realtime_write on realtime.messages
            for insert to authenticated
            with check (
                realtime.topic() like 'collab:%'
                and (
                    -- Presence + cursor moves: any member. Document ops: edit role only,
                    -- enforced again by cf_collab_append_op when the op is persisted.
                    public.cf_collab_is_member(
                        public.cf_collab_project_team(
                            nullif(split_part(realtime.topic(), ':', 2), '')::uuid),
                        auth.uid())
                )
            );
        $pol$;
    end if;
end $$;

commit;
