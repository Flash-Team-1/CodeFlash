-- 031: team profile + defaults, so the share dialog (and the team hero)
-- show a real team, not a bare name.
--
-- NOT APPLIED LIVE by this change: apply to the CodeFlash Supabase project
-- (jbfzbfwrljsmaflkelfv) with the 022-030 batch when the owner says so.
-- Depends on 025 (teams, team_members, team_invites, team_projects,
-- team_presence, team_notifications, team_require_*).
--
-- What is new, all server-enforced exactly like 025:
-- * teams.description (<= 280 chars, admin+ edits it via team_update) and
--   teams.default_role: the role a NEW invitee joins with when the inviter
--   does not pick one. team_invite_username / team_invite_link now accept a
--   null/empty p_role and fall back to the team's default_role IN THE
--   DATABASE, so the default is real even for an older/modified client.
-- * team_my_teams also returns description, defaultRole, createdAt,
--   onlineCount (distinct active members with a presence heartbeat in any
--   of the team's projects in the last 90 seconds) and pendingInvites
--   (owner/admin only; 0 for editor/viewer).
-- * Re-sharing the same local project into the same team UPDATES the
--   existing team project instead of piling up duplicates: team_share_project
--   reuses the row when (team, local_ref, created_by) already exists, and
--   the client's chunked upload upserts the files into it.
-- * Sharing notifies the other active members (new notification kind
--   'project_shared'); the sharer is not notified about their own share.
-- Flag and role checks are unchanged: every function below still calls
-- team_require_flag / team_require_role first.

begin;

alter table public.teams
  add column if not exists description text
    check (description is null or char_length(description) <= 280),
  add column if not exists default_role text not null default 'editor'
    check (default_role in ('admin', 'editor', 'viewer'));

-- The notification kind list grows by one; replace the inline check.
do $$
declare c text;
begin
  select conname into c from pg_constraint
   where conrelid = 'public.team_notifications'::regclass and contype = 'c'
     and pg_get_constraintdef(oid) like '%kind%';
  if c is not null then
    execute format('alter table public.team_notifications drop constraint %I', c);
  end if;
end $$;
alter table public.team_notifications
  add constraint team_notifications_kind_check
  check (kind in ('invite', 'mention', 'comment', 'kick', 'suspend', 'role',
                  'project_shared'));

-- Create: description + default role are optional; the answer is the full
-- team summary shape team_my_teams returns, so the client needs no refetch.
drop function if exists public.team_create(text, text, text);
create or replace function public.team_create(
  p_name text, p_photo_url text default null, p_edition text default 'stable',
  p_description text default null, p_default_role text default null)
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare t public.teams%rowtype;
begin
  perform public.team_require_flag(p_edition);
  if p_default_role is not null and p_default_role not in ('admin', 'editor', 'viewer') then
    raise exception 'bad_role' using errcode = '22023';
  end if;
  insert into public.teams (name, photo_url, owner_id, description, default_role)
  values (trim(p_name), nullif(trim(coalesce(p_photo_url, '')), ''), auth.uid(),
          nullif(trim(coalesce(p_description, '')), ''),
          coalesce(p_default_role, 'editor'))
  returning * into t;
  insert into public.team_members (team_id, user_id, role)
  values (t.id, auth.uid(), 'owner');
  perform public.team_log(t.id, 'team_created', jsonb_build_object('name', t.name));
  return jsonb_build_object(
    'id', t.id, 'name', t.name, 'photoUrl', t.photo_url, 'ownerId', t.owner_id,
    'description', t.description, 'defaultRole', t.default_role,
    'createdAt', t.created_at, 'myRole', 'owner', 'myStatus', 'active',
    'memberCount', 1, 'projectCount', 0, 'onlineCount', 0, 'pendingInvites', 0);
end $$;

-- Update: admin+. A null description/default_role keeps the stored value;
-- an empty description clears it. The log carries what changed.
drop function if exists public.team_update(uuid, text, text, text);
create or replace function public.team_update(
  p_team uuid, p_name text, p_photo_url text default null,
  p_edition text default 'stable',
  p_description text default null, p_default_role text default null)
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare t public.teams%rowtype;
begin
  perform public.team_require_role(p_team, 'admin', p_edition);
  if p_default_role is not null and p_default_role not in ('admin', 'editor', 'viewer') then
    raise exception 'bad_role' using errcode = '22023';
  end if;
  update public.teams set
    name = trim(p_name),
    photo_url = nullif(trim(coalesce(p_photo_url, '')), ''),
    description = case when p_description is null then description
                       else nullif(trim(p_description), '') end,
    default_role = coalesce(p_default_role, default_role)
   where id = p_team
   returning * into t;
  perform public.team_log(p_team, 'team_updated', jsonb_build_object(
    'name', t.name, 'defaultRole', t.default_role));
  return jsonb_build_object(
    'id', t.id, 'name', t.name, 'photoUrl', t.photo_url, 'ownerId', t.owner_id,
    'description', t.description, 'defaultRole', t.default_role,
    'createdAt', t.created_at);
end $$;

-- My teams, with the profile/default/presence facts the share dialog shows.
create or replace function public.team_my_teams(p_edition text default 'stable')
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp
as $$
begin
  perform public.team_require_flag(p_edition);
  return coalesce((select jsonb_agg(x order by x->>'name') from (
    select jsonb_build_object(
      'id', t.id, 'name', t.name, 'photoUrl', t.photo_url, 'ownerId', t.owner_id,
      'description', t.description, 'defaultRole', t.default_role,
      'createdAt', t.created_at,
      'myRole', m.role, 'myStatus', m.status,
      'memberCount', (select count(*) from public.team_members mm where mm.team_id = t.id),
      'projectCount', (select count(*) from public.team_projects tp where tp.team_id = t.id),
      'onlineCount', (select count(distinct pr.user_id)
                        from public.team_presence pr
                        join public.team_projects tp on tp.id = pr.project_id
                        join public.team_members am
                          on am.team_id = t.id and am.user_id = pr.user_id
                         and am.status = 'active'
                       where tp.team_id = t.id
                         and pr.updated_at > now() - interval '90 seconds'),
      'pendingInvites', case when m.role in ('owner', 'admin') then
        (select count(*) from public.team_invites i
          where i.team_id = t.id and i.status = 'pending'
            and i.expires_at > now())
        else 0 end) x
    from public.teams t join public.team_members m on m.team_id = t.id
    where m.user_id = auth.uid()) s), '[]'::jsonb);
end $$;

-- Invite by username: null/empty role = the team's default_role.
create or replace function public.team_invite_username(
  p_team uuid, p_username text, p_role text default null, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare invitee uuid; inv public.team_invites%rowtype; v_role text;
begin
  perform public.team_require_role(p_team, 'admin', p_edition);
  v_role := coalesce(nullif(trim(coalesce(p_role, '')), ''),
                     (select default_role from public.teams where id = p_team),
                     'editor');
  if v_role not in ('admin', 'editor', 'viewer') then
    raise exception 'bad_role' using errcode = '22023';
  end if;
  select id into invitee from public.store_publishers
   where lower(handle) = lower(trim(p_username));
  if invitee is null then raise exception 'user_not_found' using errcode = 'P0002'; end if;
  if exists (select 1 from public.team_members where team_id = p_team and user_id = invitee) then
    raise exception 'already_member' using errcode = '23505';
  end if;
  insert into public.team_invites (team_id, invitee, role, invited_by)
  values (p_team, invitee, v_role, auth.uid()) returning * into inv;
  insert into public.team_notifications (user_id, kind, team_id, payload)
  values (invitee, 'invite', p_team, jsonb_build_object('inviteId', inv.id, 'role', v_role));
  perform public.team_log(p_team, 'invited',
    jsonb_build_object('username', p_username, 'role', v_role));
  return jsonb_build_object('inviteId', inv.id, 'role', v_role, 'expiresAt', inv.expires_at);
end $$;

-- Invite by link: same default-role fallback; expiry/uses unchanged.
create or replace function public.team_invite_link(
  p_team uuid, p_role text default null, p_max_uses integer default 1,
  p_expires_hours integer default 168, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, extensions, pg_temp
as $$
declare raw text := encode(gen_random_bytes(24), 'hex');
        inv public.team_invites%rowtype; v_role text;
begin
  perform public.team_require_role(p_team, 'admin', p_edition);
  v_role := coalesce(nullif(trim(coalesce(p_role, '')), ''),
                     (select default_role from public.teams where id = p_team),
                     'editor');
  if v_role not in ('admin', 'editor', 'viewer') then
    raise exception 'bad_role' using errcode = '22023';
  end if;
  insert into public.team_invites (team_id, token_hash, role, invited_by, max_uses, expires_at)
  values (p_team, encode(digest(raw, 'sha256'), 'hex'), v_role, auth.uid(),
          least(greatest(coalesce(p_max_uses, 1), 1), 100),
          now() + make_interval(hours => least(greatest(coalesce(p_expires_hours, 168), 1), 24 * 30)))
  returning * into inv;
  perform public.team_log(p_team, 'invite_link_created',
    jsonb_build_object('role', v_role, 'maxUses', inv.max_uses));
  return jsonb_build_object('inviteId', inv.id, 'token', raw, 'role', v_role,
                            'expiresAt', inv.expires_at, 'maxUses', inv.max_uses);
end $$;

-- Share: re-sharing my same local project updates its team copy (the chunked
-- upload then upserts files into it) instead of creating a duplicate.
-- Other active members are notified; I am not.
create or replace function public.team_share_project(
  p_team uuid, p_name text, p_local_ref text default null,
  p_files jsonb default '[]'::jsonb, p_edition text default 'stable')
returns jsonb language plpgsql security definer set search_path = public, pg_temp
as $$
declare proj public.team_projects%rowtype; f jsonb; v_existing boolean := false;
begin
  perform public.team_require_role(p_team, 'editor', p_edition);
  if p_local_ref is not null and trim(p_local_ref) <> '' then
    select * into proj from public.team_projects
     where team_id = p_team and local_ref = p_local_ref
       and created_by = auth.uid()
     order by created_at limit 1;
    v_existing := found;
  end if;
  if v_existing then
    update public.team_projects set name = trim(p_name) where id = proj.id
     returning * into proj;
  else
    insert into public.team_projects (team_id, name, local_ref, created_by)
    values (p_team, trim(p_name), p_local_ref, auth.uid()) returning * into proj;
  end if;
  for f in select * from jsonb_array_elements(coalesce(p_files, '[]'::jsonb)) loop
    insert into public.team_files (project_id, path, content, version, updated_by)
    values (proj.id, f->>'path', coalesce(f->>'content', ''), 0, auth.uid())
    on conflict (project_id, path) do update
      set content = excluded.content,
          version = public.team_files.version + 1,
          updated_by = auth.uid(), updated_at = now();
    insert into public.team_history (project_id, path, author, content, file_version)
    values (proj.id, f->>'path', auth.uid(), coalesce(f->>'content', ''), 0);
    insert into public.team_ops (project_id, path, author, file_version, kind, op)
    values (proj.id, f->>'path', auth.uid(), 0, 'create', '{}'::jsonb);
  end loop;
  perform public.team_log(p_team, 'project_shared',
    jsonb_build_object('projectId', proj.id, 'name', proj.name,
                       'reshared', v_existing));
  insert into public.team_notifications (user_id, kind, team_id, payload)
  select user_id, 'project_shared', p_team,
         jsonb_build_object('projectId', proj.id, 'name', proj.name,
                            'reshared', v_existing)
    from public.team_members
   where team_id = p_team and status = 'active' and user_id <> auth.uid();
  return jsonb_build_object('projectId', proj.id, 'teamId', p_team,
                            'name', proj.name, 'existing', v_existing);
end $$;

commit;
