-- Trusted Verified+ moderation and entitlement operations.
-- Apply after 001 and 002 in staging. All privileged writes re-check store_is_admin() server-side.

begin;

create table if not exists public.cf_verified_plus_admin_audit (
    id uuid primary key default gen_random_uuid(),
    actor_id uuid not null references auth.users(id) on delete restrict,
    action text not null check (action in ('verification_approved','verification_rejected','verification_suspended','entitlement_granted','entitlement_revoked')),
    target_user_id uuid references auth.users(id) on delete set null,
    request_id uuid references public.cf_verification_requests(id) on delete set null,
    entitlement_id uuid references public.cf_publisher_entitlements(id) on delete set null,
    details jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now()
);
create index if not exists cf_verified_plus_audit_created_idx
    on public.cf_verified_plus_admin_audit(created_at desc);
alter table public.cf_verified_plus_admin_audit enable row level security;
drop policy if exists cf_verified_plus_audit_admin_read on public.cf_verified_plus_admin_audit;
create policy cf_verified_plus_audit_admin_read on public.cf_verified_plus_admin_audit
for select to authenticated using (public.store_is_admin());
grant select on public.cf_verified_plus_admin_audit to authenticated;

drop policy if exists cf_verification_admin_read on public.cf_verification_requests;
create policy cf_verification_admin_read on public.cf_verification_requests
for select to authenticated using (public.store_is_admin());

create or replace function public.cf_admin_review_verification(
    p_request_id uuid,
    p_decision text,
    p_note text default null
)
returns void
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
    v_status text;
    v_user_id uuid;
begin
    if auth.uid() is null or not public.store_is_admin() then
        raise exception 'moderator_required' using errcode = '42501';
    end if;
    if p_decision not in ('approved','rejected','suspended') then
        raise exception 'invalid_verification_decision' using errcode = '22023';
    end if;
    select status, user_id into v_status, v_user_id
      from public.cf_verification_requests
     where id = p_request_id
     for update;
    if not found then
        raise exception 'verification_request_not_found' using errcode = 'P0002';
    end if;
    if v_status <> 'pending' then
        raise exception 'verification_request_already_reviewed' using errcode = '55000';
    end if;
    update public.cf_verification_requests
       set status = p_decision,
           reviewer_id = auth.uid(),
           reviewer_note = nullif(left(trim(coalesce(p_note,'')), 2000), ''),
           reviewed_at = now()
     where id = p_request_id;
    insert into public.cf_verified_plus_admin_audit(actor_id, action, target_user_id, request_id, details)
    values (
        auth.uid(),
        case p_decision
            when 'approved' then 'verification_approved'
            when 'rejected' then 'verification_rejected'
            else 'verification_suspended'
        end,
        v_user_id,
        p_request_id,
        jsonb_build_object('note', nullif(left(trim(coalesce(p_note,'')), 2000), ''))
    );
end;
$$;

create or replace function public.cf_admin_grant_entitlement(
    p_user_id uuid,
    p_feature_key text,
    p_expires_at timestamptz default null
)
returns uuid
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
    v_id uuid;
begin
    if auth.uid() is null or not public.store_is_admin() then
        raise exception 'moderator_required' using errcode = '42501';
    end if;
    if p_feature_key not in (
        'premium_profile','advanced_analytics','featured_content','profile_themes',
        'publisher_studio','release_manager','download_insights','publisher_announcements',
        'team_management','exclusive_posts','priority_messages','creator_spotlight',
        'developer_portfolio','developer_api','github_sync','early_access',
        'priority_support','verified_collections','ownership_protection'
    ) then
        raise exception 'unknown_verified_plus_feature' using errcode = '22023';
    end if;
    if p_expires_at is not null and p_expires_at <= now() then
        raise exception 'entitlement_expiry_must_be_future' using errcode = '22023';
    end if;
    insert into public.cf_publisher_entitlements(
        user_id, feature_key, grant_source, starts_at, expires_at, granted_by
    ) values (
        p_user_id, p_feature_key, 'admin', now(), p_expires_at, auth.uid()
    ) returning id into v_id;
    insert into public.cf_verified_plus_admin_audit(actor_id, action, target_user_id, entitlement_id, details)
    values (auth.uid(), 'entitlement_granted', p_user_id, v_id,
        jsonb_build_object('feature_key', p_feature_key, 'expires_at', p_expires_at));
    return v_id;
end;
$$;

create or replace function public.cf_admin_revoke_entitlement(
    p_entitlement_id uuid,
    p_note text default null
)
returns void
language plpgsql
security definer
set search_path = public, pg_temp
as $$
declare
    v_user_id uuid;
    v_feature_key text;
begin
    if auth.uid() is null or not public.store_is_admin() then
        raise exception 'moderator_required' using errcode = '42501';
    end if;
    select user_id, feature_key into v_user_id, v_feature_key
      from public.cf_publisher_entitlements
     where id = p_entitlement_id
     for update;
    if not found then
        raise exception 'entitlement_not_found' using errcode = 'P0002';
    end if;
    update public.cf_publisher_entitlements
       set revoked_at = coalesce(revoked_at, now()),
           metadata = coalesce(metadata, '{}'::jsonb) ||
               jsonb_build_object('revocation_note', nullif(left(trim(coalesce(p_note,'')), 1000), ''))
     where id = p_entitlement_id;
    insert into public.cf_verified_plus_admin_audit(actor_id, action, target_user_id, entitlement_id, details)
    values (auth.uid(), 'entitlement_revoked', v_user_id, p_entitlement_id,
        jsonb_build_object('feature_key', v_feature_key, 'note', nullif(left(trim(coalesce(p_note,'')), 1000), '')));
end;
$$;

revoke all on function public.cf_admin_review_verification(uuid, text, text) from public;
revoke all on function public.cf_admin_grant_entitlement(uuid, text, timestamptz) from public;
revoke all on function public.cf_admin_revoke_entitlement(uuid, text) from public;
grant execute on function public.cf_admin_review_verification(uuid, text, text) to authenticated;
grant execute on function public.cf_admin_grant_entitlement(uuid, text, timestamptz) to authenticated;
grant execute on function public.cf_admin_revoke_entitlement(uuid, text) to authenticated;

commit;
