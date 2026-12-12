import { createClient } from "npm:@supabase/supabase-js@2.120.0";
import { corsHeaders, env, fail, json } from "../_shared/http.ts";

const supabase = createClient(env("SUPABASE_URL"), env("SUPABASE_SERVICE_ROLE_KEY"), { auth: { persistSession: false } });
const scopes: Record<string, string> = {
  "/v1/profile": "profile:read",
  "/v1/analytics": "analytics:read",
  "/v1/projects": "projects:read",
  "/v1/releases": "releases:read",
};

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "GET") return fail("method_not_allowed", 405);
  const url = new URL(req.url);
  const requiredScope = scopes[url.pathname];
  if (!requiredScope) return fail("route_not_found", 404);
  const authorization = req.headers.get("authorization") ?? "";
  const secret = authorization.startsWith("Bearer ") ? authorization.slice(7).trim() : (req.headers.get("x-api-key") ?? "").trim();
  if (!secret || secret.length > 256) return fail("invalid_api_key", 401);

  const { data: identity, error: validationError } = await supabase.rpc("cf_validate_publisher_api_key", {
    p_secret: secret,
    p_required_scope: requiredScope,
  });
  if (validationError || !Array.isArray(identity) || !identity[0]?.user_id) return fail("invalid_api_key_or_scope", 401);
  const ownerId = identity[0].user_id as string;

  if (url.pathname === "/v1/profile") {
    const { data, error } = await supabase.from("cf_publisher_profiles")
      .select("user_id,banner_url,theme_key,portfolio_slug,portfolio_visible,bio,skills,external_links,updated_at")
      .eq("user_id", ownerId).maybeSingle();
    if (error) return fail("profile_unavailable", 503);
    return json({ profile: data });
  }

  if (url.pathname === "/v1/analytics") {
    const start = url.searchParams.get("start");
    const end = url.searchParams.get("end");
    const from = start ? new Date(start) : new Date(Date.now() - 30 * 86400000);
    const to = end ? new Date(end) : new Date();
    if (!Number.isFinite(from.getTime()) || !Number.isFinite(to.getTime()) || from >= to || to.getTime() > Date.now() + 300000 || from.getTime() < Date.now() - 2 * 365 * 86400000) return fail("invalid_period");
    const { data, error } = await supabase.rpc("cf_get_publisher_analytics_for_api", {
      p_publisher_id: ownerId,
      p_start: from.toISOString(),
      p_end: to.toISOString(),
    });
    if (error) return fail("analytics_unavailable", 503);
    return json({
      start: from.toISOString(),
      end: to.toISOString(),
      metrics: (data ?? []).map((row: { event_type: string; event_count: number; unique_installers: number }) => ({
        event_type: row.event_type,
        event_count: row.event_count,
        unique_installers: row.unique_installers,
      })),
    });
  }

  // Project/release endpoints are intentionally not exposed until the Store's canonical ownership
  // and release-write contracts are wired. A valid key must never imply permission to mutate them.
  return fail("endpoint_not_implemented", 501);
});
