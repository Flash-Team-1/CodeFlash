-- Verified+ migration 011: complete team governance, collection ordering and canonical ownership transfer.
-- Targets the existing CodeFlash Store schema: store_items/store_publishers and collab_projects.

begin;

create table if not exists public.cf_publisher_team_audit (
    id uuid primary key default gen_random_uuid(),
    team_id uuid not null references public.cf_publisher_teams(id) on delete cascade,
    actor_id uuid references auth.users(id) on delete set null,
    target_user_id uuid references auth.users(id) on delete set null,
    action text not null check (action in ('role_changed','member_removed')),
    details jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now()
);
alter table public.cf_publisher_team_audit enable row level security;
revoke all on public.cf_publisher_team_audit from anon, authenticated;
grant select on public.cf_publisher_team_audit to authenticated;
drop policy if exists cf_publisher_team_audit_admin_read on public.cf_publisher_team_audit;
create policy cf_publisher_team_audit_admin_read on public.cf_publisher_team_audit
for select to authenticated using (public.cf_is_team_admin(team_id, auth.uid()));

create table if not exists public.cf_project_ownership_transfers (
    id uuid primary key default gen_random_uuid(),
    claim_id uuid not null references public.cf_project_ownership_claims(id) on delete restrict,
    project_id text not null,
    project_kind text not null check (project_kind in ('store_item','collab_project')),
    previous_owner uuid references auth.users(id) on delete set null,
    new_owner uuid not null references auth.users(id) on delete restrict,
    transferred_by uuid not null references auth.users(id) on delete restrict,
    transferred_at timestamptz not null default now()
);
alter table public.cf_project_ownership_transfers enable row level security;
revoke all on public.cf_project_ownership_transfers from anon, authenticated, service_role;
grant select on public.cf_project_ownership_transfers to authenticated;
drop policy if exists cf_project_ownership_transfers_admin_read on public.cf_project_ownership_transfers;
create policy cf_project_ownership_transfers_admin_read on public.cf_project_ownership_transfers
for select to authenticated using (public.store_is_admin());

create or replace function public.cf_list_team_members(p_team_id uuid)
returns table(user_id uuid, role text, invited_by uuid, joined_at timestamptz)
language plpgsql stable security definer
set search_path = public, pg_temp
as $$
begin
    if auth.uid() is null or not public.cf_is_team_admin(p_team_id, auth.uid()) then
        raise exception 'team_admin_required' using errcode = '42501';
    end if;
    return query
    select m.user_id, m.role, m.invited_by, m.joined_at
      from public.cf_publisher_team_members m
     where m.team_id = p_team_id
     order by case m.role when 'owner' then 0 when 'admin' then 1 else 2 end, m.joined_at;
end;
$$;
revoke all on function public.cf_list_team_members(uuid) from public;
grant execute on function public.cf_list_team_members(uuid) to authenticated;

create or replace function public.cf_set_team_member_role(
    p_team_id uuid, p_user_id uuid, p_role text
)
returns boolean
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare v_old_role text;
begin
    if auth.uid() is null or not exists (
        select 1 from public.cf_publisher_team_members
         where team_id = p_team_id and user_id = auth.uid() and role = 'owner'
       ) or not public.cf_has_publisher_entitlement(auth.uid(), 'team_management') then
        raise exception 'team_owner_entitlement_required' using errcode = '42501';
    end if;
    if p_role not in ('admin','developer') or p_user_id = auth.uid() then
        raise exception 'invalid_team_role_change' using errcode = '22023';
    end if;
    select role into v_old_role from public.cf_publisher_team_members
     where team_id = p_team_id and user_id = p_user_id for update;
    if not found or v_old_role = 'owner' then
        raise exception 'team_member_not_assignable' using errcode = '22023';
    end if;
    update public.cf_publisher_team_members set role = p_role
     where team_id = p_team_id and user_id = p_user_id;
    insert into public.cf_publisher_team_audit(team_id,actor_id,target_user_id,action,details)
    values (p_team_id,auth.uid(),p_user_id,'role_changed',jsonb_build_object('from',v_old_role,'to',p_role));
    return true;
