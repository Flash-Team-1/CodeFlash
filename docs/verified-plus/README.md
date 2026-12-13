# CodeFlash Verified+ — Implementation Blueprint

> Status: implemented on the `premium` branch (ported from draft PR #1 `feature/verified-plus`,
> then polished and completed). Migrations live in `supabase/migrations/` (001-019). Not
> production-ready until migrations + Edge Functions are deployed to the intended Supabase
> project, secrets below are set, and staging E2E validation passes. `main` is untouched.

## Implementation status

The branch now contains an authenticated transport, account/moderation UI, Publisher Studio CRUD foundations, and database hardening migrations:

- `SupabaseVerifiedPlusService` reads the signed-in account's latest verification request and its own entitlement rows through PostgREST using the user's access token.
- Verification requests can be submitted with a bounded evidence list. RLS determines the caller identity and prevents a client from approving itself.
- The service is registered by the Android and desktop hosts, injected into `StoreBackend`, and exposed through the UI's `StoreService` contract.
- The You screen carries a compact Premium entry card opening the Premium hub
  (`PremiumHubScreen`): verified status/expiry, benefit catalogue with active/locked state,
  verification request form, premium profile editor (theme swatches, portfolio, bio, skills,
  links), monthly AI-points claim, cloud sync and priority support. `PublisherStudioScreen`
  holds analytics, API keys, featured/pinned items, announcements, exclusive posts, collections,
  teams/roles/audit, GitHub linking/release sync and ownership claims. All copy is in EN/AR
  string resources; destructive actions confirm first.
- Moderator controls are exposed through the existing moderator identity: pending review queue, approve/reject actions, entitlement grant and revoke. The privileged operations call database RPCs that re-check `store_is_admin()` server-side.
- `002_verified_plus_hardening.sql` tightens entitlement lookup to the caller's own account, adds one-pending-request protection, grants the required PostgREST table privileges, and enforces entitlements on premium profile and collection-item writes.
- `003_verified_plus_admin.sql` adds moderator-only review/grant/revoke RPCs, an admin-only review queue policy, and an audit log for privileged actions.
- `004_premium_profile_constraints.sql` adds database-side validation for premium profile themes, portfolio slugs, bios, skills and external links.
- `005_verified_plus_capabilities.sql` adds server-enforced featured-item limits, one-time API key creation/revocation (hash-only persistence), team project write policy, follower/team/entitlement exclusive-post access, moderator ownership-claim review/audit, and pseudonymous analytics event/aggregate RPCs.
- `006_verified_plus_api_key_privacy.sql` removes direct API-key table reads (including hashes) and exposes safe key metadata through a scoped RPC.
- `007_verified_plus_team_and_analytics_hardening.sql` restricts analytics ingestion to the trusted service role and adds auditable team invitations, invitation acceptance, membership removal and project permission RPCs.
- `008_verified_plus_announcement_workflow.sql` adds a server-side publish/disable operation that enforces the announcement entitlement and prevents early publication of scheduled announcements.
- `009_verified_plus_api_gateway.sql` adds a service-role-only API key validation RPC with expiry/revocation/scope checks, a 120 requests/minute per-key limit, last-used tracking, and a retention cleanup RPC for rate-limit rows.
- `010_github_oauth_vault_and_release_snapshots.sql` adds one-time OAuth state, encrypted Supabase Vault token references, revocation, and pending GitHub release snapshots.
- `011_team_collection_ownership_completion.sql` adds team role management/audit, collection reordering, and moderator-approved transfer into the canonical Store or collaboration project owner fields.
- `012_analytics_ingestion_limits.sql` adds a 600-events/hour per-publisher ingestion limit and cleanup of old rate-limit windows.
- `013_verified_plus_analytics_api_aggregation.sql` adds a service-role-only aggregate RPC for API analytics, preventing raw event downloads and silent row-limit truncation.
- `014_github_release_store_submission.sql` links an approved GitHub release snapshot to the canonical Store version row created from a verified ZIP asset. The resulting Store version remains pending moderator review.
- `014_verified_plus_function_privilege_hardening.sql` removes inherited `PUBLIC`/`anon` execution from every Verified+ RPC while preserving explicit authenticated and service-role grants.
- `015_verified_plus_service_role_entitlement.sql` adds a service-role-only entitlement helper so the server-side analytics API can authorize publisher access without relying on a user JWT.
- Analytics reads aggregate profile/project/download events from the publisher-only RPC. The trusted Edge Function resolves the publisher from the profile or canonical Store item owner; it never attributes a view to the viewer or trusts a client-supplied owner for project events. The service-role-only RPC applies idempotency and a 600-events/hour publisher limit. Real client event instrumentation and end-to-end validation are still required.
- Scoped API key list/create/revoke transport is wired. The secret is generated server-side, returned once, and only its SHA-256 hash is stored. The API gateway/rate-limit enforcement and secret display/copy lifecycle still require end-to-end validation.
- Publisher Studio now exposes team roster/member role changes/removals and audit history, collection item listing/removal/reordering, and GitHub OAuth repository selection plus release snapshot sync/review. An approved snapshot can be converted into a pending version row in the existing Store moderation queue after ZIP validation, SHA-256 calculation, path traversal checks, size limits and signing-secret scanning. Moderator approval remains required before publication. Private repositories are not supported by the current minimal public_repo OAuth scope.

