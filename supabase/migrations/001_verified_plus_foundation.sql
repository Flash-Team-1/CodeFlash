-- CodeFlash Verified+ foundation migration
-- Review against the live Supabase schema and apply in staging before production.
-- Verification is an identity/trust decision; entitlements are independent feature grants.

begin;

create extension if not exists pgcrypto;

create table if not exists public.cf_verification_requests (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    requested_role text not null check (requested_role in ('developer','publisher','studio')),
    status text not null default 'pending' check (status in ('pending','approved','rejected','suspended')),
    evidence jsonb not null default '[]'::jsonb,
    reviewer_id uuid references auth.users(id) on delete set null,
    reviewer_note text,
    created_at timestamptz not null default now(),
    reviewed_at timestamptz
);
create index if not exists cf_verification_requests_user_idx on public.cf_verification_requests(user_id, created_at desc);
create index if not exists cf_verification_requests_status_idx on public.cf_verification_requests(status, created_at);

create table if not exists public.cf_publisher_entitlements (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    feature_key text not null,
    grant_source text not null check (grant_source in ('admin','plan','promotion','system')),
    starts_at timestamptz not null default now(),
    expires_at timestamptz,
    revoked_at timestamptz,
    granted_by uuid references auth.users(id) on delete set null,
    metadata jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now(),
    constraint cf_entitlement_key_nonempty check (length(trim(feature_key)) between 2 and 80),
    constraint cf_entitlement_expiry_valid check (expires_at is null or expires_at > starts_at)
);
create index if not exists cf_entitlements_active_idx on public.cf_publisher_entitlements(user_id, feature_key, starts_at, expires_at)
where revoked_at is null;

create table if not exists public.cf_publisher_profiles (
    user_id uuid primary key references auth.users(id) on delete cascade,
    banner_url text,
    theme_key text not null default 'default',
    portfolio_slug text unique,
    portfolio_visible boolean not null default false,
    bio text,
    skills text[] not null default '{}',
    external_links jsonb not null default '[]'::jsonb,
    updated_at timestamptz not null default now()
);

create table if not exists public.cf_publisher_featured_items (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    item_type text not null check (item_type in ('post','project')),
    item_id text not null,
    position smallint not null check (position between 1 and 5),
    created_at timestamptz not null default now(),
    unique(user_id, item_type, item_id),
    unique(user_id, item_type, position)
);

