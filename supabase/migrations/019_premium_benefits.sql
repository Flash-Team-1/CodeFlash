-- CodeFlash Premium benefits completion.
-- Adds the benefit keys and server-side enforcement that Verified+ (001-018) did not cover:
-- ad-free, monthly AI points, early access, beta channel, priority review, pinned publisher
-- replies, cloud sync blobs, reserved handles (impersonation protection) and priority support.
--
-- Model: a benefit is held when the account has an active entitlement for its key, OR when the
-- account has an approved verification request and the key is part of the core verified bundle
-- (cf_premium_core_keys). Entitlements stay server-managed; the client never grants itself
-- anything. cf_sync_verified_entitlements() materialises the core bundle as entitlement rows so
-- every existing RLS policy that checks cf_has_publisher_entitlement keeps working unchanged.
--
-- Deployment notes (see docs/verified-plus/README.md):
-- * Paid-plan verification lives in the existing store schema (store_my_verification). If that
--   state is not mirrored into cf_verification_requests as an approved row, run the sync from a
--   trusted job/admin action after confirming a payment, or extend cf_is_verified_publisher()
--   below to also read the store schema's verified flag once its column is confirmed in staging.
-- * The AI-points ledger is the source of truth for grants. Crediting the actual AI wallet must
--   happen in the ai-proxy / a service-role job reading cf_premium_ai_grants where credited_at
--   is null; the client claim RPC only records the idempotent grant.

begin;

-- ---------------------------------------------------------------------------
-- Core bundle + benefit check
-- ---------------------------------------------------------------------------

create or replace function public.cf_premium_core_keys()
returns text[]
language sql immutable
as $$
    select array[
        'ad_free','ai_points_bonus','early_access','beta_channel','priority_review',
        'pinned_reply','cloud_sync','premium_themes','priority_support',
        'premium_profile','profile_themes','featured_content','publisher_announcements',
        'exclusive_posts','verified_collections','ownership_protection','publisher_studio',
        'developer_portfolio','download_insights'
    ];
$$;

create or replace function public.cf_is_verified_publisher(p_user_id uuid)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $$
    select exists (
        select 1 from public.cf_verification_requests r
        where r.user_id = p_user_id and r.status = 'approved'
    );
$$;

create or replace function public.cf_has_premium_benefit(p_user_id uuid, p_feature_key text)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $$
    select public.cf_has_publisher_entitlement(p_user_id, p_feature_key)
        or (p_feature_key = any (public.cf_premium_core_keys())
            and public.cf_is_verified_publisher(p_user_id));
$$;

revoke all on function public.cf_premium_core_keys() from public, anon;
revoke all on function public.cf_is_verified_publisher(uuid) from public, anon;
revoke all on function public.cf_has_premium_benefit(uuid, text) from public, anon;
grant execute on function public.cf_premium_core_keys() to authenticated;
grant execute on function public.cf_is_verified_publisher(uuid) to authenticated;
grant execute on function public.cf_has_premium_benefit(uuid, text) to authenticated;

-- Materialise the core bundle for the caller when their verification is approved.
-- Idempotent: existing active grants are left alone. Returns how many keys are active after.
create or replace function public.cf_sync_verified_entitlements()
returns integer
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_key text;
    v_count integer;
begin
    if v_user is null then
        raise exception 'sign_in_required' using errcode = '42501';
    end if;
    if not public.cf_is_verified_publisher(v_user) then
        return 0;
    end if;
    foreach v_key in array public.cf_premium_core_keys() loop
        if not public.cf_has_publisher_entitlement(v_user, v_key) then
            insert into public.cf_publisher_entitlements(user_id, feature_key, grant_source)
            values (v_user, v_key, 'system');
        end if;
    end loop;
    select count(*) into v_count
      from public.cf_publisher_entitlements e
     where e.user_id = v_user and e.revoked_at is null
       and e.starts_at <= now() and (e.expires_at is null or e.expires_at > now());
    return v_count;
end;
$$;
revoke all on function public.cf_sync_verified_entitlements() from public, anon;
grant execute on function public.cf_sync_verified_entitlements() to authenticated;

