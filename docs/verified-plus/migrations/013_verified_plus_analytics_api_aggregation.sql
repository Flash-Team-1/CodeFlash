-- Verified+ migration 013: bounded aggregate access for API-key analytics.
-- The API must not download raw event rows: PostgREST row limits can silently truncate totals.
-- This RPC is callable only with the server-side service role and re-checks the entitlement.

begin;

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

    if not public.cf_has_publisher_entitlement(p_publisher_id, 'advanced_analytics') then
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
-- The aggregate RPC re-checks entitlement through this SECURITY DEFINER helper.
grant execute on function public.cf_has_publisher_entitlement(uuid,text) to service_role;

comment on function public.cf_get_publisher_analytics_for_api(uuid,timestamptz,timestamptz) is
'Server-only bounded analytics aggregation for Verified+ API keys; returns counts only, never raw actor hashes.';

commit;
