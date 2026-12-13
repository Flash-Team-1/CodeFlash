-- CodeFlash Verified+ hardening and client grants.
-- Apply after 001_verified_plus_foundation.sql in staging first.

begin;

-- A callable SECURITY DEFINER helper must not become an oracle for another user's plan.
create or replace function public.cf_has_publisher_entitlement(p_user_id uuid, p_feature_key text)
returns boolean
language sql
stable
security definer
set search_path = public, pg_temp
as $$
    select p_user_id = auth.uid() and exists (
        select 1
        from public.cf_publisher_entitlements e
        where e.user_id = auth.uid()
          and e.feature_key = p_feature_key
          and e.revoked_at is null
          and e.starts_at <= now()
          and (e.expires_at is null or e.expires_at > now())
    );
$$;
revoke all on function public.cf_has_publisher_entitlement(uuid, text) from public;
revoke all on function public.cf_has_publisher_entitlement(uuid, text) from anon;
grant execute on function public.cf_has_publisher_entitlement(uuid, text) to authenticated;

-- Bound evidence at the database boundary too; clients are not a security boundary.
do $$
begin
    if not exists (
        select 1 from pg_constraint
        where conname = 'cf_verification_evidence_array_check'
          and conrelid = 'public.cf_verification_requests'::regclass
    ) then
        alter table public.cf_verification_requests
            add constraint cf_verification_evidence_array_check
            check (case when jsonb_typeof(evidence) = 'array' then jsonb_array_length(evidence) <= 10 else false end);
    end if;
end;
$$;

-- One outstanding review request per account. A rejected/suspended request does not block a new one.
create unique index if not exists cf_verification_one_pending_per_user_idx
    on public.cf_verification_requests(user_id)
    where status = 'pending';

-- Explicit PostgREST table grants. RLS remains the row-level authority.
grant select, insert on public.cf_verification_requests to authenticated;
grant select on public.cf_publisher_entitlements to authenticated;

grant select, insert, update on public.cf_publisher_profiles to authenticated;
grant select on public.cf_publisher_profiles to anon;

grant select, insert, update, delete on public.cf_publisher_featured_items to authenticated;
grant select, insert, update, delete on public.cf_publisher_announcements to authenticated;
grant select on public.cf_publisher_announcements to anon;

grant select, insert on public.cf_publisher_teams to authenticated;
grant select on public.cf_publisher_team_members to authenticated;
grant select on public.cf_publisher_team_projects to authenticated;

grant select, insert, update, delete on public.cf_github_connections to authenticated;
grant select, insert, update, delete on public.cf_publisher_api_keys to authenticated;

grant select, insert on public.cf_project_ownership_claims to authenticated;

grant select, insert, update, delete on public.cf_verified_collections to authenticated;
grant select, insert, update, delete on public.cf_verified_collection_items to authenticated;
grant select on public.cf_verified_collections to anon;
grant select on public.cf_verified_collection_items to anon;

grant select, insert, update, delete on public.cf_exclusive_posts to authenticated;

-- Premium profile fields are writable only while the profile entitlement is active.
drop policy if exists cf_profile_insert_own on public.cf_publisher_profiles;
drop policy if exists cf_profile_update_own on public.cf_publisher_profiles;
create policy cf_profile_insert_own on public.cf_publisher_profiles
for insert to authenticated
with check (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'premium_profile'));
create policy cf_profile_update_own on public.cf_publisher_profiles
for update to authenticated
using (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'premium_profile'))
with check (user_id = auth.uid() and public.cf_has_publisher_entitlement(auth.uid(), 'premium_profile'));

-- Child collection writes must remain entitled even if a collection predates a revoked grant.
drop policy if exists cf_collection_items_manage_owner on public.cf_verified_collection_items;
create policy cf_collection_items_manage_owner on public.cf_verified_collection_items
for all to authenticated
using (exists (
    select 1 from public.cf_verified_collections c
    where c.id = collection_id
      and c.owner_id = auth.uid()
      and public.cf_has_publisher_entitlement(auth.uid(), 'verified_collections')
))
with check (exists (
    select 1 from public.cf_verified_collections c
    where c.id = collection_id
      and c.owner_id = auth.uid()
      and public.cf_has_publisher_entitlement(auth.uid(), 'verified_collections')
));

commit;