create table if not exists public.cf_publisher_announcements (
    id uuid primary key default gen_random_uuid(),
    publisher_id uuid not null references auth.users(id) on delete cascade,
    title text not null check (length(trim(title)) between 1 and 120),
    body text not null check (length(trim(body)) between 1 and 5000),
    link_url text,
    scheduled_at timestamptz,
    published_at timestamptz,
    disabled_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create index if not exists cf_announcements_publisher_idx on public.cf_publisher_announcements(publisher_id, created_at desc);

create table if not exists public.cf_publisher_teams (
    id uuid primary key default gen_random_uuid(),
    name text not null check (length(trim(name)) between 2 and 80),
    slug text not null unique check (slug ~ '^[a-z0-9][a-z0-9-]{1,48}[a-z0-9]$'),
    owner_id uuid not null references auth.users(id) on delete restrict,
    created_at timestamptz not null default now()
);

create table if not exists public.cf_publisher_team_members (
    team_id uuid not null references public.cf_publisher_teams(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    role text not null check (role in ('owner','admin','developer')),
    invited_by uuid references auth.users(id) on delete set null,
    joined_at timestamptz not null default now(),
    primary key(team_id, user_id)
);
create index if not exists cf_team_members_user_idx on public.cf_publisher_team_members(user_id, team_id);

create table if not exists public.cf_publisher_team_projects (
    team_id uuid not null references public.cf_publisher_teams(id) on delete cascade,
    project_id text not null,
    permission text not null check (permission in ('read','release','manage')),
    primary key(team_id, project_id)
);

create table if not exists public.cf_github_connections (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    repository_id bigint not null,
    repository_full_name text not null,
    credential_ref text not null,
    granted_scopes text[] not null default '{}',
    status text not null default 'active' check (status in ('active','revoked','error')),
    last_synced_at timestamptz,
    created_at timestamptz not null default now(),
    unique(user_id, repository_id)
);

create table if not exists public.cf_publisher_api_keys (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    name text not null check (length(trim(name)) between 1 and 80),
    key_hash text not null unique,
    scopes text[] not null default '{}',
    last_used_at timestamptz,
    expires_at timestamptz,
    revoked_at timestamptz,
    created_at timestamptz not null default now()
);

create table if not exists public.cf_project_ownership_claims (
    id uuid primary key default gen_random_uuid(),
    project_id text not null,
    claimant_id uuid not null references auth.users(id) on delete cascade,
    evidence jsonb not null default '[]'::jsonb,
    status text not null default 'pending' check (status in ('pending','approved','rejected','withdrawn')),
    reviewer_id uuid references auth.users(id) on delete set null,
    reviewer_note text,
    created_at timestamptz not null default now(),
    reviewed_at timestamptz
);
create index if not exists cf_ownership_claims_project_idx on public.cf_project_ownership_claims(project_id, created_at desc);

create table if not exists public.cf_verified_collections (
    id uuid primary key default gen_random_uuid(),
    owner_id uuid not null references auth.users(id) on delete cascade,
    title text not null check (length(trim(title)) between 2 and 100),
    description text not null default '',
    visibility text not null default 'public' check (visibility in ('public','unlisted','private')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.cf_verified_collection_items (
    collection_id uuid not null references public.cf_verified_collections(id) on delete cascade,
    project_id text not null,
    position integer not null default 0,
    primary key(collection_id, project_id)
);

create table if not exists public.cf_exclusive_posts (
    id uuid primary key default gen_random_uuid(),
    publisher_id uuid not null references auth.users(id) on delete cascade,
    title text not null check (length(trim(title)) between 1 and 160),
    body text not null,
    audience text not null default 'followers' check (audience in ('followers','team','entitled')),
    required_feature text,
    published_at timestamptz,
    created_at timestamptz not null default now()
);

-- A single trusted helper for server-side entitlement checks.
create or replace function public.cf_has_publisher_entitlement(p_user_id uuid, p_feature_key text)
returns boolean
language sql
stable
security definer
set search_path = public, pg_temp
as $$
    select exists (
        select 1
        from public.cf_publisher_entitlements e
        where e.user_id = p_user_id
          and e.feature_key = p_feature_key
          and e.revoked_at is null
          and e.starts_at <= now()
          and (e.expires_at is null or e.expires_at > now())
    );
$$;
revoke all on function public.cf_has_publisher_entitlement(uuid, text) from public;
grant execute on function public.cf_has_publisher_entitlement(uuid, text) to authenticated;
create or replace function public.cf_is_team_member(p_team_id uuid, p_user_id uuid)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $team_member$
    select p_user_id = auth.uid() and exists (select 1 from public.cf_publisher_team_members m where m.team_id = p_team_id and m.user_id = p_user_id);
$team_member$;

create or replace function public.cf_is_team_admin(p_team_id uuid, p_user_id uuid)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $team_admin$
    select p_user_id = auth.uid() and exists (select 1 from public.cf_publisher_team_members m where m.team_id = p_team_id and m.user_id = p_user_id and m.role in ('owner','admin'));
$team_admin$;
revoke all on function public.cf_is_team_member(uuid, uuid) from public;
revoke all on function public.cf_is_team_admin(uuid, uuid) from public;
grant execute on function public.cf_is_team_member(uuid, uuid) to authenticated;
grant execute on function public.cf_is_team_admin(uuid, uuid) to authenticated;

-- Team creation always creates the owner membership row. The trigger runs as the table owner.
create or replace function public.cf_add_team_owner_membership()
returns trigger
language plpgsql
security definer
set search_path = public, pg_temp
as $team_owner$
begin
    insert into public.cf_publisher_team_members(team_id, user_id, role, invited_by)
    values (new.id, new.owner_id, 'owner', new.owner_id)
    on conflict (team_id, user_id) do update set role = 'owner';
    return new;
end;
$team_owner$;

drop trigger if exists cf_team_owner_membership on public.cf_publisher_teams;
create trigger cf_team_owner_membership
after insert on public.cf_publisher_teams
for each row execute function public.cf_add_team_owner_membership();

-- Team membership changes are only possible through this checked RPC, never direct table writes.
create or replace function public.cf_team_invite_member(p_team_id uuid, p_user_id uuid, p_role text)
returns void
language plpgsql
security definer
set search_path = public, pg_temp
as $team_invite$
begin
    if auth.uid() is null or not public.cf_is_team_admin(p_team_id, auth.uid()) then
        raise exception 'team_admin_required' using errcode = '42501';
    end if;
    if not public.cf_has_publisher_entitlement(auth.uid(), 'team_management') then
        raise exception 'team_management_entitlement_required' using errcode = '42501';
    end if;
    if p_role not in ('admin','developer') then
        raise exception 'invalid_team_role' using errcode = '22023';
    end if;
    insert into public.cf_publisher_team_members(team_id, user_id, role, invited_by)
    values (p_team_id, p_user_id, p_role, auth.uid())
    on conflict (team_id, user_id) do update
       set role = excluded.role, invited_by = excluded.invited_by
       where public.cf_publisher_team_members.role <> 'owner';
end;
$team_invite$;

create or replace function public.cf_team_remove_member(p_team_id uuid, p_user_id uuid)
returns void
language plpgsql
security definer
set search_path = public, pg_temp
as $team_remove$
begin
    if auth.uid() is null or not public.cf_is_team_admin(p_team_id, auth.uid()) then
        raise exception 'team_admin_required' using errcode = '42501';
    end if;
    if not public.cf_has_publisher_entitlement(auth.uid(), 'team_management') then
        raise exception 'team_management_entitlement_required' using errcode = '42501';
    end if;
    delete from public.cf_publisher_team_members
    where team_id = p_team_id and user_id = p_user_id and role <> 'owner';
end;
$team_remove$;

revoke all on function public.cf_team_invite_member(uuid, uuid, text) from public;
revoke all on function public.cf_team_remove_member(uuid, uuid) from public;
grant execute on function public.cf_team_invite_member(uuid, uuid, text) to authenticated;
grant execute on function public.cf_team_remove_member(uuid, uuid) to authenticated;




-- RLS: users may see their own requests and entitlements, but cannot self-approve or self-grant.
alter table public.cf_verification_requests enable row level security;
alter table public.cf_publisher_entitlements enable row level security;
alter table public.cf_publisher_profiles enable row level security;
alter table public.cf_publisher_featured_items enable row level security;
alter table public.cf_publisher_announcements enable row level security;
alter table public.cf_publisher_teams enable row level security;
alter table public.cf_publisher_team_members enable row level security;
alter table public.cf_publisher_team_projects enable row level security;
alter table public.cf_github_connections enable row level security;
alter table public.cf_publisher_api_keys enable row level security;
alter table public.cf_project_ownership_claims enable row level security;
alter table public.cf_verified_collections enable row level security;
alter table public.cf_verified_collection_items enable row level security;
alter table public.cf_exclusive_posts enable row level security;

create policy cf_verification_read_own on public.cf_verification_requests
for select to authenticated using (user_id = auth.uid());
create policy cf_verification_submit_own on public.cf_verification_requests
for insert to authenticated with check (user_id = auth.uid() and status = 'pending' and reviewer_id is null and reviewed_at is null);
create policy cf_entitlements_read_own on public.cf_publisher_entitlements
for select to authenticated using (user_id = auth.uid());
create policy cf_profile_read_public_or_own on public.cf_publisher_profiles
for select to anon, authenticated using (portfolio_visible or user_id = auth.uid());
create policy cf_profile_insert_own on public.cf_publisher_profiles
for insert to authenticated with check (user_id = auth.uid());
create policy cf_profile_update_own on public.cf_publisher_profiles
for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy cf_featured_read_own on public.cf_publisher_featured_items
for select to authenticated using (user_id = auth.uid());
create policy cf_featured_manage_own on public.cf_publisher_featured_items
for all to authenticated using (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'featured_content'))
with check (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'featured_content'));
create policy cf_announcements_read_published on public.cf_publisher_announcements
for select to anon, authenticated using (published_at is not null and disabled_at is null or publisher_id = auth.uid());
create policy cf_announcements_manage_own on public.cf_publisher_announcements
for all to authenticated using (publisher_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'publisher_announcements'))
with check (publisher_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'publisher_announcements'));
create policy cf_teams_read_member on public.cf_publisher_teams
for select to authenticated using (
    owner_id = auth.uid() or public.cf_is_team_member(id, auth.uid())
);
create policy cf_teams_create_owner on public.cf_publisher_teams
for insert to authenticated with check (owner_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'team_management'));
create policy cf_team_members_read_member on public.cf_publisher_team_members
for select to authenticated using (user_id = auth.uid() or public.cf_is_team_admin(team_id, auth.uid()));
create policy cf_team_projects_read_member on public.cf_publisher_team_projects
for select to authenticated using (public.cf_is_team_member(team_id, auth.uid()));
create policy cf_github_connections_own on public.cf_github_connections
for all to authenticated using (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'github_sync'))
with check (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'github_sync'));
create policy cf_api_keys_own on public.cf_publisher_api_keys
for all to authenticated using (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'developer_api'))
with check (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'developer_api'));
create policy cf_ownership_claims_read_own on public.cf_project_ownership_claims
for select to authenticated using (claimant_id = auth.uid());
create policy cf_ownership_claims_submit_own on public.cf_project_ownership_claims
for insert to authenticated with check (claimant_id = auth.uid() and status = 'pending' and reviewer_id is null and public.cf_has_publisher_entitlement(auth.uid(), 'ownership_protection'));
create policy cf_collections_read_public_or_own on public.cf_verified_collections
for select to anon, authenticated using (visibility = 'public' or owner_id = auth.uid());
create policy cf_collections_manage_own on public.cf_verified_collections
for all to authenticated using (owner_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'verified_collections'))
with check (owner_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'verified_collections'));
create policy cf_collection_items_read_visible on public.cf_verified_collection_items
for select to anon, authenticated using (exists (
    select 1 from public.cf_verified_collections c
    where c.id = collection_id and (c.visibility = 'public' or c.owner_id = auth.uid())
));
create policy cf_collection_items_manage_owner on public.cf_verified_collection_items
for all to authenticated using (exists (
    select 1 from public.cf_verified_collections c
    where c.id = collection_id and c.owner_id = auth.uid()
)) with check (exists (
    select 1 from public.cf_verified_collections c
    where c.id = collection_id and c.owner_id = auth.uid()
));
create policy cf_exclusive_posts_read_publisher on public.cf_exclusive_posts
for select to authenticated using (publisher_id = auth.uid());
create policy cf_exclusive_posts_manage_own on public.cf_exclusive_posts
for all to authenticated using (publisher_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'exclusive_posts'))
with check (publisher_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'exclusive_posts'));

-- No client-side insert/update policy exists for entitlements or review decisions by design.
commit;
