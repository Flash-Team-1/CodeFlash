import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import { env, fail, json } from "../_shared/http.ts";

const admin = createClient(env("SUPABASE_URL"), env("SUPABASE_SERVICE_ROLE_KEY"), { auth: { persistSession: false } });
const cronSecret = Deno.env.get("VERIFIED_PLUS_MAINTENANCE_SECRET") ?? "";

Deno.serve(async (req) => {
  if (req.method !== "POST") return fail("method_not_allowed", 405);
  if (!cronSecret) return fail("maintenance_not_configured", 503);
  const supplied = (req.headers.get("authorization") ?? "").replace(/^Bearer\s+/i, "");
  if (!supplied || supplied.length !== cronSecret.length) return fail("unauthorized", 401);
  const a = new TextEncoder().encode(supplied);
  const b = new TextEncoder().encode(cronSecret);
  let mismatch = 0;
  for (let i = 0; i < a.length; i++) mismatch |= a[i] ^ b[i];
  if (mismatch !== 0) return fail("unauthorized", 401);

  const now = new Date().toISOString();
  const { count: expiredStates, error: stateError } = await admin.from("cf_github_oauth_states")
    .delete({ count: "exact" }).lt("expires_at", now);
  if (stateError) return fail("oauth_state_cleanup_failed", 503);
  const { data: apiDeleted, error: apiError } = await admin.rpc("cf_cleanup_publisher_api_key_rate_limits", { p_keep_days: 30 });
  if (apiError) return fail("api_rate_limit_cleanup_failed", 503);
  const { data: analyticsDeleted, error: analyticsError } = await admin.rpc("cf_cleanup_publisher_analytics_ingest_limits", { p_keep_hours: 48 });
  if (analyticsError) return fail("analytics_limit_cleanup_failed", 503);
  return json({ cleaned_at: now, expired_oauth_states: expiredStates ?? 0, api_rate_limit_rows: apiDeleted ?? 0, analytics_limit_rows: analyticsDeleted ?? 0 });
});
