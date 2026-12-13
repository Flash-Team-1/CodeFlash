#!/usr/bin/env python3
"""Dependency-free static safety checks for the Verified+ SQL and Edge Function contracts."""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[1]
MIGRATIONS = ROOT / "supabase/migrations"
errors = []

def require(condition, message):
    if not condition:
        errors.append(message)

expected = [f"{i:03d}_" for i in range(1, 21)]
files = sorted(MIGRATIONS.glob("*.sql"))
names = [p.name for p in files]
for prefix in expected:
    require(any(name.startswith(prefix) for name in names), f"Missing migration {prefix}*.sql")

sql = "\n".join(p.read_text(encoding="utf-8") for p in files)
require("cf_validate_publisher_api_key" in sql, "API key validation RPC missing")
require("grant execute on function public.cf_validate_publisher_api_key(text,text) to service_role" in sql.lower(), "API key validator must be service_role-only")
require("cf_record_publisher_analytics_event" in sql, "Analytics event RPC missing")
require("cf_github_oauth_states" in sql and "cf_github_oauth_grants" in sql, "GitHub OAuth state/grant tables missing")
require("vault.create_secret" in sql and "vault.decrypted_secrets" in sql, "GitHub OAuth must use Supabase Vault")
require("cf_github_release_snapshots" in sql, "GitHub release review snapshots missing")
require("cf_set_team_member_role" in sql and "cf_get_team_audit" in sql, "Team role management/audit RPCs missing")
require("cf_reorder_verified_collection_items" in sql, "Collection reorder RPC missing")
require("cf_project_ownership_transfers" in sql, "Canonical ownership transfer history missing")
require("update public.store_items set publisher_id" in sql and "update public.collab_projects set owner_id" in sql, "Ownership approval must update canonical project ownership")
require("cf_publisher_analytics_ingest_limits" in sql and "v_count > 600" in sql, "Analytics ingestion must be rate-limited")
require("cf_get_publisher_analytics_for_api" in sql, "Service-role analytics aggregation RPC missing")
require("grant execute on function public.cf_record_publisher_analytics_event(uuid,uuid,text,text,text) to service_role" in sql.lower(), "Analytics ingestion must be service-role-only")
require("cf_service_has_publisher_entitlement" in sql, "Service-role analytics entitlement helper missing")
require("cf_admin_list_verified_plus_entitlements" in sql, "Admin entitlement lookup RPC missing")
require("cf_admin_grant_entitlement" in sql and "verified_account_required" in sql, "Admin feature grants must require approved Verified+ status")
admin_grants = (MIGRATIONS / "016_verified_plus_admin_feature_grants.sql").read_text(encoding="utf-8")
require("creator_spotlight" not in admin_grants and "early_access" not in admin_grants and "priority_support" not in admin_grants, "Unimplemented future features must not be grantable")
grant_lock = (MIGRATIONS / "017_verified_plus_admin_grant_concurrency.sql").read_text(encoding="utf-8")
require("pg_advisory_xact_lock" in grant_lock, "Concurrent admin grants must be serialized per user/feature")
require("revoke all on function %s from public, anon" in sql.lower(), "Verified+ RPCs must revoke inherited PUBLIC/anon execution")
require("left(p.proname, 3) = 'cf_'" in sql, "Privilege hardening must target only Verified+ functions")
require("store_item_version_id" in sql and "prepared_at" in sql, "GitHub release snapshots must link to canonical Store versions")
require("prepare_store_submission" in (ROOT / "supabase/functions/verified-plus-github/index.ts").read_text(encoding="utf-8"), "GitHub function must prepare approved releases as pending Store submissions")

for fn in ["verified-plus-analytics/index.ts", "verified-plus-api/index.ts", "verified-plus-github/index.ts", "verified-plus-maintenance/index.ts"]:
    path = ROOT / "supabase/functions" / fn
    require(path.exists(), f"Missing Edge Function: {fn}")
    if path.exists():
        source = path.read_text(encoding="utf-8")
        require("SUPABASE_SERVICE_ROLE_KEY" in source, f"{fn} must use server-side service role")
        if fn == "verified-plus-analytics/index.ts":
            require("store_publishers" in source and "store_items" in source, "Analytics events must resolve the content owner from canonical Store records")
            require('.eq("status", "approved")' in source and '.eq("archived", false)' in source, "Project analytics must ignore unapproved, archived or hidden Store items")
            require("p_publisher_id: publisherId" in source and "authData.user.id" not in source, "Analytics must not attribute views to the viewer")
        require("Deno.serve" in source, f"{fn} does not register an HTTP handler")
        if fn == "verified-plus-github/index.ts":
            require("oauthConfigured()" in source and "github_oauth_not_configured" in source, "GitHub OAuth must fail closed with a clear configuration response")
        if fn == "verified-plus-maintenance/index.ts":
            require("maintenance_not_configured" in source, "Maintenance must fail closed when its secret is missing")
        require('npm:@supabase/supabase-js@2.120.0' in source, f"{fn} must pin supabase-js to an exact version")