end;
$$;
revoke all on function public.cf_set_team_member_role(uuid,uuid,text) from public;
grant execute on function public.cf_set_team_member_role(uuid,uuid,text) to authenticated;

create or replace function public.cf_remove_team_member(p_team_id uuid, p_user_id uuid)
returns boolean language plpgsql security definer
set search_path = public, pg_temp
as $$
declare v_count integer; v_old_role text;
begin
    if auth.uid() is null then raise exception 'authentication_required' using errcode = '42501'; end if;
    if p_user_id = auth.uid() then
        select role into v_old_role from public.cf_publisher_team_members
         where team_id = p_team_id and user_id = auth.uid() for update;
        if v_old_role = 'owner' then raise exception 'owner_cannot_leave_team' using errcode = '42501'; end if;
    else
        if not public.cf_is_team_admin(p_team_id, auth.uid())
           or not public.cf_has_publisher_entitlement(auth.uid(), 'team_management') then
            raise exception 'team_admin_entitlement_required' using errcode = '42501';
        end if;
        select role into v_old_role from public.cf_publisher_team_members
         where team_id = p_team_id and user_id = p_user_id for update;
        if v_old_role = 'owner' then raise exception 'owner_cannot_be_removed' using errcode = '42501'; end if;
    end if;
    delete from public.cf_publisher_team_members
     where team_id = p_team_id and user_id = p_user_id and role <> 'owner';
    get diagnostics v_count = row_count;
    if v_count = 1 then
        insert into public.cf_publisher_team_audit(team_id,actor_id,target_user_id,action,details)
        values (p_team_id,auth.uid(),p_user_id,'member_removed',jsonb_build_object('previous_role',v_old_role));
    end if;
    return v_count = 1;
end;
$$;
revoke all on function public.cf_remove_team_member(uuid,uuid) from public;
grant execute on function public.cf_remove_team_member(uuid,uuid) to authenticated;

create or replace function public.cf_get_team_audit(p_team_id uuid, p_limit integer default 50)
returns table(id uuid, actor_id uuid, target_user_id uuid, action text, details jsonb, created_at timestamptz)
language plpgsql stable security definer
set search_path = public, pg_temp
as $$
begin
    if auth.uid() is null or not public.cf_is_team_admin(p_team_id, auth.uid()) then
        raise exception 'team_admin_required' using errcode = '42501';
    end if;
    return query select a.id,a.actor_id,a.target_user_id,a.action,a.details,a.created_at
      from public.cf_publisher_team_audit a where a.team_id = p_team_id
     order by a.created_at desc limit greatest(1,least(coalesce(p_limit,50),100));
end;
$$;
revoke all on function public.cf_get_team_audit(uuid,integer) from public;
grant execute on function public.cf_get_team_audit(uuid,integer) to authenticated;

create or replace function public.cf_reorder_verified_collection_items(
    p_collection_id uuid, p_project_ids jsonb
)
returns boolean
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare v_owner uuid; v_count integer; v_unique integer;
begin
    select owner_id into v_owner from public.cf_verified_collections where id = p_collection_id for update;
    if v_owner is null or v_owner <> auth.uid()
       or not public.cf_has_publisher_entitlement(auth.uid(),'verified_collections') then
        raise exception 'collection_owner_entitlement_required' using errcode = '42501';
    end if;
    if jsonb_typeof(p_project_ids) <> 'array' or jsonb_array_length(p_project_ids) > 50 then
        raise exception 'invalid_collection_order' using errcode = '22023';
    end if;
    select count(*),count(distinct value) into v_count,v_unique
      from jsonb_array_elements_text(p_project_ids) as x(value);
    if v_count <> v_unique or exists (
        select 1 from jsonb_array_elements_text(p_project_ids) as x(value)
         where length(trim(value)) not between 1 and 160
    ) then raise exception 'invalid_collection_order' using errcode = '22023'; end if;
    if v_count <> (select count(*) from public.cf_verified_collection_items where collection_id = p_collection_id)
       or exists (
          select 1 from jsonb_array_elements_text(p_project_ids) as x(value)
           where not exists (select 1 from public.cf_verified_collection_items i
                              where i.collection_id = p_collection_id and i.project_id = x.value)
       ) then raise exception 'collection_order_must_contain_all_items' using errcode = '22023'; end if;
    update public.cf_verified_collection_items i
       set position = x.ordinality - 1
      from jsonb_array_elements_text(p_project_ids) with ordinality as x(value,ordinality)
     where i.collection_id = p_collection_id and i.project_id = x.value;
    return true;
