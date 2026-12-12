-- Verified+ migration 015: service-role entitlement checks for server-only analytics API.
-- The regular client helper intentionally binds p_user_id to auth.uid(); service_role has no user uid.
-- This separate invoker helper is executable only by service_role and cannot be used by clients.
begin;

create or replace function public.cf_service_has_publisher_entitlement(
    p_user_id uuid,
    p_feature_key text
)
returns boolean
language sql
stable
security invoker
set search_path = public, pg_temp
as $$
    select current_user = 'service_role'
       and p_user_id is not null
       and p_feature_key is not null
       and exists (
          select 1
          from public.cf_publisher_entitlements e
          where e.user_id = p_user_id
            and e.feature_key = p_feature_key
            and e.revoked_at is null
            and e.starts_at <= now()
            and (e.expires_at is null or e.expires_at > now())
       );
$$;

revoke all on function public.cf_service_has_publisher_entitlement(uuid,text) from public, anon, authenticated;
grant execute on function public.cf_service_has_publisher_entitlement(uuid,text) to service_role;

create or replace function public.cf_get_publisher_analytics_for_api(
    p_publisher_id uuid,
    p_start timestamptz,
    p_end timestamptz
)
returns table(event_type text, event_count bigint, unique_installers bigint)
language plpgsql
stable
security invoker
set search_path = public, pg_temp
as $$
begin
    if p_publisher_id is null or p_start is null or p_end is null
       or p_start >= p_end
       or p_end > now() + interval '5 minutes'
       or p_start < now() - interval '2 years' then
        raise exception 'invalid_analytics_period' using errcode = '22023';
    end if;

    if not public.cf_service_has_publisher_entitlement(p_publisher_id, 'advanced_analytics') then
        raise exception 'advanced_analytics_entitlement_required' using errcode = '42501';
    end if;

    return query
    select e.event_type,
           count(*)::bigint,
           count(distinct e.actor_hash)::bigint
      from public.cf_publisher_analytics_events e
     where e.publisher_id = p_publisher_id
       and e.occurred_at >= p_start
       and e.occurred_at < p_end
     group by e.event_type
     order by e.event_type;
end;
$$;

revoke all on function public.cf_get_publisher_analytics_for_api(uuid,timestamptz,timestamptz)
    from public, anon, authenticated;
grant execute on function public.cf_get_publisher_analytics_for_api(uuid,timestamptz,timestamptz)
    to service_role;

commit;