github = (ROOT / "supabase/functions/verified-plus-github/index.ts").read_text(encoding="utf-8")
require("cf_consume_github_oauth_state" in github, "OAuth callback must consume one-time state")
require("cf_store_github_oauth_grant" in github, "OAuth callback must store token in Vault")
require("requires_publisher_approval: true" in github, "GitHub release sync must require manual approval")
require("prepare_store_submission" in github and "archive_contains_signing_or_secret_material" in github, "GitHub Store handoff must validate ZIP archives and reject signing secrets")
require("release_manager_entitlement_required" in github and "github_sync_entitlement_required" in github, "GitHub integration actions must enforce publisher entitlements")
require('npm:jszip@3.10.1' in github, "GitHub ZIP validation dependency must be pinned")

kotlin = (ROOT / "services/store-impl/src/commonMain/kotlin/dev/ide/store/impl/SupabaseVerifiedPlusService.kt").read_text(encoding="utf-8")
require("service_role" not in kotlin.lower(), "Service-role credentials must never be shipped in Android/Desktop client code")
require('cf_get_publisher_analytics_for_api' in (ROOT / "supabase/functions/verified-plus-api/index.ts").read_text(encoding="utf-8"), "Analytics API must use the bounded aggregate RPC")
api_source = (ROOT / "supabase/functions/verified-plus-api/index.ts").read_text(encoding="utf-8")
require('from("store_items")' in api_source and '.eq("publisher_id", ownerId)' in api_source, "Projects API must be restricted to the API key owner")
require('from("store_item_versions")' in api_source and '.eq("store_items.publisher_id", ownerId)' in api_source, "Releases API must be restricted through canonical project ownership")
require("function pagination" in api_source and "has_more:" in api_source, "Projects/releases API must use bounded pagination")
require("storage_path" not in api_source and "signedURL" not in api_source, "Projects/releases API must not expose storage paths or signed URLs")
require("cf_list_team_members" in kotlin and "cf_set_team_member_role" in kotlin and "cf_get_team_audit" in kotlin, "Team member list, role update and audit RPCs must be wired")
require("cf_reorder_verified_collection_items" in kotlin and "verifiedCollectionItems" in kotlin, "Collection listing and ordering must be wired")
require("/functions/v1/verified-plus-github" in kotlin and "githubApproveRelease" in kotlin, "GitHub OAuth/release review transport must be wired")
screens = ROOT / "app/ide-ui-screens/src/commonMain/kotlin/dev/ide/ui/screens"
hub = (screens / "PremiumHubScreen.kt").read_text(encoding="utf-8") if (screens / "PremiumHubScreen.kt").exists() else ""
studio = (screens / "PublisherStudioScreen.kt").read_text(encoding="utf-8") if (screens / "PublisherStudioScreen.kt").exists() else ""
require("PremiumHubScreen" in hub and "PremiumEntryCard" in hub, "Premium benefits hub screen missing")
require("PublisherStudioScreen" in studio, "Publisher Studio screen missing")
require("publisherTeamMembers" in studio and "publisherTeamAudit" in studio, "Publisher Studio must expose team roster and audit history")
require("verifiedCollectionItems" in studio, "Publisher Studio must expose collection items")
require("syncGitHubReleases" in studio and "approveGitHubRelease" in studio and "prepareGitHubStoreSubmission" in studio, "Publisher Studio must expose GitHub release sync, approval and Store handoff")
require("cf_has_premium_benefit" in sql and "cf_claim_monthly_ai_points" in sql, "Premium benefit enforcement + AI points claim RPC missing (019)")
require("cf_premium_sync_put" in sql and "cf_set_pinned_reply" in sql, "Cloud sync + pinned reply RPCs missing (019)")
require("cf_can_access_beta" in sql and "cf_review_priority" in sql, "Beta access + priority review helpers missing (019)")
require("cf_handle_is_reserved" in sql and "cf_create_support_request" in sql, "Reserved handles + priority support missing (019)")
require("cf_claim_monthly_ai_points" in kotlin and "cf_premium_sync_put" in kotlin, "Premium benefit client transport must be wired")
require("cf_collab_append_op" in sql and "collab_edit_role_required" in sql, "Collab op append must enforce edit role (020)")
require("cf_collab_invite_by_handle" in sql and "cf_collab_respond_invite" in sql, "Collab invite flow missing (020)")
require("realtime.messages" in sql and "collab:" in sql, "Collab realtime channel authorization missing (020)")
github_fn = (ROOT / "supabase/functions/verified-plus-github/index.ts").read_text(encoding="utf-8")
require('action === "snapshots"' in github_fn, "GitHub function must return connections and release snapshots")
require((ROOT / ".github/workflows/verified-plus-local-db.yml").exists(), "Local PostgreSQL/RLS workflow missing")
require((ROOT / "scripts/verified_plus_db_assertions.sql").exists(), "Local database assertions missing")
require('from("cf_publisher_analytics_events")' not in (ROOT / "supabase/functions/verified-plus-api/index.ts").read_text(encoding="utf-8"), "Analytics API must not fetch raw event rows")

if errors:
    print("\n".join(f"FAIL: {e}" for e in errors))
    sys.exit(1)
print(f"Verified+ static contract checks passed ({len(files)} migrations, 4 Edge Functions).")
