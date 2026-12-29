#!/usr/bin/env python3
"""Prepare an isolated Supabase CLI migration set for local database tests.

The kept migrations (supabase/migrations/) build on the existing CodeFlash
Store schema (store_publishers, store_items, store_is_admin(), ...), which
does not exist in a fresh local database. This writes a local-only fixture
migration that sorts before them so those dependencies exist when the real
migrations run. The fixture is never committed or deployed.
"""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
target = root / "supabase" / "migrations"
target.mkdir(parents=True, exist_ok=True)

fixture = """-- Local-only compatibility fixture; never deploy to production.
-- Stubs the pre-existing CodeFlash Store schema that the kept migrations
-- depend on, so the chain can run against a fresh local database.
create extension if not exists pgcrypto;

create table if not exists public.store_publishers (
  id uuid primary key references auth.users(id) on delete cascade,
  handle text unique,
  verified boolean not null default false,
  verified_until timestamptz,
  avatar_url text,
  display_name text
);
-- The downloadable-plugin catalog as it exists before 024 adds `changelog`.
create table if not exists public.plugin_catalog (
  id text primary key, name text not null, version text not null default '',
  download_url text not null default '', sort integer not null default 0
);
-- Already returns authorAvatarUrl, so 022 is a no-op against the fixture.
create or replace function public.store_item_reviews(
  p_item text, p_sort text default null, p_limit integer default 50, p_offset integer default 0)
returns jsonb language sql stable as $$
  select jsonb_build_object('reviews', '[]'::jsonb, 'authorAvatarUrl', null)
$$;
create table if not exists public.store_items (
  id uuid primary key default gen_random_uuid(), slug text not null unique,
  publisher_id uuid references public.store_publishers(id) on delete set null,
  updated_at timestamptz not null default now()
);
create table if not exists public.store_item_versions (
  id uuid primary key default gen_random_uuid(),
  item_id uuid not null references public.store_items(id) on delete cascade,
  version text not null, version_code integer not null, storage_path text not null,
  size_bytes bigint not null, sha256 text not null, file_count integer not null,
  screenshot_paths text[] not null default '{}',
  file_manifest jsonb not null default '[]'::jsonb,
  status text not null default 'pending',
  submitter_id uuid references auth.users(id), changelog text,
  created_at timestamptz not null default now(),
  reviewed_at timestamptz,
  unique(item_id, version_code)
);

create table if not exists public.store_admins (
  user_id uuid primary key references auth.users(id) on delete cascade
);
create or replace function public.store_is_admin()
returns boolean language sql stable security definer set search_path = public, pg_temp
as $$ select exists (select 1 from public.store_admins where user_id = auth.uid()) $$;

create or replace function public.store_is_verified_now(p_user_id uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp
as $$
  select coalesce((
    select verified and (verified_until is null or verified_until > now())
    from public.store_publishers where id = p_user_id
  ), false)
$$;

create schema if not exists store_private;
create or replace function store_private.require_admin()
returns void language plpgsql stable security definer set search_path = public, pg_temp
as $$ begin
  if not public.store_is_admin() then
    raise exception 'admin_required' using errcode = '42501';
  end if;
end $$;
create or replace function store_private.submission_json(p_id uuid)
returns jsonb language sql stable security definer set search_path = public, pg_temp
as $$ select jsonb_build_object('id', p_id) $$;
"""

# "000_" sorts before the kept migrations, so the fixture applies first.
(target / "000_local_test_fixture.sql").write_text(fixture, encoding="utf-8")
migrations = [p for p in sorted(target.glob("*.sql")) if not p.name.startswith("000_")]
print(f"Prepared local fixture + {len(migrations)} migrations.")
