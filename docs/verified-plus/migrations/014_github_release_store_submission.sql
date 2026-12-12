-- Verified+ migration 014: link approved GitHub release snapshots to canonical Store review rows.
-- This records the resulting pending Store version, never auto-approves or publishes it.
begin;
alter table public.cf_github_release_snapshots
    add column if not exists store_item_version_id uuid references public.store_item_versions(id) on delete set null,
    add column if not exists prepared_at timestamptz,
    add column if not exists asset_name text;
create unique index if not exists cf_github_release_snapshots_store_version_idx
    on public.cf_github_release_snapshots(store_item_version_id)
    where store_item_version_id is not null;
commit;