end;
$$;
revoke all on function public.cf_reorder_verified_collection_items(uuid,jsonb) from public;
grant execute on function public.cf_reorder_verified_collection_items(uuid,jsonb) to authenticated;

-- A moderator approval now updates the canonical owner field, not only the claim status.
create or replace function public.cf_review_project_ownership_claim(
    p_claim_id uuid, p_approved boolean, p_note text default null
)
returns void
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_claim public.cf_project_ownership_claims%rowtype;
    v_previous_owner uuid;
    v_kind text;
    v_item_id uuid;
    v_project_id uuid;
begin
    if not public.store_is_admin() then
        raise exception 'moderator_required' using errcode = '42501';
    end if;
    select * into v_claim from public.cf_project_ownership_claims
     where id = p_claim_id for update;
    if not found or v_claim.status <> 'pending' then
        raise exception 'pending_claim_not_found' using errcode = '22023';
    end if;
    if p_approved then
        if not exists (select 1 from public.store_publishers where id = v_claim.claimant_id) then
            raise exception 'claimant_publisher_profile_required' using errcode = '23503';
        end if;
        select id,publisher_id into v_item_id,v_previous_owner
          from public.store_items
         where id::text = v_claim.project_id or slug = v_claim.project_id
         order by case when id::text = v_claim.project_id then 0 else 1 end
         limit 1 for update;
        if found then
            v_kind := 'store_item';
            update public.store_items set publisher_id = v_claim.claimant_id, updated_at = now()
             where id = v_item_id;
        else
            begin v_project_id := v_claim.project_id::uuid;
            exception when invalid_text_representation then v_project_id := null; end;
            if v_project_id is null then raise exception 'canonical_project_not_found' using errcode = '22023'; end if;
            select owner_id into v_previous_owner from public.collab_projects where id = v_project_id for update;
            if not found then raise exception 'canonical_project_not_found' using errcode = '22023'; end if;
            v_kind := 'collab_project';
            update public.collab_projects set owner_id = v_claim.claimant_id where id = v_project_id;
        end if;
        if v_previous_owner is distinct from v_claim.claimant_id then
            insert into public.cf_project_ownership_transfers(
                claim_id,project_id,project_kind,previous_owner,new_owner,transferred_by
            ) values (p_claim_id,v_claim.project_id,v_kind,v_previous_owner,v_claim.claimant_id,auth.uid());
        end if;
    end if;
    update public.cf_project_ownership_claims
       set status = case when p_approved then 'approved' else 'rejected' end,
           reviewer_id = auth.uid(), reviewer_note = left(coalesce(p_note,''),2000), reviewed_at = now()
     where id = p_claim_id;
    insert into public.cf_ownership_claim_audit(claim_id,actor_id,old_status,new_status,note)
    values (p_claim_id,auth.uid(),'pending',case when p_approved then 'approved' else 'rejected' end,left(coalesce(p_note,''),2000));
end;
$$;
revoke all on function public.cf_review_project_ownership_claim(uuid,boolean,text) from public;
grant execute on function public.cf_review_project_ownership_claim(uuid,boolean,text) to authenticated;

commit;
