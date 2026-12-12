-- Verified+ hardening 007: trusted analytics ingestion, ownership review visibility,
-- and auditable team invitations/membership operations.
begin;

-- Analytics event ingestion is server-to-server only. An authenticated app user must never be
-- able to forge events for another publisher or inflate public metrics. A trusted, rate-limited
-- Edge Function using the service-role credential is the only supported ingestion path.
revoke all on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) from public;
revoke execute on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) from anon, authenticated;
grant execute on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) to service_role;

-- Moderators can inspect pending and historical claims; claimants retain their own read access.
drop policy if exists cf_ownership_claims_admin_read on public.cf_project_ownership_claims;
create policy cf_ownership_claims_admin_read on public.cf_project_ownership_claims
for select to authenticated using (public.store_is_admin());
grant select on public.cf_ownership_claim_audit to authenticated;

create table if not exists public.cf_publisher_team_invitations (
    id uuid primary key default gen_random_uuid(),
    team_id uuid not null references public.cf_publisher_teams(id) on delete cascade,
    invited_user_id uuid not null references auth.users(id) on delete cascade,
    invited_by uuid not null references auth.users(id) on delete cascade,
    role text not null check (role in ('admin','developer')),
    status text not null default 'pending' check (status in ('pending','accepted','revoked','expired')),
    created_at timestamptz not null default now(),
    responded_at timestamptz,
    unique(team_id, invited_user_id)
);
alter table public.cf_publisher_team_invitations enable row level security;
grant select, insert, delete on public.cf_publisher_followers to authenticated;
drop policy if exists cf_team_invites_read_participant on public.cf_publisher_team_invitations;
create policy cf_team_invites_read_participant on public.cf_publisher_team_invitations
for select to authenticated using (
    invited_user_id = auth.uid() or public.cf_is_team_admin(team_id, auth.uid())
);
revoke insert, update, delete on public.cf_publisher_team_invitations from anon, authenticated;
grant select on public.cf_publisher_team_invitations to authenticated;

create or replace function public.cf_invite_team_member(
    p_team_id uuid, p_invited_user_id uuid, p_role text default 'developer'
)
returns uuid language plpgsql security definer
set search_path = public, pg_temp
as $team_invite$
declare v_invite uuid;
begin
    if auth.uid() is null or not public.cf_is_team_admin(p_team_id, auth.uid())
       or not public.cf_has_publisher_entitlement(auth.uid(), 'team_management') then
        raise exception 'team_admin_entitlement_required' using errcode = '42501';
    end if;
    if p_invited_user_id is null or p_invited_user_id = auth.uid()
       or p_role not in ('admin','developer') then
        raise exception 'invalid_team_invitation' using errcode = '22023';
    end if;
    if exists (select 1 from public.cf_publisher_team_members m
               where m.team_id = p_team_id and m.user_id = p_invited_user_id) then
        raise exception 'user_already_team_member' using errcode = '23505';
    end if;
    insert into public.cf_publisher_team_invitations(team_id, invited_user_id, invited_by, role, status, responded_at)
    values (p_team_id, p_invited_user_id, auth.uid(), p_role, 'pending', null)
    on conflict (team_id, invited_user_id) do update
       set invited_by = excluded.invited_by, role = excluded.role,
           status = 'pending', created_at = now(), responded_at = null
    returning id into v_invite;
    return v_invite;
end;
$team_invite$;

create or replace function public.cf_respond_team_invitation(p_invitation_id uuid, p_accept boolean)
returns boolean language plpgsql security definer
set search_path = public, pg_temp
as $team_invitation_response$
declare
    v_invite public.cf_publisher_team_invitations%rowtype;
    v_owner uuid;
begin
    if auth.uid() is null then raise exception 'authentication_required' using errcode = '42501'; end if;
    select * into v_invite from public.cf_publisher_team_invitations
     where id = p_invitation_id and invited_user_id = auth.uid()
       and status = 'pending' for update;
    if not found then raise exception 'invitation_not_pending' using errcode = '22023'; end if;
    if p_accept then
        select owner_id into v_owner from public.cf_publisher_teams where id = v_invite.team_id;
        if v_owner is null or not exists (
            select 1 from public.cf_publisher_entitlements e
             where e.user_id = v_owner
               and e.feature_key = 'team_management'
               and e.revoked_at is null
               and e.starts_at <= now()
               and (e.expires_at is null or e.expires_at > now())
        ) then
            raise exception 'team_entitlement_inactive' using errcode = '42501';
        end if;
        insert into public.cf_publisher_team_members(team_id, user_id, role, invited_by)
        values (v_invite.team_id, auth.uid(), v_invite.role, v_invite.invited_by)
        on conflict (team_id, user_id) do update set role = excluded.role, invited_by = excluded.invited_by;
        update public.cf_publisher_team_invitations
           set status = 'accepted', responded_at = now() where id = p_invitation_id;
    else
        update public.cf_publisher_team_invitations
           set status = 'revoked', responded_at = now() where id = p_invitation_id;
    end if;
    return true;
end;
$team_invitation_response$;

create or replace function public.cf_remove_team_member(p_team_id uuid, p_user_id uuid)
returns boolean language plpgsql security definer
set search_path = public, pg_temp
as $team_remove$
declare v_count integer;
begin
    if auth.uid() is null then raise exception 'authentication_required' using errcode = '42501'; end if;
    if p_user_id = auth.uid() then
        delete from public.cf_publisher_team_members
         where team_id = p_team_id and user_id = auth.uid() and role <> 'owner';
    else
        if not public.cf_is_team_admin(p_team_id, auth.uid())
           or not public.cf_has_publisher_entitlement(auth.uid(), 'team_management') then
            raise exception 'team_admin_entitlement_required' using errcode = '42501';
        end if;
        delete from public.cf_publisher_team_members
         where team_id = p_team_id and user_id = p_user_id and role <> 'owner';
    end if;
    get diagnostics v_count = row_count;
    return v_count = 1;
end;
$team_remove$;

create or replace function public.cf_set_team_project(
    p_team_id uuid, p_project_id text, p_permission text
)
returns void language plpgsql security definer
set search_path = public, pg_temp
as $team_project$
begin
    if auth.uid() is null or not public.cf_is_team_admin(p_team_id, auth.uid())
       or not public.cf_has_publisher_entitlement(auth.uid(), 'team_management') then
        raise exception 'team_admin_entitlement_required' using errcode = '42501';
    end if;
    if length(trim(coalesce(p_project_id,''))) not between 1 and 160
       or p_permission not in ('read','release','manage') then
        raise exception 'invalid_team_project_permission' using errcode = '22023';
    end if;
    insert into public.cf_publisher_team_projects(team_id, project_id, permission)
    values (p_team_id, trim(p_project_id), p_permission)
    on conflict (team_id, project_id) do update set permission = excluded.permission;
end;
$team_project$;

revoke all on function public.cf_invite_team_member(uuid,uuid,text) from public;
revoke all on function public.cf_respond_team_invitation(uuid,boolean) from public;
revoke all on function public.cf_remove_team_member(uuid,uuid) from public;
revoke all on function public.cf_set_team_project(uuid,text,text) from public;
grant execute on function public.cf_invite_team_member(uuid,uuid,text) to authenticated;
grant execute on function public.cf_respond_team_invitation(uuid,boolean) to authenticated;
grant execute on function public.cf_remove_team_member(uuid,uuid) to authenticated;
grant execute on function public.cf_set_team_project(uuid,text,text) to authenticated;

commit;