All SQL migration files now have a reproducible disposable local Supabase CLI workflow in .github/workflows/verified-plus-local-db.yml. The workflow uses a test-only fixture for the legacy Store ownership schema; its store_is_admin() always returns false. Migrations 001-018 were reported applied to the connected Supabase project by PR #1;
migration 019 (premium benefits) still needs deployment there. The post-migration check confirms all 26 Verified+ tables have RLS enabled and no Verified+ function is executable by `anon`. The connected project is `flashteam273@gmail.com's Project`; confirm the intended environment before any future production changes. A client-side service key must never be used.

## Premium benefits completion (migration 019)

`019_premium_benefits.sql` adds the benefits Verified+ did not cover, all server-enforced:
core verified bundle (`cf_premium_core_keys`) + `cf_has_premium_benefit`, entitlement sync for
approved accounts, monthly AI-points grant ledger (`cf_claim_monthly_ai_points`, idempotent per
UTC month; wallet crediting happens in the ai-proxy/service-role job reading uncredited rows),
cloud-sync blobs with RLS + 256 KB cap (settings/themes/shortcuts/templates/project backup),
pinned publisher replies, beta channels with follower/verified/public access checks,
priority-review ordering helper (`cf_review_priority`; `store_review_queue` should order by it),
reserved handles for impersonation protection, and a priority support queue
(`cf_create_support_request`, verified accounts queue first).

Client surfaces wired to it: ad-free for verified accounts (existing AdController gate, rewarded
ads stay opt-in), premium profile frame + verified badge, store search verified filter/boost,
moderation queue priority ordering + chip, analytics event instrumentation (project_view on
listing open, download on install, through the analytics Edge Function), early access via the
existing server rollout audience `verified`.

Deployment checklist for 019: apply in staging, confirm `cf_is_verified_publisher` matches how
paid-plan verification is recorded (extend it to the store schema's verified flag if that state
is not mirrored into `cf_verification_requests`), wire the AI wallet credit job, order
`store_review_queue` by `cf_review_priority(submitter)`, then run the contract + local-DB checks.

## Goal

Turn verification into a trust signal and Verified+ into a developer/publisher toolset. Verification must never be purchasable by itself: it represents reviewed identity/ownership. Premium entitlements are separate, server-authorized capabilities that may be granted by plan or by an administrator.

## Existing CodeFlash integration points

The current codebase already contains publisher-facing surfaces and store infrastructure, including:
- `PublisherProfileScreen` and `ProfileHero` in `app/ide-ui-screens`.
- `PublisherHighlights` for publisher catalogue highlights.
- Store API contracts in `services/store-api`.
- Supabase-backed account, moderation, submissions, and store services in `services/store-impl`.
- Existing moderation and announcement UI.