-- Admin grants: same guard as 016/017, extended with the new benefit keys. A grant still
-- requires an approved verification request, so paid premium sold outside verification must be
-- granted by a trusted service-role path, never by the client.
create or replace function public.cf_admin_grant_entitlement(
    p_user_id uuid,
    p_feature_key text,
    p_expires_at timestamptz default null
)
returns uuid
language plpgsql security definer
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
    if not public.cf_is_verified_publisher(p_user_id) then
        raise exception 'verified_account_required' using errcode = '42501';
    end if;
    if p_feature_key not in (
        'premium_profile','advanced_analytics','featured_content','profile_themes',
        'publisher_studio','release_manager','download_insights','publisher_announcements',
        'team_management','exclusive_posts','priority_messages','developer_portfolio',
        'developer_api','github_sync','verified_collections','ownership_protection',
        'ad_free','ai_points_bonus','early_access','beta_channel','priority_review',
        'pinned_reply','cloud_sync','premium_themes','priority_support'
    ) then
        raise exception 'unknown_verified_plus_feature' using errcode = '22023';
    end if;
    if p_expires_at is not null and p_expires_at <= now() then
        raise exception 'entitlement_expiry_must_be_future' using errcode = '22023';
    end if;

    select e.id into v_id
      from public.cf_publisher_entitlements e
     where e.user_id = p_user_id and e.feature_key = p_feature_key
       and e.revoked_at is null and e.starts_at <= now()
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

-- ---------------------------------------------------------------------------
-- Monthly AI points grant (idempotent per UTC month)
-- ---------------------------------------------------------------------------

create table if not exists public.cf_premium_ai_grants (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    period text not null check (period ~ '^[0-9]{4}-[0-9]{2}$'),
    points integer not null check (points between 1 and 100000),
    credited_at timestamptz,
    created_at timestamptz not null default now(),
    unique(user_id, period)
);
alter table public.cf_premium_ai_grants enable row level security;
drop policy if exists cf_ai_grants_read_own on public.cf_premium_ai_grants;
create policy cf_ai_grants_read_own on public.cf_premium_ai_grants
for select to authenticated using (user_id = auth.uid());

create or replace function public.cf_claim_monthly_ai_points(p_points integer default 500)
returns jsonb
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_period text := to_char(now() at time zone 'utc', 'YYYY-MM');
    v_row public.cf_premium_ai_grants;
    v_granted boolean := false;
begin
    if v_user is null then
        raise exception 'sign_in_required' using errcode = '42501';
    end if;
    if not public.cf_has_premium_benefit(v_user, 'ai_points_bonus') then
        raise exception 'premium_benefit_required' using errcode = '42501';
    end if;
    if p_points is null or p_points < 1 or p_points > 100000 then
        raise exception 'invalid_points' using errcode = '22023';
    end if;
    insert into public.cf_premium_ai_grants(user_id, period, points)
    values (v_user, v_period, p_points)
    on conflict (user_id, period) do nothing
    returning * into v_row;
    if v_row.id is not null then
        v_granted := true;
    else
        select * into v_row from public.cf_premium_ai_grants
         where user_id = v_user and period = v_period;
    end if;
    return jsonb_build_object(
        'granted', v_granted,
        'points', v_row.points,
        'period', v_row.period,
        'credited', v_row.credited_at is not null
    );
end;
$$;
revoke all on function public.cf_claim_monthly_ai_points(integer) from public, anon;
grant execute on function public.cf_claim_monthly_ai_points(integer) to authenticated;

-- ---------------------------------------------------------------------------
-- Cloud sync blobs (settings / themes / shortcuts / templates / project backup)
-- ---------------------------------------------------------------------------

create table if not exists public.cf_premium_sync_blobs (
    user_id uuid not null references auth.users(id) on delete cascade,
    kind text not null check (kind in ('settings','themes','shortcuts','templates','project_backup')),
    payload jsonb not null,
    size_bytes integer not null check (size_bytes between 0 and 262144),
    updated_at timestamptz not null default now(),
    primary key (user_id, kind)
);
alter table public.cf_premium_sync_blobs enable row level security;
drop policy if exists cf_sync_blobs_own on public.cf_premium_sync_blobs;
create policy cf_sync_blobs_own on public.cf_premium_sync_blobs
for all to authenticated
using (user_id = auth.uid() and public.cf_has_premium_benefit(auth.uid(), 'cloud_sync'))
with check (user_id = auth.uid() and public.cf_has_premium_benefit(auth.uid(), 'cloud_sync'));

create or replace function public.cf_premium_sync_put(p_kind text, p_payload jsonb)
returns timestamptz
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_size integer := octet_length(p_payload::text);
    v_at timestamptz;
begin
    if v_user is null or not public.cf_has_premium_benefit(v_user, 'cloud_sync') then
        raise exception 'premium_benefit_required' using errcode = '42501';
    end if;
    if p_kind not in ('settings','themes','shortcuts','templates','project_backup') then
        raise exception 'unknown_sync_kind' using errcode = '22023';
    end if;
    if v_size > 262144 then
        raise exception 'sync_payload_too_large' using errcode = '22023';
    end if;
    insert into public.cf_premium_sync_blobs(user_id, kind, payload, size_bytes, updated_at)
    values (v_user, p_kind, p_payload, v_size, now())
    on conflict (user_id, kind) do update
        set payload = excluded.payload, size_bytes = excluded.size_bytes, updated_at = now()
    returning updated_at into v_at;
    return v_at;
