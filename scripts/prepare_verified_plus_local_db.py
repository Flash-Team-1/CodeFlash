#!/usr/bin/env python3
"""Prepare an isolated Supabase CLI migration set for Verified+ database tests."""
from datetime import datetime, timedelta
from pathlib import Path
import shutil
root = Path(__file__).resolve().parents[1]
source = root / "docs" / "verified-plus" / "migrations"
target = root / "supabase" / "migrations"
target.mkdir(parents=True, exist_ok=True)
fixture = """-- Local-only compatibility fixture; never deploy to production.
create table if not exists public.store_publishers (id uuid primary key references auth.users(id) on delete cascade);
create table if not exists public.store_items (
 id uuid primary key default gen_random_uuid(), slug text not null unique,
 publisher_id uuid references public.store_publishers(id) on delete set null,
 updated_at timestamptz not null default now()
);
create table if not exists public.collab_projects (
 id uuid primary key default gen_random_uuid(), owner_id uuid references auth.users(id) on delete set null
);
create table if not exists public.store_item_versions (
 id uuid primary key default gen_random_uuid(), item_id uuid not null references public.store_items(id) on delete cascade,
 version text not null, version_code integer not null, storage_path text not null, size_bytes bigint not null,
 sha256 text not null, file_count integer not null, screenshot_paths text[] not null default '{}',
 file_manifest jsonb not null default '[]'::jsonb, status text not null default 'pending',
 submitter_id uuid references auth.users(id), changelog text, created_at timestamptz not null default now(),
 unique(item_id, version_code)
);
create or replace function public.store_is_admin()
returns boolean language sql stable security definer set search_path = public, pg_temp
as $$ select false $$;
"""
(target / "20260101000000_verified_plus_test_fixture.sql").write_text(fixture, encoding="utf-8")
stamp = datetime(2026, 1, 1, 0, 0, 1)
for index, path in enumerate(sorted(source.glob("*.sql")), start=1):
    name = (stamp + timedelta(seconds=index - 1)).strftime("%Y%m%d%H%M%S") + "_" + path.name
    shutil.copyfile(path, target / name)
print(f"Prepared {len(list(source.glob('*.sql')))} Verified+ migrations plus local fixture.")
