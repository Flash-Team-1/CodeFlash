-- Verified+ migration 010: GitHub OAuth credentials and reviewable release snapshots.
-- Requires Supabase Vault. Credentials are stored encrypted in Vault; only secret UUIDs are
-- referenced from application tables. All credential RPCs are service_role-only.

begin;

create extension if not exists supabase_vault with schema vault;

create table if not exists public.cf_github_oauth_states (
    state_hash text primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    expires_at timestamptz not null,
    created_at timestamptz not null default now()
);
alter table public.cf_github_oauth_states enable row level security;
revoke all on public.cf_github_oauth_states from anon, authenticated, service_role;
grant insert, delete on public.cf_github_oauth_states to service_role;

create table if not exists public.cf_github_oauth_grants (
    user_id uuid primary key references auth.users(id) on delete cascade,
    credential_ref text not null,
    granted_scopes text[] not null default '{}',
    updated_at timestamptz not null default now()
);
alter table public.cf_github_oauth_grants enable row level security;
revoke all on public.cf_github_oauth_grants from anon, authenticated, service_role;

create table if not exists public.cf_github_release_snapshots (
    id uuid primary key default gen_random_uuid(),
    connection_id uuid not null references public.cf_github_connections(id) on delete cascade,
    github_release_id bigint not null,
    tag_name text not null,
    release_name text not null default '',
    body text not null default '',
    html_url text not null,
    draft boolean not null default false,
    prerelease boolean not null default false,
    published_at timestamptz,
    raw_metadata jsonb not null default '{}'::jsonb,
    approval_status text not null default 'pending' check (approval_status in ('pending','approved','rejected')),
    approved_by uuid references auth.users(id) on delete set null,
    approved_at timestamptz,
    imported_at timestamptz not null default now(),
    unique(connection_id, github_release_id)
);
alter table public.cf_github_release_snapshots enable row level security;
revoke all on public.cf_github_release_snapshots from anon, authenticated;
grant select on public.cf_github_release_snapshots to service_role;
grant insert, update, delete on public.cf_github_release_snapshots to service_role;

create or replace function public.cf_consume_github_oauth_state(p_state_hash text)
returns uuid
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare v_user uuid;
begin
    delete from public.cf_github_oauth_states
     where state_hash = p_state_hash and expires_at > now()
     returning user_id into v_user;
    if v_user is null then raise exception 'invalid_or_expired_oauth_state' using errcode = '28000'; end if;
    return v_user;
end;
$$;
revoke all on function public.cf_consume_github_oauth_state(text) from public, anon, authenticated;
grant execute on function public.cf_consume_github_oauth_state(text) to service_role;

create or replace function public.cf_store_github_oauth_grant(
    p_user_id uuid, p_access_token text, p_scopes text[]
)
returns text
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare v_old text; v_new uuid;
begin
    if p_user_id is null or coalesce(length(p_access_token),0) < 20 or length(p_access_token) > 4096 then
        raise exception 'invalid_github_oauth_grant' using errcode = '22023';
    end if;
    select credential_ref into v_old from public.cf_github_oauth_grants where user_id = p_user_id for update;
    v_new := vault.create_secret(p_access_token, 'codeflash-github-' || p_user_id::text, 'Encrypted CodeFlash GitHub OAuth token');
    insert into public.cf_github_oauth_grants(user_id, credential_ref, granted_scopes, updated_at)
    values (p_user_id, v_new::text, coalesce(p_scopes,'{}'), now())
    on conflict (user_id) do update set credential_ref = excluded.credential_ref,
        granted_scopes = excluded.granted_scopes, updated_at = now();
    if v_old is not null then perform vault.delete_secret(v_old::uuid); end if;
    return v_new::text;
end;
$$;
revoke all on function public.cf_store_github_oauth_grant(uuid,text,text[]) from public, anon, authenticated;
grant execute on function public.cf_store_github_oauth_grant(uuid,text,text[]) to service_role;

create or replace function public.cf_get_github_oauth_credential(p_user_id uuid)
returns table(credential_ref text, access_token text, granted_scopes text[])
language sql security definer stable
set search_path = public, vault, pg_temp
as $$
    select g.credential_ref, s.decrypted_secret, g.granted_scopes
      from public.cf_github_oauth_grants g
      join vault.decrypted_secrets s on s.id = g.credential_ref::uuid
     where g.user_id = p_user_id
$$;
revoke all on function public.cf_get_github_oauth_credential(uuid) from public, anon, authenticated;
grant execute on function public.cf_get_github_oauth_credential(uuid) to service_role;

create or replace function public.cf_revoke_github_oauth(p_user_id uuid)
returns boolean
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare v_ref text;
begin
    delete from public.cf_github_oauth_grants where user_id = p_user_id returning credential_ref into v_ref;
    update public.cf_github_connections set status = 'revoked' where user_id = p_user_id;
    if v_ref is not null then perform vault.delete_secret(v_ref::uuid); end if;
    return v_ref is not null;
end;
$$;
revoke all on function public.cf_revoke_github_oauth(uuid) from public, anon, authenticated;
grant execute on function public.cf_revoke_github_oauth(uuid) to service_role;

create index if not exists cf_github_oauth_states_expiry_idx on public.cf_github_oauth_states(expires_at);
create index if not exists cf_github_release_snapshots_pending_idx on public.cf_github_release_snapshots(connection_id, imported_at desc)
where approval_status = 'pending';

commit;