end;
$$;
revoke all on function public.cf_premium_sync_put(text, jsonb) from public, anon;
grant execute on function public.cf_premium_sync_put(text, jsonb) to authenticated;

-- ---------------------------------------------------------------------------
-- Pinned publisher replies on reviews
-- ---------------------------------------------------------------------------

create table if not exists public.cf_review_replies (
    id uuid primary key default gen_random_uuid(),
    item_slug text not null check (length(trim(item_slug)) between 1 and 200),
    review_author_id uuid not null,
    publisher_id uuid not null references auth.users(id) on delete cascade,
    body text not null check (length(trim(body)) between 1 and 2000),
    pinned boolean not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique(item_slug, review_author_id, publisher_id)
);
create index if not exists cf_review_replies_item_idx on public.cf_review_replies(item_slug, pinned desc, updated_at desc);
alter table public.cf_review_replies enable row level security;
drop policy if exists cf_review_replies_read on public.cf_review_replies;
create policy cf_review_replies_read on public.cf_review_replies
for select to anon, authenticated using (true);
drop policy if exists cf_review_replies_write_own on public.cf_review_replies;
create policy cf_review_replies_write_own on public.cf_review_replies
for all to authenticated
using (publisher_id = auth.uid() and public.cf_has_premium_benefit(auth.uid(), 'pinned_reply'))
with check (publisher_id = auth.uid() and public.cf_has_premium_benefit(auth.uid(), 'pinned_reply'));

create or replace function public.cf_set_pinned_reply(
    p_item_slug text, p_review_author_id uuid, p_body text, p_pinned boolean default true
)
returns uuid
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_id uuid;
begin
    if v_user is null or not public.cf_has_premium_benefit(v_user, 'pinned_reply') then
        raise exception 'premium_benefit_required' using errcode = '42501';
    end if;
    if p_body is null or length(trim(p_body)) not between 1 and 2000 then
        raise exception 'invalid_reply_body' using errcode = '22023';
    end if;
    insert into public.cf_review_replies(item_slug, review_author_id, publisher_id, body, pinned)
    values (p_item_slug, p_review_author_id, v_user, trim(p_body), coalesce(p_pinned, true))
    on conflict (item_slug, review_author_id, publisher_id) do update
        set body = excluded.body, pinned = excluded.pinned, updated_at = now()
    returning id into v_id;
    return v_id;
end;
$$;
revoke all on function public.cf_set_pinned_reply(text, uuid, text, boolean) from public, anon;
grant execute on function public.cf_set_pinned_reply(text, uuid, text, boolean) to authenticated;

-- ---------------------------------------------------------------------------
-- Beta channel for followers
-- ---------------------------------------------------------------------------

create table if not exists public.cf_beta_channels (
    publisher_id uuid not null references auth.users(id) on delete cascade,
    item_slug text not null check (length(trim(item_slug)) between 1 and 200),
    audience text not null default 'followers' check (audience in ('followers','verified','public')),
    active boolean not null default true,
    updated_at timestamptz not null default now(),
    primary key (publisher_id, item_slug)
);
alter table public.cf_beta_channels enable row level security;
drop policy if exists cf_beta_channels_read on public.cf_beta_channels;
create policy cf_beta_channels_read on public.cf_beta_channels
for select to anon, authenticated using (active);
drop policy if exists cf_beta_channels_write_own on public.cf_beta_channels;
create policy cf_beta_channels_write_own on public.cf_beta_channels
for all to authenticated
using (publisher_id = auth.uid() and public.cf_has_premium_benefit(auth.uid(), 'beta_channel'))
with check (publisher_id = auth.uid() and public.cf_has_premium_benefit(auth.uid(), 'beta_channel'));

create or replace function public.cf_can_access_beta(p_publisher_id uuid, p_item_slug text)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $$
    select exists (
        select 1 from public.cf_beta_channels b
        where b.publisher_id = p_publisher_id and b.item_slug = p_item_slug and b.active
          and (
              b.audience = 'public'
              or auth.uid() = p_publisher_id
              or (b.audience = 'verified' and public.cf_is_verified_publisher(auth.uid()))
              or (b.audience = 'followers' and exists (
                    select 1 from public.cf_publisher_followers f
                    where f.publisher_id = p_publisher_id and f.follower_id = auth.uid()))
          )
    );
$$;
revoke all on function public.cf_can_access_beta(uuid, text) from public, anon;
grant execute on function public.cf_can_access_beta(uuid, text) to authenticated;