The implementation should extend these established seams rather than create a parallel account or store stack.

## Product capabilities

### A. Profile and identity
1. **Premium Profile** — configurable banner, profile layout, featured projects, external links, public activity metrics.
2. **Advanced Analytics** — profile views, project views, unique downloads, daily/monthly trends, referrers where privacy-safe, follower growth, exportable reports.
3. **Verification Badge Types** — Verified Developer, Verified Publisher, Official Studio. Badge type is assigned by review/admin policy, not purchased.
4. **Featured Content** — pin up to three posts and five projects; server-enforced limits and ordering.
5. **Profile Themes** — curated color themes and backgrounds with accessible contrast and safe fallbacks.
6. **Developer Portfolio** — public shareable portfolio page with skills, links, featured work, and aggregate public statistics.

### B. Publisher tools
7. **Publisher Studio** — manage owned listings, metadata, media, releases, moderation state, and reviews from one dashboard.
8. **Advanced Release Manager** — Beta/Stable channels, release notes, version history, staged testers, notifications, and rollback metadata.
9. **Download Insights** — per-release downloads, unique installations where measurable, trends, ratings, and export.
10. **Publisher Announcements** — create, schedule, edit, disable, and archive announcements; measure impressions and engagement.
11. **GitHub Auto Sync** — connect a repository, detect Releases/tags, import changelogs and artifacts, then require publisher approval before publishing.
12. **Verified Collections** — curated collections of projects with ordering, tags, descriptions, and shareable pages.
13. **Project Ownership Protection** — verified ownership claims, transfer history, impersonation/copy reports, and reviewed dispute resolution.

### C. Collaboration and community
14. **Team Management** — studio/team creation, invitations, membership, roles (Owner/Admin/Developer), project-scoped permissions, and auditable ownership transfer.
15. **Exclusive Posts** — audience-restricted posts and early previews; access checks must happen server-side.
16. **Priority Messages** — inbox filters, folders, saved replies, and contact-request automation; do not promise delivery priority unless the messaging backend supports it.
17. **Creator Spotlight** — transparent, rotating discovery placements with eligibility rules and anti-abuse controls.
18. **Early Access Program** — opt-in preview builds, feedback collection, tester status, and feature flags.
19. **Developer Support** — priority support queue, report attachments, status tracking, and moderator/admin routing.

### D. Platform integration
20. **Verified Developer API** — scoped API keys, revocation, rate limits, audit logs, project/release operations, and analytics endpoints.

## Verification and entitlement model

Use separate concepts:
- **Verification status:** unverified, pending, verified, rejected, suspended.
- **Verified role:** developer, publisher, official studio.
- **Entitlements:** individual feature grants with source, start/end time, and revocation metadata.
- **Team membership:** role and project scope, independent of personal verification.

Suggested tiers:
- **Verified Developer:** profile customization, featured content, basic analytics, early-access eligibility.
- **Verified Publisher:** Developer entitlements plus Publisher Studio, release management, download insights, announcements, and GitHub sync.
- **Official Studio:** Publisher entitlements plus team management, developer API, studio portfolio, ownership protection, and priority support.

Do not infer access from a badge string or client-side preference. Every privileged operation must be authorized server-side.

## Suggested data model

Adapt names to existing Supabase schema and migrations before implementation; do not create duplicate user or publisher tables if equivalent tables already exist.

