-- Verified+ security follow-up: never expose stored API key hashes via table SELECT.
begin;
revoke select on public.cf_publisher_api_keys from anon, authenticated;
drop policy if exists cf_api_keys_read_own on public.cf_publisher_api_keys;

create or replace function public.cf_list_publisher_api_keys()
returns table(
    id uuid, name text, scopes text[], last_used_at timestamptz,
    expires_at timestamptz, revoked_at timestamptz, created_at timestamptz
)
language plpgsql stable security definer
set search_path = public, pg_temp
as $api_key_list$
begin
    if auth.uid() is null or not public.cf_has_publisher_entitlement(auth.uid(),'developer_api') then
        raise exception 'developer_api_entitlement_required' using errcode = '42501';
    end if;
    return query
    select k.id,k.name,k.scopes,k.last_used_at,k.expires_at,k.revoked_at,k.created_at
      from public.cf_publisher_api_keys k
     where k.user_id = auth.uid()
     order by k.created_at desc;
end;
$api_key_list$;
revoke all on function public.cf_list_publisher_api_keys() from public;
grant execute on function public.cf_list_publisher_api_keys() to authenticated;

-- Analytics ingestion is authenticated. Public collection should go through a rate-limited
-- Edge Function before the platform enables anonymous tracking.
revoke execute on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) from anon;
grant execute on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) to authenticated;
commit;
