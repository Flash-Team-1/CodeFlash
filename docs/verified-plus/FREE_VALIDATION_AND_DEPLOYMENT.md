# Verified+ — free validation and deployment notes

This workflow does not require a paid Supabase branch. Migrations 001–015 (including both 014 follow-ups) have now been applied to the connected Supabase project; local validation remains isolated and does not alter that remote database.

## What is now scaffolded

- Migration 010 adds one-time GitHub OAuth state, Supabase Vault-backed encrypted token storage, and release snapshots that remain pending until publisher approval.
- `verified-plus-github` handles OAuth start/callback, repository discovery, repository connection, release snapshot sync, and credential revocation.
- `verified-plus-analytics` accepts bounded pseudonymous events, resolves the publisher from the target profile or canonical Store item ownership, and calls the service-role-only analytics RPC. It never attributes a view to the viewer's account.
- `verified-plus-api` validates scoped API keys and implements read-only profile, analytics, publisher-owned project, and publisher-owned release endpoints. Project/release reads are filtered through canonical `store_items.publisher_id` ownership and use bounded pagination. Mutation routes remain unavailable until canonical Store write contracts are integrated; no unsafe placeholder writes are exposed.
- `verified-plus-maintenance` performs authenticated retention cleanup for expired OAuth states and API/analytics rate-limit windows. A GitHub Actions workflow can call it daily once its two repository secrets are configured.
- Migration 012 caps accepted analytics events at 600 per publisher per hour and adds retention cleanup for the ingest counters.
- Migration 013 adds a service-role-only aggregate RPC for API analytics, avoiding raw event downloads and PostgREST row-limit truncation.
- A dependency-free static contract test runs in GitHub Actions without requiring a Supabase project.
- A separate GitHub Actions workflow initializes a disposable local Supabase stack, applies all 18 SQL migration files, and asserts that every Verified+ table has RLS enabled and sensitive grants remain restricted.
- Publisher Studio now exposes team member listing, role changes, removals, team audit history, collection item listing/removal/reordering, and GitHub repository/release snapshot review.

## Required Edge Function secrets

Supabase injects its project URL and server keys into Edge Functions. Configure only the external integration secrets below before enabling OAuth/maintenance:

- The built-in `SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY` must remain server-side; never copy the service-role key into Android, Desktop, GitHub repository files, or build artifacts.
- `GITHUB_CLIENT_ID`
- `GITHUB_CLIENT_SECRET`
- `GITHUB_REDIRECT_URI` (exact callback URL for `verified-plus-github`)
- `CODEFLASH_GITHUB_RETURN_URL` (use the existing Android return link `codeassist://agent`; it is already registered in the app manifest and opens the app after the callback)
- `VERIFIED_PLUS_MAINTENANCE_SECRET` (long random secret shared only with the scheduled cleanup workflow)

GitHub OAuth currently requests `read:user` and `public_repo` only, so this implementation is limited to public repositories. Do not add the broad `repo` scope for private repositories; private-repository support should use a GitHub App installation with read-only Contents and Metadata permissions.

## Free local validation

Run:

```sh
python3 scripts/verified_plus_contract_test.py
```

For a reproducible local run, the Verified+ local database workflow creates a local-only compatibility fixture for the existing Store ownership and version tables and applies all 18 SQL migration files to a disposable Supabase CLI stack. It does not use or modify the connected production project. The fixture's store_is_admin() always returns false and must never be deployed.

## Deployment order

1. Review and apply all 18 SQL migration files to a disposable local Supabase database.
2. Set Edge Function secrets in the local environment.
3. Deploy the four already-created Edge Functions to a disposable/non-production project when reproducing this setup.
4. Test OAuth state replay/expiry, denial of private repositories under the public-only scope, release sync idempotency, API key scope denial, 120/minute rate limiting, analytics deduplication, and token revocation.
5. Only after those tests, configure production secrets and deploy through a reviewed release process.

## Current hard limits

- GitHub release sync imports metadata as pending snapshots. After publisher approval, the trusted Edge Function can validate a selected ZIP asset, reject unsafe paths/signing material, calculate SHA-256 and insert a pending row into the existing store_item_versions review queue. This does not publish automatically; normal moderator approval remains required.
- API GET routes expose publisher-owned projects and releases with bounded pagination and canonical ownership filters. Project/release mutation routes remain unavailable (501) until they can reuse canonical Store write services.
- Analytics client fingerprints are treated as pseudonymous input, validated and hashed by SQL. A production client should derive a stable random installation identifier, not send account IDs, email, IP addresses, or device hardware identifiers.
- Migration 011 adds team role changes, member listing, team audit retrieval, collection reordering, and canonical ownership transfer for store_items and collab_projects. Publisher Studio now exposes member role changes, roster/audit history, and collection item listing/reordering.
- All 18 SQL migration files are applied. The four Edge Functions are deployed and ACTIVE, but GitHub OAuth and scheduled cleanup remain disabled until required secrets are configured. Run authenticated end-to-end tests before enabling production traffic.