- `verification_requests`: id, user_id, requested_role, status, evidence_refs, reviewer_id, reviewer_note, created_at, reviewed_at.
- `publisher_entitlements`: id, user_id, feature_key, grant_source, starts_at, expires_at, revoked_at, granted_by, metadata.
- `publisher_profiles`: user_id, banner_ref, theme_key, portfolio_slug, portfolio_visibility, updated_at.
- `publisher_featured_items`: id, user_id, item_type, item_id, position, created_at.
- `publisher_analytics_daily`: owner_id, item_id, metric_date, profile_views, project_views, downloads, unique_downloads; aggregate only what can be measured accurately.
- `publisher_announcements`: id, publisher_id, title, body, link_url, scheduled_at, published_at, disabled_at.
- `publisher_teams`: id, name, slug, owner_id, created_at.
- `publisher_team_members`: team_id, user_id, role, invited_by, joined_at.
- `publisher_team_projects`: team_id, project_id, permission.
- `github_connections`: id, user_id, installation/repository identifiers, encrypted credential reference, scopes, status.
- `publisher_api_keys`: id, user_id, key_hash, scopes, last_used_at, expires_at, revoked_at.
- `project_ownership_claims`: id, project_id, claimant_id, evidence_refs, status, reviewer_id, reviewed_at.
- `exclusive_content_access`: content_id, audience_rule, entitlement_key or explicit audience reference.

### Security and privacy requirements
- Enable RLS on all user-owned and team-owned tables.
- Use database policies/RPCs or trusted edge functions for entitlement checks.
- Never ship Supabase service-role credentials or raw GitHub tokens in the client.
- Store only hashed API keys; show the secret once at creation.
- Encrypt OAuth tokens server-side and request minimum GitHub scopes.
- Validate team role and project ownership on every write.
- Prevent analytics from exposing personal identities or sensitive browsing behavior.
- Add rate limits, abuse reporting, audit trails, and retention policies.
- Treat portfolio visibility and exclusive-content audience as explicit user choices.
- Make scheduled publishing and GitHub sync idempotent and retry-safe.

## UI integration plan

1. Extend the existing publisher profile header with badge type, optional banner/theme, external links, and featured projects.
2. Add a Publisher Studio destination accessible only when the server confirms the relevant entitlement.
3. Split Studio into Overview, Projects, Releases, Analytics, Announcements, Team, Integrations, and Settings.
4. Add account-level Verified+ status and entitlement explanation screens.
5. Add moderator screens for verification review, entitlement grants/revocations, ownership disputes, and audit history.
6. Reuse current store navigation, account session, localization, design system, and moderation service patterns.

## Delivery phases

### Phase 0 — Foundation
- Audit existing Supabase migrations, account/profile contracts, publisher profile query, store item ownership, and moderation RPCs.
- Define entitlement keys and server-side authorization contract.
- Add migration tests, RLS tests, and API contract tests.

### Phase 1 — Verification and profile
- Verification request/review lifecycle.
- Entitlement service and admin grant/revoke UI.
- Badge variants, profile themes, featured content, portfolio page.

### Phase 2 — Publisher Studio
- Studio dashboard, release manager, announcements, download analytics.
- Enforce publisher ownership and entitlement checks on every action.

### Phase 3 — Teams and integrations
- Team roles and project scopes.
- GitHub connection through a trusted backend, release detection, approval workflow.
- Scoped developer API keys and rate limiting.

### Phase 4 — Community and protection
- Exclusive posts, spotlight, early access, support queue, verified collections, ownership disputes.

## Acceptance criteria

- An unverified account cannot access verified-only operations by modifying client state or API requests.
- Removing an entitlement takes effect on the next server-authorized operation.
- Verification and premium entitlement remain distinct.
- A publisher can only manage projects they own or have explicit team permission for.
- GitHub sync cannot publish without publisher approval.
- API keys are scoped, revocable, rate-limited, and stored hashed.
- Analytics totals are derived from documented events and clearly label estimates.
- All user-facing strings are localized and all new screens have loading, empty, error, and signed-out states.
- Automated tests cover entitlement decisions, RLS, role boundaries, and release workflows.

## Important implementation note

This is a multi-layer product initiative, not a single UI patch. Some capabilities require Supabase schema/RLS/RPC or trusted backend work, and several require external integration setup. Implementing only client screens would create insecure or nonfunctional controls. Build and merge each phase only after its backend contract and tests are in place.
