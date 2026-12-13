-- Serialize grants per user/feature to prevent duplicate active entitlements under concurrent admin clicks.
begin;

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
    if p_user_id is null then
        raise exception 'verified_plus_user_required' using errcode = '22023';
    end if;
    if not exists (
        select 1 from public.cf_verification_requests r
         where r.user_id = p_user_id and r.status = 'approved'
    ) then
        raise exception 'verified_account_required' using errcode = '42501';
    end if;
    if p_feature_key not in (
        'premium_profile','advanced_analytics','featured_content','profile_themes',
        'publisher_studio','release_manager','download_insights','publisher_announcements',
        'team_management','exclusive_posts','priority_messages','developer_portfolio',
        'developer_api','github_sync','verified_collections','ownership_protection'
    ) then
        raise exception 'unknown_verified_plus_feature' using errcode = '22023';
    end if;
    if p_expires_at is not null and p_expires_at <= now() then
        raise exception 'entitlement_expiry_must_be_future' using errcode = '22023';
    end if;

    perform pg_advisory_xact_lock(
        hashtextextended(p_user_id::text || ':' || p_feature_key, 0)
    );

    select e.id into v_id
      from public.cf_publisher_entitlements e
     where e.user_id = p_user_id
       and e.feature_key = p_feature_key
       and e.revoked_at is null
       and e.starts_at <= now()
       and (e.expires_at is null or e.expires_at > now())
     order by e.created_at desc
     limit 1;
    if v_id is not null then return v_id; end if;

    insert into public.cf_publisher_entitlements(
        user_id, feature_key, grant_source, starts_at, expires_at, granted_by
    ) values (p_user_id, p_feature_key, 'admin', now(), p_expires_at, auth.uid())
    returning id into v_id;

    insert into public.cf_verified_plus_admin_audit(
        actor_id, action, target_user_id, entitlement_id, details
    ) values (
        auth.uid(), 'entitlement_granted', p_user_id, v_id,
        jsonb_build_object('feature_key', p_feature_key, 'expires_at', p_expires_at)
    );
    return v_id;
end;
$$;

revoke all on function public.cf_admin_grant_entitlement(uuid, text, timestamptz) from public, anon;
grant execute on function public.cf_admin_grant_entitlement(uuid, text, timestamptz) to authenticated;

commit;
