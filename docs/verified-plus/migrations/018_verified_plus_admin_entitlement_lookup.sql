-- Allow moderators to inspect a selected publisher's grants without exposing UUIDs in the UI.
-- The function is SECURITY DEFINER but checks store_is_admin() on every invocation.
begin;

create or replace function public.cf_admin_list_verified_plus_entitlements(
    p_user_id uuid
)
returns table (
    id uuid,
    feature_key text,
    grant_source text,
    starts_at timestamptz,
    expires_at timestamptz,
    revoked_at timestamptz
)
language plpgsql
security definer
set search_path = public, pg_temp
as $$
begin
    if auth.uid() is null or not public.store_is_admin() then
        raise exception 'moderator_required' using errcode = '42501';
    end if;
    if p_user_id is null then
        raise exception 'verified_plus_user_required' using errcode = '22023';
    end if;

    return query
    select e.id, e.feature_key, e.grant_source, e.starts_at, e.expires_at, e.revoked_at
      from public.cf_publisher_entitlements e
     where e.user_id = p_user_id
       and e.revoked_at is null
       and e.starts_at <= now()
       and (e.expires_at is null or e.expires_at > now())
     order by e.created_at desc;
end;
$$;

revoke all on function public.cf_admin_list_verified_plus_entitlements(uuid) from public, anon;
grant execute on function public.cf_admin_list_verified_plus_entitlements(uuid) to authenticated;

commit;
