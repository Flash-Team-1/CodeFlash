-- Verified+ migration 009: trusted API key validation and per-key rate limiting.
-- This RPC is intended for an Edge Function/API gateway using the service role only.
begin;

create table if not exists public.cf_publisher_api_key_rate_limits (
    key_id uuid not null references public.cf_publisher_api_keys(id) on delete cascade,
    window_start timestamptz not null,
    request_count integer not null default 0 check (request_count >= 0),
    primary key(key_id, window_start)
);
alter table public.cf_publisher_api_key_rate_limits enable row level security;
revoke all on public.cf_publisher_api_key_rate_limits from anon, authenticated, service_role;

create or replace function public.cf_validate_publisher_api_key(
    p_secret text,
    p_required_scope text
)
returns table(user_id uuid, key_id uuid, granted_scopes text[])
language plpgsql security definer
set search_path = public, pg_temp
as $api_key_validate$
declare
    v_key public.cf_publisher_api_keys%rowtype;
    v_window timestamptz;
    v_count integer;
begin
    if p_secret is null or length(p_secret) <> 68 or left(p_secret,4) <> 'cfp_' or p_required_scope is null
       or p_required_scope not in ('projects:read','projects:write','releases:read',
                                   'releases:write','analytics:read','profile:read') then
        raise exception 'invalid_api_key' using errcode = '28000';
    end if;

    select * into v_key
      from public.cf_publisher_api_keys k
     where k.key_hash = encode(extensions.digest(p_secret,'sha256'),'hex')
     for update;
    if not found or v_key.revoked_at is not null
       or (v_key.expires_at is not null and v_key.expires_at <= now())
       or not (p_required_scope = any(v_key.scopes)) then
        raise exception 'invalid_api_key_or_scope' using errcode = '28000';
    end if;

    v_window := date_trunc('minute', now());
    insert into public.cf_publisher_api_key_rate_limits(key_id,window_start,request_count)
    values (v_key.id,v_window,1)
    on conflict (key_id,window_start) do update
       set request_count = public.cf_publisher_api_key_rate_limits.request_count + 1
    returning request_count into v_count;
    if v_count > 120 then
        raise exception 'api_key_rate_limit_exceeded' using errcode = '54000';
    end if;

    update public.cf_publisher_api_keys set last_used_at = now() where id = v_key.id;
    return query select v_key.user_id, v_key.id, v_key.scopes;
end;
$api_key_validate$;

revoke all on function public.cf_validate_publisher_api_key(text,text) from public;
revoke execute on function public.cf_validate_publisher_api_key(text,text) from anon, authenticated;
grant execute on function public.cf_validate_publisher_api_key(text,text) to service_role;

create or replace function public.cf_cleanup_publisher_api_key_rate_limits(p_keep_days integer default 30)
returns integer
language plpgsql security definer
set search_path = public, pg_temp
as $api_key_rate_cleanup$
declare v_deleted integer;
begin
    if p_keep_days < 1 or p_keep_days > 90 then
        raise exception 'invalid_retention_window' using errcode = '22023';
    end if;
    delete from public.cf_publisher_api_key_rate_limits
     where window_start < now() - make_interval(days => p_keep_days);
    get diagnostics v_deleted = row_count;
    return v_deleted;
end;
$api_key_rate_cleanup$;
revoke all on function public.cf_cleanup_publisher_api_key_rate_limits(integer) from public;
grant execute on function public.cf_cleanup_publisher_api_key_rate_limits(integer) to service_role;

comment on function public.cf_validate_publisher_api_key(text,text) is
'Trusted API gateway only. Validates hash, expiry, revocation, scope and a 120-request/minute per-key limit; updates last_used_at. Never expose this RPC to end-user clients.';

commit;
