-- Verified+ migration 012: analytics ingestion throttling and retention cleanup.

begin;

create table if not exists public.cf_publisher_analytics_ingest_limits (
    publisher_id uuid not null references auth.users(id) on delete cascade,
    window_start timestamptz not null,
    event_count integer not null default 0 check (event_count >= 0),
    primary key(publisher_id,window_start)
);
alter table public.cf_publisher_analytics_ingest_limits enable row level security;
revoke all on public.cf_publisher_analytics_ingest_limits from public, anon, authenticated, service_role;

create or replace function public.cf_record_publisher_analytics_event(
    p_publisher_id uuid, p_event_key uuid, p_event_type text,
    p_project_id text, p_install_fingerprint text
)
returns boolean language plpgsql security definer
set search_path = public, pg_temp
as $$
declare v_inserted integer; v_count integer; v_window timestamptz;
begin
    if p_publisher_id is null or p_event_key is null
       or p_event_type not in ('profile_view','project_view','download')
       or length(coalesce(p_install_fingerprint,'')) not between 16 and 256 then
        raise exception 'invalid_analytics_event' using errcode = '22023';
    end if;
    if p_event_type = 'profile_view' and p_project_id is not null then
        raise exception 'profile_event_must_not_have_project' using errcode = '22023';
    end if;
    if p_event_type <> 'profile_view' and coalesce(trim(p_project_id),'') = '' then
        raise exception 'project_id_required' using errcode = '22023';
    end if;

    insert into public.cf_publisher_analytics_events(publisher_id,event_key,event_type,project_id,actor_hash)
    values (p_publisher_id,p_event_key,p_event_type,p_project_id,
            encode(extensions.digest(p_install_fingerprint,'sha256'),'hex'))
    on conflict (publisher_id,event_key) do nothing;
    get diagnostics v_inserted = row_count;
    if v_inserted = 0 then return false; end if;

    v_window := date_trunc('hour',now());
    insert into public.cf_publisher_analytics_ingest_limits(publisher_id,window_start,event_count)
    values (p_publisher_id,v_window,1)
    on conflict (publisher_id,window_start) do update
       set event_count = public.cf_publisher_analytics_ingest_limits.event_count + 1
    returning event_count into v_count;
    if v_count > 600 then
        raise exception 'analytics_ingestion_rate_limit_exceeded' using errcode = '54000';
    end if;
    return true;
end;
$$;
revoke all on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) from public, anon, authenticated;
grant execute on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) to service_role;

create or replace function public.cf_cleanup_publisher_analytics_ingest_limits(p_keep_hours integer default 48)
returns integer
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare v_deleted integer;
begin
    if p_keep_hours < 1 or p_keep_hours > 168 then
        raise exception 'invalid_retention_window' using errcode = '22023';
    end if;
    delete from public.cf_publisher_analytics_ingest_limits
     where window_start < now() - make_interval(hours => p_keep_hours);
    get diagnostics v_deleted = row_count;
    return v_deleted;
end;
$$;
revoke all on function public.cf_cleanup_publisher_analytics_ingest_limits(integer) from public, anon, authenticated;
grant execute on function public.cf_cleanup_publisher_analytics_ingest_limits(integer) to service_role;

comment on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) is
'Service-role-only analytics ingestion with event-key idempotency and a 600 newly accepted events/hour per publisher limit. Fingerprints are SHA-256 hashed before storage.';

commit;