-- ---------------------------------------------------------------------------
-- Priority review ordering + reserved handles + priority support
-- ---------------------------------------------------------------------------

-- 0 = review first (verified / priority_review benefit), 1 = normal queue.
-- store_review_queue should order by cf_review_priority(submitter_id), created_at.
create or replace function public.cf_review_priority(p_user_id uuid)
returns integer
language sql stable security definer
set search_path = public, pg_temp
as $$
    select case when public.cf_has_premium_benefit(p_user_id, 'priority_review') then 0 else 1 end;
$$;
revoke all on function public.cf_review_priority(uuid) from public, anon;
grant execute on function public.cf_review_priority(uuid) to authenticated;

create table if not exists public.cf_reserved_handles (
    handle text primary key check (handle = lower(handle) and length(handle) between 1 and 64),
    user_id uuid references auth.users(id) on delete set null,
    reason text not null default 'verified_publisher',
    created_at timestamptz not null default now()
);
alter table public.cf_reserved_handles enable row level security;
drop policy if exists cf_reserved_handles_read on public.cf_reserved_handles;
create policy cf_reserved_handles_read on public.cf_reserved_handles
for select to anon, authenticated using (true);

create or replace function public.cf_handle_is_reserved(p_handle text, p_for_user uuid default null)
returns boolean
language sql stable security definer
set search_path = public, pg_temp
as $$
    select exists (
        select 1 from public.cf_reserved_handles r
        where r.handle = lower(trim(p_handle))
          and (p_for_user is null or r.user_id is distinct from p_for_user)
    );
$$;
revoke all on function public.cf_handle_is_reserved(text, uuid) from public, anon;
grant execute on function public.cf_handle_is_reserved(text, uuid) to anon, authenticated;

create or replace function public.cf_admin_reserve_handle(p_handle text, p_user_id uuid, p_reason text default 'verified_publisher')
returns void
language plpgsql security definer
set search_path = public, pg_temp
as $$
begin
    if auth.uid() is null or not public.store_is_admin() then
        raise exception 'moderator_required' using errcode = '42501';
    end if;
    insert into public.cf_reserved_handles(handle, user_id, reason)
    values (lower(trim(p_handle)), p_user_id, coalesce(nullif(trim(p_reason), ''), 'verified_publisher'))
    on conflict (handle) do update set user_id = excluded.user_id, reason = excluded.reason;
end;
$$;
revoke all on function public.cf_admin_reserve_handle(text, uuid, text) from public, anon;
grant execute on function public.cf_admin_reserve_handle(text, uuid, text) to authenticated;

create table if not exists public.cf_support_requests (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    category text not null default 'support' check (category in ('support','impersonation','report','billing','other')),
    subject text not null check (length(trim(subject)) between 1 and 200),
    body text not null check (length(trim(body)) between 1 and 5000),
    priority integer not null default 1 check (priority in (0, 1)),
    status text not null default 'open' check (status in ('open','answered','closed')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);
create index if not exists cf_support_queue_idx on public.cf_support_requests(status, priority, created_at);
alter table public.cf_support_requests enable row level security;
drop policy if exists cf_support_read_own_or_admin on public.cf_support_requests;
create policy cf_support_read_own_or_admin on public.cf_support_requests
for select to authenticated using (user_id = auth.uid() or public.store_is_admin());
drop policy if exists cf_support_insert_own on public.cf_support_requests;
create policy cf_support_insert_own on public.cf_support_requests
for insert to authenticated with check (user_id = auth.uid());
drop policy if exists cf_support_update_admin on public.cf_support_requests;
create policy cf_support_update_admin on public.cf_support_requests
for update to authenticated using (public.store_is_admin()) with check (public.store_is_admin());

create or replace function public.cf_create_support_request(p_category text, p_subject text, p_body text)
returns uuid
language plpgsql security definer
set search_path = public, pg_temp
as $$
declare
    v_user uuid := auth.uid();
    v_id uuid;
begin
    if v_user is null then
        raise exception 'sign_in_required' using errcode = '42501';
    end if;
    insert into public.cf_support_requests(user_id, category, subject, body, priority)
    values (
        v_user,
        case when p_category in ('support','impersonation','report','billing','other') then p_category else 'support' end,
        trim(p_subject), trim(p_body),
        case when public.cf_has_premium_benefit(v_user, 'priority_support') then 0 else 1 end
    )
    returning id into v_id;
    return v_id;
end;
$$;
revoke all on function public.cf_create_support_request(text, text, text) from public, anon;
grant execute on function public.cf_create_support_request(text, text, text) to authenticated;

commit;
